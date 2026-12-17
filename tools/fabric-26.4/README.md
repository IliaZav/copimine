# CopiMine 26.4 — Fabric

Один JAR для игрока и сервера: Fabric Loader 0.20.1, Fabric API 0.169.4+26.4,
Minecraft 26.4, Java 25. Fabric API вложен в JAR.

## Сборка

```bash
export JAVA_HOME=/path/to/jdk-25
python tools/fabric-26.4/build.py
```

Выход: `build/fabric-26.4/CopiMine-26.4-preview.jar`.
Скрипт компилирует все чистые domain-правила старого EndEvent, запускает
`TrampleTest`, собирает JAR, проверяет entrypoints, ресурсы и запускает
`AssetTest` (геометрия Стража).

## Серверные команды

| Команда | Назначение |
|---|---|
| `/cmrift status` | Состояние арены, попытки, волны и босса |
| `/cmrift arena set <радиус>` | Задать арену в позиции игрока |
| `/cmrift arena setpos <x> <y> <z> <радиус>` | Задать арену из консоли |
| `/cmrift start` / `stop` / `resume` | Официальная попытка |
| `/cmrift wave <1..7>` | Запустить волну |
| `/cmrift boss [1..4]` | Запустить Стража |
| `/cmrift selftest` | Headless прогон 7 волн + босс без наград |
| `/cmrift preview all` | Каталог существ на 30 секунд |
| `/cmrift music <track>` | Предпросмотр трека |
| `/cmrift animation <name>` | Предпросмотр клипа Стража |
| `/cmrift cinematic <name>` | Предпросмотр сцены |
| `/cmrift performance` / `cleanup` | Диагностика и очистка |
| `/cmdungeon editor` | GUI редактора областей и врат |
| `/cmworld ...` | Миры, границы, Незер и Энд; `/cmworld gui` — экран |
| `/cmartifacts give <player> <id>` | Выдать нативный артефакт |
| `/cmnarcotics give <player> <id>` | Выдать нативное вещество |
| `/cmelection ...` | Цикл выборов |
| `/cmeco ...` | PostgreSQL-экономика (если настроена) |
| `/cmadmin ...` | Администрирование |

## Проверки на текущем срезе

- Сборка, `TrampleTest`, `AssetTest` — PASS.
- Выделенный сервер 26.4: `Done`, `COPIMINE_RIFT_READY 26.4`.
- `/cmrift selftest` — PASS.
- `/cmartifacts list`, `/cmnarcotics list`, `/cmelection status`,
  `/cmadmin performance` — PASS.
- Реальный клиент, внешний вид, звук и PvP — BLOCKED (не проверялись).
- Публичный Paper не переключался.

Подробности: `docs/fabric-26.4/`.