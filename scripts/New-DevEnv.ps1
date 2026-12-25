param(
    [string]$Path = (Join-Path (Split-Path $PSScriptRoot -Parent) '.env'),
    [ValidateRange(1, 65535)][int]$DatabasePort = 55432,
    [ValidateRange(1, 65535)][int]$ApplicationPort = 8080
)
$ErrorActionPreference = 'Stop'

function New-LocalSecret {
    $bytes = New-Object byte[] 32
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    return [Convert]::ToBase64String($bytes)
}

$content = @"
# Local synthetic demo only. Contains secrets; never commit this file.
APP_PROFILE=dev
APP_PORT=$ApplicationPort
DB_USERNAME=feedback
DB_PASSWORD=$(New-LocalSecret)
DB_URL=jdbc:postgresql://localhost:$DatabasePort/feedback
DB_PORT=$DatabasePort
JWT_SECRET=$(New-LocalSecret)
JWT_ISSUER=feedback
JWT_AUDIENCE=feedback-api
DEMO_SEED_ENABLED=true
DEMO_ADMIN_EMAIL=admin-demo@example.test
DEMO_ADMIN_PASSWORD=$(New-LocalSecret)
DEMO_CUSTOMER_PASSWORD=$(New-LocalSecret)
"@
# CreateNew never overwrites an existing file, including under concurrent invocation.
$stream = [System.IO.File]::Open(
    [System.IO.Path]::GetFullPath($Path),
    [System.IO.FileMode]::CreateNew,
    [System.IO.FileAccess]::Write,
    [System.IO.FileShare]::None)
try {
    $bytes = [System.Text.UTF8Encoding]::new($false).GetBytes($content + "`n")
    $stream.Write($bytes, 0, $bytes.Length)
} finally {
    $stream.Dispose()
}
Write-Output "Created $Path with local demo secrets. Do not commit or share it."
