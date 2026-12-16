# Паритет 33 серверных плагинов

Таблица фиксирует фактическое состояние, а не намерение. «Код» означает
существующий модуль Fabric; «runtime» — исполнялся на выделенном сервере.

| # | Старый плагин | Новый модуль / аналог | Код | Runtime | Осталось |
|---|---|---|---|---|---|
| 1 | AuthMe | server/auth (не начат) | нет | нет | вход, сессии, UUID, миграция паролей |
| 2 | AuthEffects | server/auth | нет | нет | эффекты входа/выхода |
| 3 | BlueMap | внешний мод/карта | нет | нет | проверить 26.4-сборку |
| 4 | Chunky | внешний мод | нет | нет | предгенерация |
| 5 | ClearLag | server/administration | нет | нет | лимиты и исключения ивента |
| 6 | CoreProtect | server/worlds + journal | частично (`BlockJournal`) | нет | журнал и откат построек |
| 7 | Emotecraft | внешний мод | нет | нет | лицензия и совместимость |
| 8 | EntityClearer | server/administration | нет | нет | очистка без мобов ивента |
| 9 | EssentialsX | server/administration | нет | нет | команды, права, тп |
| 10 | EssentialsXChat | server/administration | нет | нет | чат |
| 11 | EssentialsXSpawn | server/worlds | частично (`WorldModule`) | да | спавн/точки |
| 12 | GrimAC | внешний античит | нет | нет | проверить 26.4 |
| 13 | GSit | внешний мод | нет | нет | сидения |
| 14 | ImageFrame | внешний мод | нет | нет | изображения |
| 15 | LuckPerms | server/permissions | нет | нет | наследование, контексты |
| 16 | PacketEvents | protocol | частично | нет | свои пакеты уже есть |
| 17 | PlaceholderAPI | server/profiles | нет | нет | подстановки |
| 18 | ProtocolLib | protocol | частично | да | только свои пакеты |
| 19 | TAB | client HUD/server | частично (`EventHud`) | нет | список игроков |
| 20 | VaultUnlocked | economy adapter | нет | нет | интерфейс экономики |
| 21 | VoiceChat | внешний мод | нет | нет | лицензия/совместимость |
| 22 | WorldEdit | dungeon editor | частично (`dungeon.*`) | да | выделение/копирование/отмена |
| 23 | WorldGuard | dungeon protection | частично (`DungeonLayout`) | да | взрывы, жидкости, поршни |
| 24 | CopiMineWorldCore | `WorldModule` | да | да | GUI, восстановление границ |
| 25 | CopiMineEconomyCore | `EconomyModule` (PostgreSQL adapter) | да | нет | проверка на копии БД, ATM/PIN/UI |
| 26 | CopiMineElectionCore | `ElectionModule` (durable state machine) | да | да | UI, сверка с рабочей БД |
| 27 | CopiMineArtifacts | `Artifacts` (7 нативных предметов) | да | да | полный каталог, PDC, рецепты |
| 28 | CopiMineNarcotics | `NarcoticsModule` (9 предметов) | да | да | шейдерный мост, полный lifecycle |
| 29 | CopiMineUltimateAdminPlus | `AdminModule` | да | да | все разделы, GUI, аудит |
| 30 | CopiMineWebsiteBridge | website bridge | нет | нет | контракты сайта и БД |
| 31 | CopiMineSkins | client skin resolver | частично (`EchoRenderer`) | нет | кэш, тонкие руки, статуи |
| 32 | CopiMineDungeon | `dungeon.*` | частично | да | полный редактор и защита |
| 33 | CopiMineEndEvent | `event.*` + domain | частично | да | полный бой и визуал |

## Сохранность данных

Рабочая PostgreSQL, Paper-миры, инвентари и права **не изменялись**.
Перенос данных на копии не выполнялся. Любая проверка БД должна выполняться
только на отдельной копии, с сохранением UUID и идемпотентными ключами.

## Запреты

- Не открывать Fabric-сервер в offline-mode без эквивалента AuthMe.
- Не заменять рабочие балансы тестовыми.
- Не считать наличие класса или команды доказательством работы механики.