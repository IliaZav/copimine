# Codex handoff — Fabric 26.4

**Историческая передача.** Для продолжения именно интегрированного выпуска 0.12.3 сначала используйте [новый промт](DEEPSEEK_HANDOFF_RU.md), а не ранние сведения о статусе. Актуальные доказательства и факт выкладки: [отчёт 0.12.3](RELEASE_0.12.3_RU.md), [матрица самописных модулей](SELF_WRITTEN_RELEASE_MATRIX.md).

## Ветка и коммит

- Ветка: `deepseek/fabric-26.4-full-migration`
- База: `codex/fabric-26.4-migration` @ `4377974f81af5cd8d90f4777e8a4b3b193e46c4e`
- Первый коммит смены: `39a0c367` (Fabric runtime, сущности, HUD, музыка,
  документация). Проверить `git log --oneline -3` перед ревью: возможны
  дополнительные коммиты.
- GitHub: ветка отправлена в `IliaZav/copimine`.

## Что перенесено полностью в этом срезе

- Компиляция **всех** чистых domain-правил EndEvent (317 файлов) и dungeon
  domain в мод; 808 классов.
- Собственные типы сущностей и серверный `RiftService` с семью волнами,
  переходами, боссом, очисткой, сохранением и наградным журналом.
- `WorldModule.openEnd` — победа открывает Энд через сохраняемое состояние.
- HUD волн/босса, пакеты состояния/эффекта/тумана, batched VFX.
- 28 оригинальных OGG и музыкальный директор.
- Artifacts: 7 нативных предметов с реальными эффектами и серверными
  кулдаунами.
- Election: файловая state-machine с заявками, допуском, голосованием, вторым
  туром, президентом и сохранением.
- Economy: PostgreSQL-адаптер к `cmv4_bank_accounts/ledger/transfers` с
  транзакциями, `FOR UPDATE`, идемпотентными ключами и отдельным executor.
  Без настроенного URL драйвер/баланс не подменяются.
- Admin: `/cmadmin` players/heal/feed/clear/tp/inventory/event/performance/world.
- Dungeon: расширенные типы областей и запрет установки блоков в защищённой
  зоне.

## Что перенесено частично

- Анимации Стража: подключены CAST clip-ы, но не все фазы/щупальца.
- Эхо: скин/экипировка и базовый PvP AI; нет полного предсказания привычек.
- Арена 4-й фазы: магма-кольцо и щупальца, но без полноценного обрушения
  секторов и потолочного ядра.
- Dungeon GUI: команды поддерживают 14 типов, GUI показывает три вкладки.
- VFX: упрощённые меши; визуальная приёмка не выполнена.

## Проверки

| Проверка | Результат |
|---|---|
| `python tools/fabric-26.4/build.py` | PASS |
| `TrampleTest` | PASS |
| `AssetTest` (геометрия Стража) | PASS |
| Локальный Fabric 26.4 сервер | PASS, `Done`, `COPIMINE_RIFT_READY` |
| `/cmrift selftest` (7 волн + босс) | PASS |
| `/cmartifacts list` | PASS |
| `/cmelection status` | PASS |
| Изолированный деплой | PASS, см. `DEPLOYMENT.md` |
| Живой клиент/визуал | BLOCKED (не запускался) |
| PostgreSQL миграция | BLOCKED (нет копии/доступа в этой сессии) |

## SHA-256

- Задеплоенный на стенд JAR: `5925daca9fa32f5d277e31b9055e22ea86157cc5bd7b9883dd37141090f4beec`.
- Последняя локальная сборка:
  `ed3d34702e3804eec6de76b18c8f691f365b5a5cff8feeda81d4aebab141fc46`.
- Последний коммит смены: `825661b1` (проверить `git log`).
- Выкладка последней сборки PENDING: SSH хоста закрывал соединение; стенд
  остаётся на `5925daca...`.
- Старый JAR до смены:
  `42d51d7e53c46d2b9bd476f7402f382d253a455f4dddc616620f9259fdff9bd1`.

## Сервисы

- Перезапускался только `copimine-fabric-preview.service` (127.0.0.1:25589).
- `copimine-game.service` (Paper 25565) не перезапускался.
- Резервная копия JAR: `/var/backups/copimine-fabric-preview/`.

## Что требует ревью Codex

1. Реальный клиент 26.4: загрузка моделей, текстуры, HUD, звук, FPS.
2. Бой: попадания Рама/Эха/Стража, синхронизация анимации и урона, смерть,
   рестарт посреди волны, повторный вход.
3. Награды: ровно один раз, статуи, сохранение права при отключении.
4. Economy/election: сверка с рабочей PostgreSQL на копии, UUID и идемпотентность.
5. Dungeon: взрывы/жидкости/поршни, откат, пересечения, GUI.
6. Проверить, что `selftest` не оставляет мобов/блоков/файлов на стенде.

## Важное ограничение

Наличие класса, команды или успешной компиляции не означает, что механика
играбельна. Всё, что не проверено в реальном клиенте, помечено BLOCKED или
PARTIAL, а не PASS.

## Platform continuation (DeepSeek, 2026-12-17)

- Branch: `deepseek/fabric-platform-overhaul`
- Base: `b115fd5a58d5532d9e0f90b17fd36a08bc5681cd`
- Worktree: `D:\Desktop\Copimine\copimine-platform-overhaul`
- Local artifact: `build/fabric-26.4/CopiMine-26.4-preview.jar`
  SHA-256 `1523bd9d471cb63c0aec411c9fb5a78eeb55ce1191f17844192d3866731057fe`
  (rebuild before handoff; the hash changes with source).
- New API contract: `docs/api/openapi.yaml`, `docs/api/README.md`.
- New isolated tests: `tools/tests/test_api_contract.py` (4 passed).
- Detailed platform status: `docs/fabric-26.4/PLATFORM_OVERHAUL.md`.

No public server, Paper database, or production AuthMe database was modified.
The latest local dedicated server started with `Done` and
`COPIMINE_RIFT_READY 26.4`; HTTP `/api/v1/health`, `/server/status`,
`/artifacts`, `/elections/history` were exercised on loopback.