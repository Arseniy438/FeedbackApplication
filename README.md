# Customer Feedback & Review Analyzer

Single-tenant B2B portfolio application: Java 21, Spring Boot, PostgreSQL.
Текущая реализация — **Phase 1 / M1–M7: Core MVP** — auth, catalog, reviews, query, CSV и Docker demo.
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
- Отзывы: create/read/PATCH/soft delete, owner/ADMIN-права, один активный отзыв
  пользователя на товар, optimistic locking и базовый paged list без N+1.
- Unit/MockMvc tests и PostgreSQL Testcontainers integration tests в `clean verify`.
- GitHub Actions workflow для тестов и Docker build без публикации.
- Non-root Java 21 Docker image, app + PostgreSQL Compose, opt-in demo fixtures.

Flyway применяет V1 users, V2 catalog и V3 reviews; JPA проверяет фактическую схему.
AI и пользовательский UI **не реализованы**; Phase 2 требует отдельного согласования.
Маршруты будущих features остаются закрыты даже для authenticated ADMIN.

## Требования

- Для Maven/IDE: JDK **21** (не JRE); `JAVA_HOME` должен указывать на него.
  Для полностью контейнерного запуска локальная Java не нужна.
- Docker Engine / Docker Desktop с Linux containers, Compose v2.
- Свободные DB/app порты; генератор ниже выбирает `55432` и `8080`.
- Доступ к Maven Central и Docker Hub для первого запуска.
- Отдельный Maven не нужен. Wrapper загружает Maven с проверкой SHA-256.

## Быстрый запуск всего приложения в Docker (PowerShell)

Из корня проекта при работающем Docker Desktop:

```powershell
# Создаёт .env со случайными локальными секретами; существующий файл не заменяет.
.\scripts\New-DevEnv.ps1
docker compose up --build -d --wait
docker compose ps
```

Если Windows блокирует запуск доверенных локальных `.ps1`, можно выполнить
только нужный скрипт в отдельном процессе без изменения machine/user policy:
`powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\New-DevEnv.ps1`
(аналогично для `Smoke-CoreMvp.ps1`). Сначала просмотрите скрипт; не меняйте
ExecutionPolicy глобально ради запуска проекта.

Swagger — http://localhost:8080/swagger-ui/index.html,
health — http://localhost:8080/actuator/health. Для `APP_PORT` не 8080 измените URL.
Compose читает `.env` и **сам передаёт** нужные переменные Java-контейнеру.
Внутри Docker JDBC использует `postgres:5432`; `DB_URL` из `.env` нужен только
для запуска приложения на хосте. Пароль DB должен соответствовать сохранённому
volume: изменение `.env` не меняет пароль уже созданной БД.

Если `.env` уже есть, не перезаписывайте его: добавьте параметры из `.env.example`.
Для demo задайте `APP_PROFILE=dev`, `DEMO_SEED_ENABLED=true`, валидные
`DEMO_ADMIN_PASSWORD` и `DEMO_CUSTOMER_PASSWORD`. Или скопируйте `.env.example`
в новый `.env` и замените **все** secret placeholders вручную.
Не публикуйте `.env`/вывод `docker compose config` с секретами.
Переменные текущего терминала имеют приоритет над `.env`.
Если приложение уже запущено из IDE/Maven на том же порте, остановите только
его или выберите другой `APP_PORT`; чужие процессы/БД останавливать не нужно.

Секреты генератор не печатает: используйте значения из своего локального `.env`.
Login ADMIN — `DEMO_ADMIN_EMAIL`; demo customers перечислены ниже.
Для проверки полного API-сценария:

```powershell
.\scripts\Smoke-CoreMvp.ps1
# При другом порте: -BaseUrl http://localhost:18080
```

Smoke читает только admin credentials из `.env`/окружения, не выводит токены,
создаёт новые synthetic accounts/catalog/reviews с уникальными именами;
свои отзывы удаляет логически, свою категорию деактивирует. Seed и чужие записи
не изменяет. Нужны действующие ADMIN credentials и доступный API.

Остановка **всего стека**: `docker compose down`. Данные сохраняются в volume.
**Не добавляйте `-v`/`--volumes`**, если хотите их сохранить.
Логи для диагностики: `docker compose logs --tail 100 app`.
В контейнере runtime JRE, UID/GID 10001, read-only root filesystem и tmpfs `/tmp`;
healthcheck ждёт доступности БД через API. Нет bind-mount исходников/секретов
или Docker socket. Docker build использует Maven Wrapper; тесты с PostgreSQL
запускаются отдельно в CI, а не внутри image build.

## Запуск Java на хосте / из IDE (PowerShell)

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

### Optional dev demo fixtures

До запуска Java в том же PowerShell:

```powershell
$env:DEMO_SEED_ENABLED = 'true'
$env:DEMO_ADMIN_EMAIL = 'admin-demo@example.test'
$secureAdmin = Read-Host 'Synthetic demo admin password' -AsSecureString
$env:DEMO_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secureAdmin).Password
$secureCustomer = Read-Host 'Synthetic demo customer password' -AsSecureString
$env:DEMO_CUSTOMER_PASSWORD = [System.Net.NetworkCredential]::new('', $secureCustomer).Password
```

Bootstrap работает **только** с профилем `dev` без `prod` и явным
`DEMO_SEED_ENABLED=true`, после Flyway. Создаёт ADMIN с детерминированным UUID
`10000000-0000-0000-0000-000000000001`. Существующий email не повышает в роли,
не разблокирует, не меняет display name и password hash. Если email уже занят
CUSTOMER, выберите другой synthetic email; bootstrap не является механизмом
изменения ролей или сброса паролей. Смена demo email в той же БД требует
отдельного согласованного provisioning, поскольку UUID фиксирован.
В prod bootstrap не загружается даже при наличии demo variables.
При opt-in теперь требуются **оба** demo passwords. Password policy —
ARCHITECTURE/API. Генератор `New-DevEnv.ps1` создаёт подходящие случайные значения.

На чистой БД дополнительно создаются:

| Fixtures | IDs / login |
|---|---|
| 3 CUSTOMER | `demo-customer-1@example.test` … `demo-customer-3@example.test`; один `DEMO_CUSTOMER_PASSWORD` |
| Customer UUIDs | `10000000-0000-0000-0000-000000000101` … `103` |
| 2 categories | `20000000-0000-0000-0000-000000000001` … `002` |
| 3 products | `30000000-0000-0000-0000-000000000001` … `003`; SKU `DEMO-SKU-1` … `3` |
| 9 reviews | `40000000-0000-0000-0000-000000000001` … `009` |

Все данные синтетические; разные рейтинги, nullable title, Unicode/переносы,
даты 1–45 дней до первого seed. Это не реальные отзывы и не AI-результаты.
Пароли хешируются BCrypt вне DB-транзакций. Seed идемпотентен по фиксированным
IDs и уникальным ключам: restart не обновляет даты, passwords, тексты, роли,
active/enabled и не восстанавливает soft-deleted отзывы. Конфликтующие
email/slug/SKU пропускаются; зависимые fixtures могут отсутствовать.
Не используйте seed как reset данных или provisioning для production.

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
В `examples/requests.http` register/login/me, catalog и review CRUD работают;
review filters и CSV работают; Phase 2 requests — только после соответствующих задач.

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

### M4 review smoke

После auth/catalog блоков выполните M4 requests в `examples/requests.http`:
create → read/list → owner PATCH с очисткой title → второй CUSTOMER получает
403 на чужой PATCH/DELETE → ADMIN меняет рейтинг, сохраняя автора → soft delete →
404 на удалённый ID → повторное создание на том же товаре.
Для повторов задайте новые customer emails/slug/SKU. Только synthetic demo data.

Ограничения текущего slice:

- `GET /api/v1/reviews` поддерживает фильтры product/category, exact rating или
  inclusive rating range, inclusive календарные UTC-даты и literal substring
  search в title OR content. Группы сочетаются AND. Сортировки и page/size —
  по API.md; id tie-breaker имеет то же направление. Неизвестные, повторные
  и невалидные параметры возвращают 400 INVALID_FILTER.
- При неактивном товаре или его категории новый отзыв не создаётся (422).
  Уже существующий отзыв остаётся читаемым и доступным для разрешённого PATCH/
  DELETE. В ответе — актуальные имена товара/категории и display name автора.
- После удаления ID недоступен всем ролям; повторный DELETE — 404. Строка и
  исходные данные остаются в БД, а уникальность освобождается для нового отзыва.
- Автор/товар/версия/timestamps и Phase 2 fields не принимаются от клиента.
  `title:null` очищает title, omission сохраняет его; принятый текст не обрезается
  и не переписывается. Integer rating, Unicode-whitespace и текстовые ограничения
  проверяются до SQL; ограничения описаны в API.md.
- Конкурентный duplicate и optimistic conflict — 409. JPA version не включён в
  HTTP DTO и не является клиентским ETag/If-Match протоколом.
- Export доступен только ADMIN; Phase 2 routes пока закрыты даже для ADMIN.

M4 tests дополнительно проверяют V2→V3 upgrade с сохранением старых данных и
checksums, конкурентный partial unique index, реальные JPA version conflicts,
невозможность stale update восстановить удалённую запись, безопасный 409 envelope,
ownership, массовое присваивание, soft-delete exclusions и fetch plan без N+1.
Полный сценарий M7 проверяется `scripts/Smoke-CoreMvp.ps1`; фактические результаты —
в STATUS.md.

### CSV export (M6)

`GET /api/v1/reviews/export` — только ADMIN, те же фильтры и sort, что у списка,
но **без page/size** (они возвращают 400). Экспортируется весь совпавший набор
живых отзывов, не текущая страница. Максимум 5000 строк; при превышении — JSON
422 EXPORT_LIMIT_EXCEEDED до отправки CSV, сузьте фильтры. Нет результатов —
CSV только с заголовком. Примеры: `examples/requests.http`.

Файл `reviews.csv`: UTF-8 **без BOM**, comma delimiter, RFC 4180 quoting,
CRLF между записями, nullable title — пустая ячейка. Unicode и переносы внутри
полей сохраняются. В spreadsheet используйте импорт UTF-8 с comma delimiter.
Опасные начала текстовых ячеек (`= + - @`, tab/CR/LF, включая whitespace-prefix)
нейтрализуются ведущим апострофом до CSV escaping. Это намеренное отличие CSV
от исходного текста; данные в БД не меняются. Заголовки и порядок полей — API.md.

Запрос получает максимум 5001 строку одним SELECT без отдельного count и N+1;
после проверки лимита read transaction закрывается, CSV записывается из DTO.
Приложение не удерживает DB-транзакцию при медленной передаче файла.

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

Репозиторий на ветке `dev`, baseline `cd3dd21`, upstream `origin/dev`.
Индекс/коммиты агентом не менялись. CI workflow локально проверен эквивалентной
командой; удалённый workflow в рамках этой задачи не запускался.
Точный локальный результат и известные предупреждения — в [STATUS](STATUS.md).
