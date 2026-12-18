# End Rift — статус реализации в Fabric

**Исторический срез до интеграции 0.12.3.** Не используйте старые PARTIAL/BLOCKED как итог: в частности, в официальной W2 теперь есть вступление 360 тиков, а W6, четыре формы и награда проверены на настоящем выделенном сервере. Настоящий клиент владельца по-прежнему не проверялся. Актуальные доказательства и факт выкладки: [отчёт 0.12.3](RELEASE_0.12.3_RU.md), [матрица самописных модулей](SELF_WRITTEN_RELEASE_MATRIX.md).

Обозначения: **PASS** — проверено автоматически; **RUNTIME** — код
исполняется на выделенном сервере; **PARTIAL** — реализована часть;
**BLOCKED** — нет проверки/данных; **TODO** — не реализовано.

| Система | Код | Проверка | Статус |
|---|---|---|---|
| Волна 1: носители и ядро | `tickWave1`, `ChargeItem`, `Core` | TrampleTest: 300-tick hold; selftest spawn/tick | PARTIAL: реальный предмет и удержание, pickup/hold в клиенте не проверены |
| Волна 2: три подволны, метка | `tickWave2`, `rotateWaveTwoMark` | selftest; 20-секундная ротация | PARTIAL: интро 18 секунд и полная сцена не реализованы |
| Волна 3: три портала | `tickWave3`, `Portal` | selftest | RUNTIME |
| Волна 4: обелиски и отражение | `tickWave4`, `Fireball.reflect` | selftest; отражение без игрока не проверено | PARTIAL |
| Волна 5: 5–10 циклов тумана | `tickWave5`, `Fog` | selftest; TrampleTest границ состава | PARTIAL: Wither/Slowness, точные окна и визуал не проверены |
| Волна 6: Таран | `tickWave6`, `Ram`, `RamMotion` | selftest на локальной площадке BLOCKED (нет места башни) | PARTIAL |
| Волна 7: Варден, стрелки, Архимаг, Эхо | `tickWave7` | selftest | PARTIAL |
| Личное Эхо: скин/экипировка | `EchoRenderer`, `Echo.owner` | AssetTest не покрывает | PARTIAL |
| Страж: 4 фазы | `tickBoss`, `BossPhasePolicy` | selftest; TrampleTest one-shot flags | PARTIAL |
| Мобильная Последняя печать | `LastSealController` | сборка; четыре временных семейства | PARTIAL: native combat не проверен |
| 50% repel и распад 20/10% | `applyBossRepel`, `applyBossDestruction` | сборка; durable flags | PARTIAL |
| Луч, залпы, слэм, гейзеры | `castBossAbility` | selftest | PARTIAL: грудной луч мобильной фазы ещё не переписан |
| Ядро/портал/обелиск/щупальца | `RiftStructures` | компиляция; визуал BLOCKED | PARTIAL |
| Смерть и награда один раз | `bossDefeated`, `finishVictory`, `RewardLedger` | нет живого прогона | PARTIAL |
| Статуи победителей | `Statue`, `StatueRenderer`, `buildMonument` | компиляция; визуал BLOCKED | PARTIAL |
| Музыка | `RiftSounds`, `playMusic` | JAR содержит OGG; звук в клиенте BLOCKED | PARTIAL |
| HUD волн/босса | `EventHud` | компиляция; визуал BLOCKED | PARTIAL |
| Визуальный шум волн | `RiftVfx`, `RiftClient` | бюджет 24, короны/лишние следы убраны | PARTIAL: клиент не проверен |
| Блоки сервисов | `platform.PlatformBlocks` | `cmblocks list`, `setblock` | PARTIAL: интерфейсы в клиенте не проверены |
| Алхимия в котле | `Laboratory` + `UseBlockCallback` | условия котла/огня/аметиста | PARTIAL: реальный клиент не проверен |
| Туман/безопасная зона | `Fog`, `EventHud` | серверный цикл | PARTIAL |
| Очистка и рестарт | `cleanup`, `RunState`, `RECOVERY_REQUIRED` | selftest + старт сервера | PARTIAL |
| Редактор данжа | `dungeon.*` | TrampleTest раскладки | PARTIAL |
| 33 плагина | см. `PLUGIN_PARITY.md` | — | PARTIAL/TODO |

## Что нельзя называть готовым

- Реальный клиент 26.4 не запускался: внешний вид, звук и анимации не
  подтверждены.
- Нет подтверждённого боя с живым игроком, смерти, рестарта посреди боя и
  повторного входа.
- Нет подтверждённой выдачи наград и статуй в реальном мире.
- Нет миграции рабочей PostgreSQL и инвентарей.
- Публичный порт 25565 уже переведён Codex в whitelisted Fabric staging;
  эта ветка его не переключает и не меняет его мир/базу.
- Селект-тест на чистом плоском `eventflat` — PASS; на старом рельефном
  локальном `integration` — BLOCKED на Wave 6 из-за отсутствия точки башни.