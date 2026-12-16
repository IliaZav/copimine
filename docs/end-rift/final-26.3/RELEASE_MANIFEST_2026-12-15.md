# Кандидат V7 — манифест выкладки (2026-12-15)

Составлен по §19.3 мастер-спеки: SHA исходников, версии стека, SHA-256 и размер
каждого фактически поставляемого файла, назначение, зависимость и порядок
отката. Ни один хеш здесь не «примерный»: каждый снят `certutil`/`sha256sum`
с того файла, который будет установлен.

## Исходники

| Поле | Значение |
|---|---|
| Ветка | `deepseek/end-rift-v7-full-rework` |
| Коммит кандидата | `4166a17d` + незакоммиченные правки 2026-12-16 (см. раздел «Обновление 2026-12-16») |
| Продуктовый коммит артефакта | `033903c2467e9fc750f5cee4624a19f2fb538867d113c272b03408be34841481` (сборка 2026-12-16) |
| Предыдущий закоммиченный | `fe1ecb48` |
| Клиент | Minecraft 26.3 / Fabric Loader 0.19.5 / Loom 1.19.1 |
| Сервер | Paper 26.3 build 205 (`paper-26.3-205.jar`, 55 242 379 B, SHA-256 `…cce9968`) |
| JDK | Temurin 25.0.4.1 |
| Gradle | 9.8.1 |

## Поставляемые файлы

| Файл | Назначение | Размер | SHA-256 |
|---|---|---|---|
| `CopiMineEndEvent-26.3.jar` | весь End Rift: волны 1–7, Страж (4 фазы), Последняя печать, победа, уборка | 3 393 500 B | `033903c2467e9fc750f5cee4624a19f2fb538867d113c272b03408be34841481` |
| `CopiMineDungeon-26.3.jar` | без изменений; совпадает с уже установленным | 339 001 B | `48c6fb4e1ad67670d41a97a695b37880d38f54f1c27aa7271fd67f412d55eb1b` |
| `CopiMineClient-0.1.5+26.3.jar` | клиент Fabric: HUD Стража, Эхо, Kagune, крылья Тарана | 40 575 993 B | `ce8102e111ac407b412d12233d09cef49aa02417d7f964f9de06b39856295f7a` |
| клиентский SHA-512 | пин `profile.lock.json` | — | `9ebc8a87…fe9e14e` |
| `CopiMineResourcePack-26.3.zip` | ресурспак миграции | 34 299 432 B | `cb14d7867b5b6c6f2c5dd84b8e19de24f457a4c0d171d70021680fc9b49ff13e` |

Сервер получает **только** `CopiMineEndEvent.jar` (переименование кандидата при
установке). Клиент и ресурспак распространяются своим каналом; на прод-хост они
не копируются.

## Что было на проде до выкладки (2026-12-15, 19:06 +07)

| Файл | Было | Стало |
|---|---|---|
| `plugins/CopiMineEndEvent.jar` | 3 381 403 B, `62c26f57…` (14.12 00:44 +07) | `c9b9b831…` |
| `plugins/CopiMineDungeon.jar` | 339 001 B, `48c6fb4e…` | без изменений (байт-в-байт) |

Служба `copimine-game` — `active`, `NRestarts=0`. Живой ивент стоял в
`RECOVERY_REQUIRED` (`event=9d9555be…`, `generation=63`, причина
`WAVE7_NAMED_ECHO_RUNTIME_FAILED:c88df564…`); см. журнал приёмки. **Кандидат
этот дефект не лечит.** `plugins/CopiMineEndEvent/event-state.yml` был сохранён
в `phase: RECOVERY_REQUIRED` и не содержал ни испытаний, ни ростер, поэтому
рестарт ничего бы не возобновил, а плагин на загрузке печатает
`End Rift state requires recovery; no gameplay session will start until an admin
resets/rebuilds it.` Штатный выход — `/cmend reset confirm` (End world, player
data и DB не затрагиваются).

Порядок из-за этого был строгим: сначала `/cmend reset confirm` на старом jar,
затем выкладка и рестарт. Иначе `scripts/deploy_end_rift_candidate.sh` видит
`SEVERE` от самого плагина на загрузке и откатывается. Сброс выполнен
2026-12-15 19:06 +07 по прямому разрешению владельца (через локальный RCON);
ответ сервера: «Сброшен только event progress; world и player data не
затронуты». Фаза стала `COLLECTING`, `recovery-reason: ''`.

## Результат выкладки (2026-12-15 19:35 +07): DEPLOY_OK

Выполнена по указанию владельца «без ci выкладывай» (`2586111c` меняет только
скрипт выкладки и журнал; сам jar `c9b9b831…` ранее прошёл зелёный CI на
`77e02b4c`).

| Поле | Значение |
|---|---|
| Бэкап | `/opt/copimine-game/backups/end-rift-v7-merge-20261215T140713Z` |
| `previous_end` | `c9b9b831…` |
| `installed_end` | `d15b8e00947c6bc686f3d846b5fba9a83825c43afaef6fd5ecb504338c8fa8b4` |
| `installed_dun` | `48c6fb4e1ad67670d41a97a695b37880d38f54f1c27aa7271fd67f412d55eb1b` |
| Boot | `Enabling CopiMineEndEvent v0.1.0`, `Enabling CopiMineDungeon v1.0.0`, `Done (46.954s)!` |
| Health | `severe_or_error_count=0`, `service_active=active` |
| На диске | оба хеша совпали, mtime jar 2026-12-15 21:07:14 +07 |
| Служба | `active`, `NRestarts=0` |
| Smoke (`cmend status` через RCON) | `state=COLLECTING`, `requiredPlayers=2`, арена на месте, ресурсы 0, `wave=0`, `event-mobs=0`, `boss=none`, `endUnlocked=false`, `victory=NONE` |

Первая попытка в тот же день откатилась по ложному признаку: в окно health
попала `ERROR` старого процесса (RCON async при остановке). Окно перенесено
после `systemctl restart` (`2586111c`), проверка осталась строгой — по-прежнему
нуль `SEVERE|ERROR` и строка `Done` для нового boot'а.

Клиент владельца на момент выкладки не совпадает с кандидатом
(40 576 521 B / `57f095c5…` против 40 575 993 B / `9ebc8a87…`); клиент ставит
владелец.

## Порядок выкладки

1. `sudo -n systemctl is-active copimine-game` + проверка, что нет игроков в
   бою (§19.3 п.1). При активном чужом бою — отложить, записать причину.
2. Резервная копия: оба JAR, каталог состояния `plugins/CopiMineEndEvent/`,
   `config/`, и (при необходимости откатa) снимок мира — в
   `/opt/copimine-game/backups/end-rift-v7-<UTC>`, с записью размеров и хешей.
3. Staging вне живого каталога: `/tmp/end-rift-deploy/`, проверить SHA-256
   против таблицы выше **на сервере**, не на клиенте.
4. `scripts/deploy_end_rift_candidate.sh <EXPECT_END> <EXPECT_DUN>`: установка с
   сохранением владельца/прав (`copimine-game:copimine`, 640), рестарт только
   `copimine-game`, ожидание `Done (…)` до 180 с, подсчёт `SEVERE|ERROR`.
5. Проверить фактические хеши установленных файлов и строки
   `Enabling CopiMineEndEvent`.
6. Игра: доступная проверка тем же кандидатом (волны, Страж, печать) — силами
   владельца; без неё комплект остаётся кандидатом.
7. Откат при падении, несовместимости или блокирующей регрессии: скрипт сам
   возвращает оба JAR из бэкапа и рестартует службу; проверить
   `rollback_active=active` и хеши.

## Чего в манифесте нет и почему

* Миграции БД нет — схема не менялась, `CopiMineDungeon` не менялся.
* Тестовые миры, награды и секреты не копируются.
* Нативные доказательства волн/Стража/печати этим манифестом не заявляются:
  они `BLOCKED` до прогона владельца.


## Обновление 2026-12-16 — P0 возврат Эха и актуальный headless-driver

Ветка `deepseek/end-rift-v7-full-rework`, базовый HEAD `4166a17d`.

### Изменения исходников

- `Wave7EchoLoginObserver` — потокобезопасное ограниченное наблюдение pre-login
  (`ConcurrentHashMap`, TTL 180 с, cap 128, токен подключения и проверка адреса)
  вместо общего `LinkedHashMap` из `AsyncPlayerPreLoginEvent`.
- `DuelRecord.ownerReturnRearms` — бюджет продлений (максимум 2) сохраняется в
  snapshot schema 7; schema 4/5/6 строго мигрируют с нулевым счётчиком.
- Продление срока Эха согласовано с `AttemptLifecycleController`: оба срока
  двигаются вперёд одной транзакцией, при отказе сохранения выполняется откат;
  `tickNamedEchoDuel` больше не использует зашитые `120_000L`, а берёт
  `wave7ReturnGraceMillis()`.
- Штатное истечение окна одного участника при живых остальных больше не
  переводит всю попытку в `RECOVERY_REQUIRED`: владелец выводится из активного
  состава и его незавершённое обязательство Эха снимается
  (`abandonPersonalEchoOwner`) без квитанции смерти/победы и без награды;
  последний оставшийся участник по-прежнему уходит в законный all-dead wipe.
- `tests/RunEndRiftOfficialTwoPlayerLive.ps1` и обёртки 5/10 игроков:
  разрешена рабочая ветка, runtime `end-rift-server-26.3`, удалён профиль
  Ritual Sphere; W6 ждёт `RIFT_RAM_AWAKENING` и `END_RIFT_WAVE_COMPLETE wave=6`;
  W7 идёт по `END_RIFT_NAMED_WAVE7_TRIALS_READY` (WARDEN → PERSONAL_ECHO →
  MOBILE_MARKSMAN → RIFT_ARCHMAGE) и четырём фазам `AWAKENING/RIFT/OVERLOAD/LAST_SEAL`.
- Боты (`LocalEndRiftMobCombatBot.js`, `LocalEndRiftBot.js`,
  `LocalEndRiftObeliskBot.js`, `LocalEndRiftBossCombatBot.js`): протокол 26.1
  (ViaBackwards → Paper 26.3), последовательная общая арена W7
  (`END_RIFT_WAVE7_SEQUENTIAL=1`), цели `pillager/giant/evoker/ravager`.
- `scripts/...` не менялись; runtime-конфиг тестового стенда возвращён в
  исходное состояние (`enable-rcon=false`, `white-list=false`).

### Артефакт

| Файл | Размер | SHA-256 |
|---|---|---|
| `build/minecraft-26.3/plugins/jars/CopiMineEndEvent-26.3.jar` | 3 393 500 B | `033903c2467e9fc750f5cee4624a19f2fb538867d113c272b03408be34841481` |
| `CopiMineDungeon-26.3.jar` | 339 001 B | `48c6fb4e1ad67670d41a97a695b37880d38f54f1c27aa7271fd67f412d55eb1b` (без изменений) |
| `CopiMineClient-0.1.5+26.3.jar` | 40 575 993 B | `ce8102e111ac407b412d12233d09cef49aa02417d7f964f9de06b39856295f7a` (не пересобирался) |

Пин обновлён в `tools/minecraft-26.3/server-plugins.lock.json`,
`OWN_PLUGIN_INVENTORY.json` и `tests/test_minecraft_migration_server_plugins.py`;
предыдущий `d15b8e00…` сохранён первым в `replaceSha256`.

### Доказательства и ограничения

- `python .opencode/tools/run_pure_java_tests.py`: **285 passed, 0 failed**,
  включая новые `Wave7EchoReturnArchitectureTest` и расширенные
  `RealitySplitEchoDuelSnapshotTest`/`EchoDuelCombatPolicyTest`.
- Целевой `pytest` по затронутым контрактам: **383 passed, 1 skipped**.
- Локальный реальный Paper 26.3 + два Mineflayer-бота: оба подключились,
  прошли локальный V4 handshake (`CURRENT_CLIENT_BRIDGE_V4_PASS players=2`),
  `CURRENT_SETUP_PASS`; официальный старт заблокирован
  `END_RIFT_OFFICIAL_SITE_BLOCKED reason=нет коридора или защищённой комнаты`
  (тестовый runtime не содержит настроенного site plan/данж-комнаты).
  Полное естественное прохождение W1–W7 не заявляется.
- Визуальная/GPU-проверка — `OWNER_VISUAL_PENDING`.
- Выкладка на прод в этой сессии не выполнялась.
