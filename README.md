# Customer Feedback & Review Analyzer

Single-tenant B2B portfolio application: Java 21, Spring Boot, PostgreSQL.
Текущая реализация — **Phase 1 / M1–M3: foundation, auth и catalog**, не готовый Core MVP.
Канонические требования и последовательность задач: [AGENTS.md](AGENTS.md),
[DELIVERY](docs/DELIVERY.md); фактические проверки и версии: [STATUS.md](STATUS.md).

## Что работает

- Один Maven module, Maven Wrapper, проверка Java 21 и форматирования при сборке.
- PostgreSQL Compose с persistent volume, loopback-only портом и healthcheck.
- Flyway до инициализации JPA; `ddl-auto=validate`, `open-in-view=false`, UTC.
- `GET /actuator/health` (включая доступность БД, без внутренних подробностей).
- Dev-only OpenAPI `/v3/api-docs` и Swagger `/swagger-ui/index.html`.
- JSON errors по [API](docs/API.md), server-generated `X-Correlation-ID`,
  HTTP duration/status logs без body, credentials и query string.
- `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`.
- Stateless HS256 JWT; актуальный enabled user и его роль читаются из БД
  на каждом authenticated request, а не из устаревших role claims.
- Dev-only ADMIN provisioning по явному opt-in, без встроенного пароля.
- Категории и товары: ADMIN CRUD/deactivation, CUSTOMER read-only active catalog,
  фильтры/поиск, стабильная сортировка и пагинация, nullable PATCH descriptions.
- Unit/MockMvc tests и PostgreSQL Testcontainers integration tests в `clean verify`.
- GitHub Actions workflow для сборки и тестов.

Flyway применяет V1 users и V2 catalog; JPA проверяет фактическую схему.
Отзывы, CSV, полные demo fixtures и AI пока **не реализованы**.
Маршруты будущих features остаются закрыты даже для authenticated ADMIN.
Dockerfile приложения и его CI Docker build относятся к M7.

## Требования

- JDK **21** (не JRE); `JAVA_HOME` должен указывать на него.
- Docker Engine / Docker Desktop с Linux containers, Compose v2.
- Свободные `localhost:5432` и `localhost:8080`.
- Доступ к Maven Central и Docker Hub для первого запуска.
- Отдельный Maven не нужен. Wrapper загружает Maven с проверкой SHA-256.

## Запуск (PowerShell)

```powershell
# Укажите путь к своему установленному JDK 21.
$env:JAVA_HOME = 'C:\path\to\jdk-21'
& "$env:JAVA_HOME\bin\java.exe" -version

# Не перезаписывайте существующий .env.
Copy-Item .env.example .env
```

В `.env` замените placeholder `DB_PASSWORD` случайным локальным паролем.
Если `5432` занят, задайте свободный `DB_PORT` (например, `55432`) и тот же
порт в `DB_URL` окружения Java. Существующий PostgreSQL останавливать не нужно.
Не добавляйте `.env` в Git. Compose читает `.env`, Java/Maven автоматически его
**не читают**. Передайте тот же пароль в окружение приложения:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/feedback'
$env:DB_USERNAME = 'feedback' # то же значение, что в .env
# Ручной ввод без помещения пароля в историю команд.
$secure = Read-Host 'Database password (same as .env)' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password

# Для локального dev: новый независимый случайный ключ на этот запуск.
# Для повторных запусков передавайте тот же ключ через безопасное окружение;
# смена ключа инвалидирует ранее выданные JWT.
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:JWT_ISSUER = 'feedback'
$env:JWT_AUDIENCE = 'feedback-api'

docker compose up -d --wait postgres
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'
```

Или после успешной сборки:

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar target/feedback-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev
```

Linux/macOS: экспортируйте `JAVA_HOME`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
`JWT_SECRET`, `JWT_ISSUER`, `JWT_AUDIENCE`,
выполните `chmod +x mvnw`, используйте `./mvnw` вместо `.\mvnw.cmd`.
Для запуска без Swagger не задавайте `dev`; production — профиль `prod`.
Не комбинируйте `dev` и `prod`. DB и JWT environment variables обязательны;
скрытой H2/in-memory fallback нет.

В другом терминале:

```powershell
curl.exe -i http://localhost:8080/actuator/health
# 200 {"status":"UP"}
curl.exe -i http://localhost:8080/v3/api-docs
# 200 только при dev
curl.exe -i http://localhost:8080/swagger-ui/index.html
# 200 только при dev
curl.exe -i http://localhost:8080/api/v1/reviews
# 401, canonical error envelope + X-Correlation-ID
```

Остановка: `Ctrl+C` для Java, затем `docker compose down`.
Volume сохраняется. Не удаляйте его, если хотите сохранить данные следующих задач.
Не публикуйте текущую сборку как production-ready.

## Проверки

```powershell
.\mvnw.cmd spotless:apply
.\mvnw.cmd --batch-mode --no-transfer-progress test
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
docker compose config --quiet
```

`test` запускает unit/MockMvc/config tests без БД. `verify` дополнительно запускает
`*IT` через Failsafe, автоматически поднимает изолированный PostgreSQL `17.12`
на случайном порту и удаляет Testcontainers после тестов. Compose для тестов
не требуется, но работающий Docker daemon обязателен. При недоступном Docker
integration tests **падают**, а не молча пропускаются.
Отчёты: `target/surefire-reports`, `target/failsafe-reports`.
Одинаковая версия PostgreSQL используется в Compose и Testcontainers.

## Accounts, secrets и ограничения

Встроенных/default credentials нет. Регистрация всегда создаёт CUSTOMER,
передача `role`, `enabled`, ID или timestamps возвращает 400.
Контракты, password policy и форматы ошибок: [API](docs/API.md) и
[ARCHITECTURE](docs/ARCHITECTURE.md). BCrypt выполняется вне коротких DB
транзакций. Duplicate email, в том числе конкурентный, — 409.
Неверные credentials/отключённый пользователь — одинаковый 401.

### Optional dev administrator

До запуска Java в том же PowerShell:

```powershell
$env:DEMO_SEED_ENABLED = 'true'
$env:DEMO_ADMIN_EMAIL = 'admin-demo@example.test'
$secureAdmin = Read-Host 'Synthetic demo admin password' -AsSecureString
$env:DEMO_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secureAdmin).Password
```

Bootstrap работает **только** с профилем `dev` без `prod` и явным
`DEMO_SEED_ENABLED=true`, после Flyway. Создаёт ADMIN с детерминированным UUID
`10000000-0000-0000-0000-000000000001`. Существующий email не повышает в роли,
не разблокирует, не меняет display name и password hash. Если email уже занят
CUSTOMER, выберите другой synthetic email; bootstrap не является механизмом
изменения ролей или сброса паролей. Смена demo email в той же БД требует
отдельного согласованного provisioning, поскольку UUID фиксирован.
В prod bootstrap не загружается даже при наличии demo variables.
Полный seed каталога/отзывов остаётся задачей M7.

### M2 HTTP smoke (PowerShell)

```powershell
# Только синтетические данные; для повтора выберите новый email.
$body = @{
  email = 'customer-demo-01@example.test'
  password = 'SyntheticDemoOnly-42!'
  displayName = 'Demo Customer'
} | ConvertTo-Json
$customer = Invoke-RestMethod http://localhost:8080/api/v1/auth/register `
  -Method Post -ContentType 'application/json' -Body $body
$credentials = @{
  email = 'customer-demo-01@example.test'
  password = 'SyntheticDemoOnly-42!'
} | ConvertTo-Json
$login = Invoke-RestMethod http://localhost:8080/api/v1/auth/login `
  -Method Post -ContentType 'application/json' -Body $credentials
# Не печатайте/не логируйте accessToken.
Invoke-RestMethod http://localhost:8080/api/v1/auth/me `
  -Headers @{ Authorization = "Bearer $($login.accessToken)" }
Remove-Variable login
```

Для ADMIN login используйте credentials, заданные выше через окружение.
В `examples/requests.http` register/login/me и catalog работают; review/
CSV и Phase 2 requests — только после соответствующих задач.

### M3 catalog smoke

В IntelliJ HTTP Client выполните M2/M3 блоки `examples/requests.http` до
`Create review`: admin login → create category/product → customer register/login
→ list/detail → customer forbidden mutation → category deactivate → hidden
customer detail → admin inactive list → category reactivate. Используйте
синтетические demo credentials в приватном environment file и новые slug/SKU.
Swagger в dev также показывает доступные catalogue operations и параметры.

Каталог пуст до явного создания данных (M3 не включает seed). Деактивация
категории не переписывает product.active: администратор видит оба флага товара,
CUSTOMER — только effectively active товары. Повторный DELETE существующего
ID возвращает 204; строки и связи в БД сохраняются. PATCH описаний различает
omitted и explicit null. Неизвестные/read-only поля и неверные JSON scalar types
отклоняются; актуальные ограничения, фильтры и права — в API.md.

Дополнительные проверки M3 в `clean verify`: чистая установка и upgrade V1→V2
с сохранением users/checksum, SQL constraints/FK, параллельные unique writes и
PATCH, активность родителей/товаров, literal `%`/`_`/backslash search,
metadata/tie-breakers/invalid queries и отсутствие N+1 при выдаче товаров.

JWT содержит UUID subject без email/пароля/роли. Подпись, HS256, issuer, audience,
expiry, UUID subject проверяются; TTL фиксирован, см. ARCHITECTURE.
Изменение роли/блокировка в БД действует на следующий запрос того же токена.
Basic/session/cookie login и query-string tokens не принимаются; refresh/logout
API отсутствуют. Клиент удаляет токен из памяти, потерянный токен истечёт либо
будет отклонён при блокировке пользователя/смене ключа.
CSRF исключён только для Bearer API, открытого CORS нет.
API request body имеет явный лимит из API.md, включая chunked requests.
HTTPS, rate limiting login и deployment пока вне проверенного сценария.
SQL constraint logging отключён для Hibernate SqlExceptionHelper, поскольку
ошибки PostgreSQL могут содержать email/строку данных; API возвращает safe code.

Репозиторий на ветке `dev`, baseline `983ec83`, upstream `origin/dev`.
Индекс/коммиты агентом не менялись. CI workflow локально проверен эквивалентной
командой; удалённый workflow в рамках этой задачи не запускался.
Точный локальный результат и известные предупреждения — в [STATUS](STATUS.md).
