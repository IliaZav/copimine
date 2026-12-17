# Platform overhaul — DeepSeek

Ветка: `deepseek/fabric-platform-overhaul`
База: `codex/fabric-integrated-review` @ `b115fd5a58d5532d9e0f90b17fd36a08bc5681cd`
Worktree: `D:\Desktop\Copimine\copimine-platform-overhaul`

Эта ветка не переключает публичный сервер и не изменяет рабочую PostgreSQL.

Локальный артефакт: `build/fabric-26.4/CopiMine-26.4-preview.jar`
SHA-256 `1523bd9d471cb63c0aec411c9fb5a78eeb55ce1191f17844192d3866731057fe`.

## Реализовано в этой итерации

### API сайта и Discord

`PublicFeed` переписан в loopback read-only API:

- `/api/v1/health`, `/server/status`, `/server/statistics`;
- игроки и профили по UUID;
- экономика: статистика и публичный leaderboard;
- выборы: current/candidates/results/history и president;
- события: End Rift summary и leaderboard;
- артефакты;
- миры.

Есть bearer-токен, отдельный private-token, ограничение запросов, JSON-ошибки,
`Cache-Control`, отсутствие SQL/команд на HTTP-потоке. `ApiModule` публикует
снимки состояния, игроков и миров. Webhook-события подписаны HMAC-SHA256 и
отправляются асинхронно только при заданном URL.

Добавлены `docs/api/openapi.yaml`, `docs/api/README.md`,
`examples/discord_bot.py`, `examples/site_client.ts`,
`tools/tests/test_api_contract.py`.

### Банк

`EconomyModule` теперь поддерживает:

- переводы онлайн-игрокам;
- `payname` для офлайн-игрока по имени из `cmv4_players`;
- `payuuid` для офлайн-игрока по UUID;
- подтверждение с одноразовым токеном и сроком 30 секунд;
- блокировку счетов в детерминированном порядке;
- `FOR UPDATE`, проверку валюты/владельца/статуса, `Math.addExact`;
- журнал `cmv4_bank_ledger` и `cmv4_bank_transfers`;
- идемпотентные ключи;
- `/cmeco admin reconcile` — сверка баланса с последней записью журнала;
- `/cmeco reload` — перечитывание конфигурации;
- публикацию статистики и leaderboard.

Схема `db/migrations/20261217_018_platform_bank_safety.sql` добавляет лимиты,
сохранённых получателей и аудит. Она аддитивная, но **не применялась** к
рабочей БД.

### Выборы

`ElectionModule`:

- добавлена стадия `CAMPAIGN`;
- программы кандидатов можно менять в кампании (`/cmelection program`);
- сохранена защита от повторного голосования и тайна отдельного бюллетеня;
- реализован второй тур через `Ballot`;
- добавлена история президентов с сохранением в файле и публикацией
  `elections/history`;
- события открытия/голосования/победы/смены президента публикуются в API.

Файловое хранилище остаётся переходным; перенос в PostgreSQL требует
отдельной проверки на копии и не заявлен выполненным.

### Аутентификация

`auth.AuthModule`:

- выключен по умолчанию (`config/copimine/auth.properties`, `enabled=false`);
- читает AuthMe-таблицу через SQLite или PostgreSQL JDBC;
- проверяет BCrypt, SaltedSHA и SHA256 legacy-хеши без перезаписи пароля;
- `/login`, `/register`, `/authstatus`, `/authcheck <name> <password>` (admin);
- блокирует чат и взаимодействия до входа; mixin `AuthCommandMixin` не
  пропускает чужие команды до логина;
- не заменяет AuthMe на публичном сервере и требует проверки копии БД.

Драйверы SQLite/JBCrypt/PostgreSQL вложены в JAR и загружаются из
`META-INF/copimine-libs`; секреты в JAR не входят. В локальной проверке
`AuthModule` с включённым SQLite URL загрузил драйверы и поднял сервер без
ошибок. Реальный вход игрока и AuthMe-копия ещё не проверены.

### Алхимия

`AlchemySession` — детерминированная мини-игра из четырёх стадий с энергией,
стабильностью, запасом, качеством и провалом. `Laboratory` использует её,
выдаёт 1–3 предмета по качеству и сохраняет ограничение по времени/стойке.
Старый `Resonance` оставлен для обратной совместимости тестов.

### Прочие сервисы

`PlatformServicesModule`: `/spawn`, `/setspawn`, TAB header/footer, безопасная
очистка старых item-сущностей с исключением `copimine.event` и `/clearlag`.

`ApiModule` публикует `server/status`, `event`, `worlds`, `players`.

## Проверки

- `python tools/fabric-26.4/build.py` — PASS.
- `TrampleTest` — PASS, включая 997 alchemy seeds и ballot/tie checks.
- `AssetTest` — PASS.
- dedicated Fabric 26.4 — `Done`, `COPIMINE_RIFT_READY`.
- HTTP health/status/artifacts/elections — PASS на локальном стенде.
- `python -m pytest -q tools/tests/test_api_contract.py` — 4 passed.
- AuthModule с включённым SQLite URL — загрузка драйверов без ошибки
  (реальный вход игрока не проверялся).

## Известные ограничения

- AuthMe gate не блокирует все команды/движение на уровне ядра; нужен
  отдельный mixin/command gate до production.
- Election и часть bank-настроек остаются в файле/требуют PostgreSQL-копии.
- Миграция 018 не применялась; данные не менялись.
- Публичный сервер не переключался.
- Визуальная приёмка GUI/алхимии не выполнялась.
- Часть сторонних плагинов (BlueMap, Chunky, GrimAC, VoiceChat, Emotecraft,
  ImageFrame, GSit, LuckPerms) требует отдельных совместимых модов или
  собственной реализации.

## Следующий шаг

1. Проверить AuthModule на копии AuthMe SQLite с реальным BCrypt-хешем и
   добавить полный command/movement gate.
2. Перенести Election и bank limits на PostgreSQL-копию, применить миграцию
   018 и сверить журналы.
3. Расширить API private owner flow и webhook-доставку с повторной проверкой
   подписи.
4. Проверить GUI банка/выборов/алхимии в реальном клиенте.
5. Передать ветку Codex для интеграции; не переключать 25565.