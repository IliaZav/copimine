# Паритет 33 серверных плагинов

Это исходная инвентаризация соответствий старой Paper-сборки и Fabric, а не статус установленной версии 18.12.2026. Часть строк ниже предшествует настоящим проверкам терминала, выборов, физического данжа и боя. Актуальные доказательства и факт выкладки: [отчёт 0.12.3](RELEASE_0.12.3_RU.md), [матрица самописных модулей](SELF_WRITTEN_RELEASE_MATRIX.md).

Таблица фиксирует фактическое состояние, а не намерение. «Код» означает
существующий модуль Fabric; «runtime» — исполнялся на выделенном сервере.

| # | Старый плагин | Новый модуль / аналог | Код | Runtime | Осталось |
|---|---|---|---|---|---|
| 1 | AuthMe | `auth.AuthModule` (AuthMe SQLite/Postgres BCrypt/SHA) | да | копия | по умолчанию OFF. На копии прочитано 7 строк. Проверить вход, респавн, повторный вход, ограничения до логина |
| 2 | AuthEffects | `AuthModule` login sound/speed | частично | нет | logout effects, particles |
| 3 | BlueMap | BlueMap 5.31 Fabric, закреплён в `fabric-mods.json` | да | нет | установить мод, loopback 8100, проверить рендер |
| 4 | Chunky | внешний мод | нет | нет | предгенерация |
| 5 | ClearLag | `platform.PlatformServicesModule` | да | да | лимиты по типу, исключения |
| 6 | CoreProtect | server/worlds + journal | частично (`BlockJournal`) | нет | журнал и откат построек |
| 7 | Emotecraft | внешний мод | нет | нет | лицензия и совместимость |
| 8 | EntityClearer | `PlatformServicesModule` (items) | частично | да | мобы, чанки, лимиты |
| 9 | EssentialsX | `PlatformServicesModule` (`/spawn`) | частично | да | команды, права, тп |
| 10 | EssentialsXChat | server/administration | нет | нет | чат |
| 11 | EssentialsXSpawn | `PlatformServicesModule` (`/spawn`,`/setspawn`) | да | да | точки мира |
| 12 | GrimAC | внешний античит | нет | нет | проверить 26.4 |
| 13 | GSit | внешний мод | нет | нет | сидения |
| 14 | ImageFrame | внешний мод | нет | нет | изображения |
| 15 | LuckPerms | Fabric 5.5.95, H2 и contexts.json | внешний | копия | Проверить соответствие узлов команд Bukkit и Fabric |
| 16 | PacketEvents | protocol | частично | нет | свои пакеты уже есть |
| 17 | PlaceholderAPI | `PublicFeed`/`ApiModule` | частично | да | подстановки для чата |
| 18 | ProtocolLib | protocol | частично | да | только свои пакеты |
| 19 | TAB | `PlatformServicesModule` tab header/footer | да | да | полноценный TAB |
| 20 | VaultUnlocked | `EconomyModule` | да | нет | интерфейс Vault |
| 21 | VoiceChat | Simple Voice Chat 2.6.28 Fabric + `TripVoicechatPlugin` | да | сервер | голосовой pitch для trip-эффектов; клиентский voicechat-мод обязателен |
| 22 | WorldEdit | dungeon editor | частично (`dungeon.*`) | да | выделение/копирование/отмена |
| 23 | WorldGuard | dungeon protection | частично (`DungeonLayout`) | да | взрывы, жидкости, поршни |
| 24 | CopiMineWorldCore | `WorldModule` | да | да | GUI, восстановление границ |
| 25 | CopiMineEconomyCore | `EconomyModule` (PostgreSQL adapter, offline pay, reconcile) | да | нет | проверка на копии БД, ATM/PIN/UI |
| 26 | CopiMineElectionCore | `ElectionModule` (phase machine, campaign, history) | да | да | PostgreSQL, UI, сверка |
| 27 | CopiMineArtifacts | `Artifacts` (7 нативных предметов) | да | да | полный каталог, PDC, рецепты |
| 28 | CopiMineNarcotics | `NarcoticsModule` + `AlchemySession` | да | да | шейдерный мост, полный lifecycle |
| 29 | CopiMineUltimateAdminPlus | `AdminModule` | да | да | все разделы, GUI, аудит |
| 30 | CopiMineWebsiteBridge | `PublicFeed` + `ApiModule` | да | да | OpenAPI, webhooks, private API |
| 31 | CopiMineSkins | client skin resolver | частично (`EchoRenderer`) | нет | кэш, тонкие руки, статуи |
| 32 | CopiMineDungeon | `dungeon.*` | частично | да | полный редактор и защита |
| 33 | CopiMineEndEvent | `event.*` + domain | частично | да | полный бой и визуал |

## Сохранность данных

Рабочая PostgreSQL, Paper-миры, инвентари и права **не изменялись**.
Репетиция на копии описана в REVIEW_0.6.md. Основной порт переведён в тестовый режим Fabric с белым списком. Исходный Paper остановлен и сохранён. Любая проверка БД должна выполняться
только на отдельной копии, с сохранением UUID и идемпотентными ключами.

## Запреты

- Не открывать Fabric-сервер в offline-mode без эквивалента AuthMe.
- Не заменять рабочие балансы тестовыми.
- Не считать наличие класса или команды доказательством работы механики.
