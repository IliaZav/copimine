# End Rift — статус реализации в Fabric

Обозначения: **PASS** — проверено автоматически; **RUNTIME** — код
исполняется на выделенном сервере; **PARTIAL** — реализована часть;
**BLOCKED** — нет проверки/данных; **TODO** — не реализовано.

| Система | Код | Проверка | Статус |
|---|---|---|---|
| Волна 1: носители и ядро | `RiftService.tickWave1`, `Carrier`, `Core` | selftest, spawn/tick | RUNTIME |
| Волна 2: три подволны, метка | `tickWave2` | selftest | RUNTIME |
| Волна 3: три портала | `tickWave3`, `Portal` | selftest | RUNTIME |
| Волна 4: обелиски и отражение | `tickWave4`, `Fireball.reflect` | selftest; отражение без игрока не проверено | PARTIAL |
| Волна 5: пять циклов тумана | `tickWave5`, `Fog` | selftest | RUNTIME |
| Волна 6: Таран | `tickWave6`, `Ram`, `RamMotion` | selftest, TrampleTest | RUNTIME |
| Волна 7: Варден, стрелки, Архимаг, Эхо | `tickWave7` | selftest | PARTIAL |
| Личное Эхо: скин/экипировка | `EchoRenderer`, `Echo.owner` | AssetTest не покрывает | PARTIAL |
| Страж: 4 фазы | `tickBoss`, `BossPhasePolicy` | selftest | PARTIAL |
| Луч, залпы, слэм, гейзеры | `castBossAbility` | selftest | PARTIAL |
| Ядро/портал/обелиск/щупальца | `RiftStructures` | компиляция; визуал BLOCKED | PARTIAL |
| Смерть и награда один раз | `bossDefeated`, `finishVictory`, `RewardLedger` | нет живого прогона | PARTIAL |
| Статуи победителей | `Statue`, `StatueRenderer`, `buildMonument` | компиляция; визуал BLOCKED | PARTIAL |
| Музыка | `RiftSounds`, `playMusic` | JAR содержит OGG; звук в клиенте BLOCKED | PARTIAL |
| HUD волн/босса | `EventHud` | компиляция; визуал BLOCKED | PARTIAL |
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
- Публичный сервер не переключался.