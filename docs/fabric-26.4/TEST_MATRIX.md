# Матрица проверок Fabric 26.4

Все проверки ниже выполнялись в этой смене. «PASS» означает фактический
результат, а не намерение.

| Проверка | Команда / артефакт | Результат |
|---|---|---|
| Компиляция всех domain-правил | `python tools/fabric-26.4/build.py` | PASS |
| TrampleTest: копыта, фронты, урон, прыжок | build.py step | PASS |
| AssetTest: геометрия и 4 клипа Стража | build.py step | PASS (2856 вершин на клип) |
| Проверка entrypoints/JAR | build.py | PASS |
| Проверка текстур/моделей артефактов и звуков | build.py | PASS |
| Старт dedicated Fabric сервера | локальный `java -jar fabric-server-launch.jar` | PASS, `Done` |
| `COPIMINE_RIFT_READY 26.4` | server log | PASS |
| `/cmrift selftest` | RCON, clean flat `eventflat` | PASS: 7 волн + 4 формы Стража |
| `/cmrift selftest` | RCON, старый рельефный `integration` | BLOCKED на Wave 6: нет точки башни |
| W1: 300-тиковое удержание | TrampleTest / `ChargeItem` | PASS (код и константа), клиент не проверен |
| W5: 5–10 циклов по составу | TrampleTest `BlackFogTimingPolicy` | PASS |
| W3: последовательные порталы | `cmrift selftest` | PASS: на волне 3 одна сущность |
| W4: масштаб обелисков 3–6 | `tickWave4` | сборка; состав не проверен в клиенте |
| Boss one-shot 50%/20%/10% | `RunState` round-trip | PASS |
| Мобильная Последняя печать | `LastSealController` | сборка + selftest без игроков; бой BLOCKED |
| Восстановление после stop/restart | RCON `stop`, restart, `cmrift status` | PASS: `RECOVERY_REQUIRED` |
| `/cmrift resumeempty` | RCON | PASS: `WAVE_1` |
| `/cmartifacts list` | RCON | PASS |
| `/cmnarcotics list` | RCON | PASS |
| `/cmelection status` | RCON | PASS |
| `/cmadmin performance` | RCON | PASS |
| `/cmblocks list` | RCON | PASS: 3 service blocks |
| Сервисные крафты | `data/copimine/recipe` | PASS: три рецепта загружаются |
| `/cmmap status` + `/api/v1/map` | RCON + loopback HTTP | PASS: BlueMap 5.31, 127.0.0.1:8100 |
| `setblock ... copimine:bank_terminal` | RCON | PASS |
| Алхимический котёл | `UseBlockCallback` | BLOCKED: реальный клиент не проверялся |
| Наркотические эффекты | `NarcoticsModule` | BLOCKED: визуал/управление в клиенте не проверялись |
| Новые вещества | `/cmnarcotics list` | PASS: 12, включая 3 адских |
| Trip-визуал | `TripVisuals`, `TripPlayerRendererMixin` | сборка; плавный ramp 0.9 с, клиент не проверен |
| Voice pitch | `TripVoicechatPlugin` + voicechat 2.6.28 | PASS: plugin loaded; реальный голос не проверен |
| Эхо с луком | `EchoDuel` | сборка; бой с игроком не проверен |
| Все интерфейсы блоков | — | BLOCKED: реальный клиент не проверялся |
| Preview deploy | `deploy-preview.sh` | PASS, exit 0, port 25589 |
| Реальный клиент/визуал | — | BLOCKED |
| PostgreSQL на копии | — | BLOCKED |
| Публичный Paper | — | остановлен; порт 25565 переведён Codex в whitelisted Fabric staging |

## Неподтверждённые пункты

- HUD, шейдеры, звук, скины и анимации в живом клиенте.
- Попадания и урон в PvP, смерть, рестарт во время боя.
- Выдача наград и статуи в реальном мире.
- Совместимость с существующей AuthMe/LuckPerms/PostgreSQL.
- Нагрузка RX 6600 в новой архитектуре; новые эффекты ограничены
  программно, но профилирование в клиенте не проводилось.