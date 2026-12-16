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
| `/cmrift selftest` | RCON | PASS: 7 волн + босс |
| Восстановление после stop/restart | RCON `stop`, restart, `cmrift status` | PASS: `RECOVERY_REQUIRED` |
| `/cmrift resumeempty` | RCON | PASS: `WAVE_1` |
| `/cmartifacts list` | RCON | PASS |
| `/cmnarcotics list` | RCON | PASS |
| `/cmelection status` | RCON | PASS |
| `/cmadmin performance` | RCON | PASS |
| Preview deploy | `deploy-preview.sh` | PASS, exit 0, port 25589 |
| Реальный клиент/визуал | — | BLOCKED |
| PostgreSQL на копии | — | BLOCKED |
| Публичный Paper | — | не изменялся |

## Неподтверждённые пункты

- HUD, шейдеры, звук, скины и анимации в живом клиенте.
- Попадания и урон в PvP, смерть, рестарт во время боя.
- Выдача наград и статуи в реальном мире.
- Совместимость с существующей AuthMe/LuckPerms/PostgreSQL.
- Нагрузка RX 6600 в новой архитектуре; новые эффекты ограничены
  программно, но профилирование в клиенте не проводилось.