param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$EnvFile = (Join-Path (Split-Path $PSScriptRoot -Parent) '.env')
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')

# Only read known local dotenv keys as data; never execute/source the file.
$settings = @{}
if (Test-Path -LiteralPath $EnvFile) {
    foreach ($line in [System.IO.File]::ReadAllLines((Resolve-Path -LiteralPath $EnvFile))) {
        if ($line -match '^\s*(DEMO_ADMIN_EMAIL|DEMO_ADMIN_PASSWORD)\s*=(.*)$') {
            $settings[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
}
foreach ($key in @('DEMO_ADMIN_EMAIL', 'DEMO_ADMIN_PASSWORD')) {
    $value = [Environment]::GetEnvironmentVariable($key)
    if ($value) { $settings[$key] = $value }
    if (-not $settings[$key]) { throw "Set $key in the environment or local .env before the smoke test." }
}

function Assert-Smoke([bool]$Condition, [string]$Message) {
    if (-not $Condition) { throw $Message }
}

function Request-Api($Method, $Path, $Payload, $Token, [int]$Expected) {
    $headers = @{}
    if ($Token) { $headers.Authorization = "Bearer $Token" }
    $parameters = @{
        Uri = "$BaseUrl$Path"
        Method = $Method
        Headers = $headers
        UseBasicParsing = $true
        ErrorAction = 'Stop'
    }
    if ($null -ne $Payload) {
        $parameters.ContentType = 'application/json; charset=utf-8'
        $parameters.Body = [Text.Encoding]::UTF8.GetBytes(($Payload | ConvertTo-Json -Compress))
    }
    $response = $null
    try {
        $response = Invoke-WebRequest @parameters
        $status = [int]$response.StatusCode
    } catch {
        if ($null -eq $_.Exception.Response) { throw "HTTP transport failed: $Method $Path" }
        $status = [int]$_.Exception.Response.StatusCode
    }
    Assert-Smoke ($status -eq $Expected) "HTTP $status for $Method $Path; expected $Expected"
    if ($null -eq $response -or $status -eq 204) { return }
    $text = if ($response.Content -is [byte[]]) {
        [Text.Encoding]::UTF8.GetString($response.Content)
    } else { [string]$response.Content }
    $data = if ($text.StartsWith('{')) { $text | ConvertFrom-Json } else { $null }
    return [PSCustomObject]@{ Data = $data; Text = $text; Headers = $response.Headers }
}

$health = Request-Api GET '/actuator/health' $null $null 200
Assert-Smoke ($health.Data.status -eq 'UP') 'Database health must be UP'
$null = Request-Api GET '/api/v1/reviews' $null $null 401
$admin = Request-Api POST '/api/v1/auth/login' @{
    email = $settings.DEMO_ADMIN_EMAIL; password = $settings.DEMO_ADMIN_PASSWORD
} $null 200
$adminToken = $admin.Data.accessToken
$suffix = [Guid]::NewGuid().ToString('N')
$password = 'Synthetic-' + [Guid]::NewGuid().ToString('N')
$ownerEmail = "smoke-owner-$suffix@example.test"
$otherEmail = "smoke-other-$suffix@example.test"
$null = Request-Api POST '/api/v1/auth/register' @{
    email = $ownerEmail; password = $password; displayName = 'Smoke Owner'
} $null 201
$null = Request-Api POST '/api/v1/auth/register' @{
    email = $otherEmail; password = $password; displayName = 'Other Smoke Customer'
} $null 201
$owner = Request-Api POST '/api/v1/auth/login' @{email = $ownerEmail; password = $password} $null 200
$other = Request-Api POST '/api/v1/auth/login' @{email = $otherEmail; password = $password} $null 200
$ownerToken = $owner.Data.accessToken
$otherToken = $other.Data.accessToken
$category = Request-Api POST '/api/v1/categories' @{
    name = 'Smoke category'; slug = "smoke-$suffix"
} $adminToken 201
$categoryId = $category.Data.id
$product = Request-Api POST '/api/v1/products' @{
    categoryId = $categoryId; sku = "SMOKE-$suffix"; name = 'Smoke product'
} $adminToken 201
$productId = $product.Data.id
$text = "Battery drains quickly, with `"quoted text`".`nSynthetic sample."
$payload = @{ productId = $productId; rating = 2; title = '=1+1'; content = $text }
$created = Request-Api POST '/api/v1/reviews' $payload $ownerToken 201
$reviewId = $created.Data.id
$null = Request-Api POST '/api/v1/reviews' $payload $ownerToken 409
$null = Request-Api PATCH "/api/v1/reviews/$reviewId" @{rating = 5} $otherToken 403
$null = Request-Api DELETE "/api/v1/reviews/$reviewId" $null $otherToken 403
$null = Request-Api GET '/api/v1/reviews/export' $null $ownerToken 403
$today = [DateTime]::UtcNow.ToString('yyyy-MM-dd')
$filters = "productId=$productId&categoryId=$categoryId&ratingFrom=1&ratingTo=2&dateFrom=$today&dateTo=$today&searchText=battery&sort=rating,asc"
$page = Request-Api GET "/api/v1/reviews?${filters}&page=0&size=1" $null $ownerToken 200
Assert-Smoke ($page.Data.totalElements -eq 1 -and $page.Data.content[0].id -eq $reviewId) 'Combined filters did not return the created review'
$csv = Request-Api GET "/api/v1/reviews/export?$filters" $null $adminToken 200
Assert-Smoke ($csv.Headers['Content-Disposition'] -eq 'attachment; filename="reviews.csv"') 'Missing CSV attachment header'
$records = @($csv.Text | ConvertFrom-Csv)
Assert-Smoke ($records.Count -eq 1 -and $records[0].id -eq $reviewId) 'Export/list mismatch'
Assert-Smoke ($records[0].title -eq "'=1+1" -and $records[0].content -ceq $text) 'CSV escaping or formula protection failed'
$patched = Request-Api PATCH "/api/v1/reviews/$reviewId" @{title = $null} $ownerToken 200
Assert-Smoke ($null -eq $patched.Data.title -and $patched.Data.content -ceq $text) 'Nullable PATCH failed'
$moderated = Request-Api PATCH "/api/v1/reviews/$reviewId" @{rating = 1} $adminToken 200
Assert-Smoke ($moderated.Data.authorName -eq 'Smoke Owner') 'Moderation changed the author'
$null = Request-Api DELETE "/api/v1/reviews/$reviewId" $null $ownerToken 204
$null = Request-Api GET "/api/v1/reviews/$reviewId" $null $adminToken 404
$empty = Request-Api GET "/api/v1/reviews?$filters" $null $ownerToken 200
Assert-Smoke ($empty.Data.totalElements -eq 0) 'Deleted review remained in list'
$emptyCsv = Request-Api GET "/api/v1/reviews/export?$filters" $null $adminToken 200
Assert-Smoke (@($emptyCsv.Text | ConvertFrom-Csv).Count -eq 0) 'Deleted review remained in CSV'
$replacement = Request-Api POST '/api/v1/reviews' $payload $ownerToken 201
Assert-Smoke ($replacement.Data.id -ne $reviewId) 'Recreation reused deleted ID'
$null = Request-Api DELETE "/api/v1/categories/$categoryId" $null $adminToken 204
$null = Request-Api POST '/api/v1/reviews' $payload $otherToken 422
$null = Request-Api GET "/api/v1/reviews/$($replacement.Data.id)" $null $ownerToken 200
$null = Request-Api DELETE "/api/v1/reviews/$($replacement.Data.id)" $null $ownerToken 204

Write-Output 'Core MVP smoke passed: auth, catalog, review CRUD, AND filters, CSV, ownership, soft deletion/recreation and inactive history.'
Write-Output 'Only new synthetic records were created; smoke reviews are soft-deleted and their category deactivated.'
