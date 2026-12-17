# Развёртывание Fabric-стенда

Стенд не является публичным сервером. Публичный Paper на 25565 не менялся.

## Проверенная команда

```bash
sudo bash tools/fabric-26.4/deploy-preview.sh OLD_SHA256 NEW_SHA256 /tmp/candidate.jar
```

Скрипт:

- требует `server-ip=127.0.0.1`, `server-port=25589`, `level-name=integration`,
  `online-mode=true`;
- проверяет старый и новый SHA-256;
- копирует старый JAR в `/var/backups/copimine-fabric-preview/OLD.jar`;
- атомарно заменяет `mods/CopiMine.jar`;
- перезапускает только `copimine-fabric-preview.service`;
- ждёт `COPIMINE_RIFT_READY 26.4` и слушающий порт 25589;
- откатывается на старый JAR при неудаче.

## Последний фактический деплой

- Время: 2026-12-16/17, ночная смена.
- До: `42d51d7e53c46d2b9bd476f7402f382d253a455f4dddc616620f9259fdff9bd1`.
- После: `5925daca9fa32f5d277e31b9055e22ea86157cc5bd7b9883dd37141090f4beec`.
- Итог: `COPIMINE_RIFT_READY 26.4 event-runtime-v3`, `Done`,
  `LISTEN 127.0.0.1:25589`, `deploy-preview.sh` exit 0.
- Резервная копия: `/var/backups/copimine-fabric-preview/7effef31...jar`.

Последняя сборка с авторскими мешами (`ed3d3470...`) и экранами WorldCore/Admin
проверена локально, но не выложена: SSH-порт 2222 хоста закрывался во время
передачи. Повторить `deploy-preview.sh` после восстановления SSH; текущий
стенд продолжает работать на `5925daca...`.

Более новые сборки после этого среза требуют повторного деплоя и записи хешей
в `CODEX_HANDOFF.md`.

## Ограничения

- Скрипт не переносит мир и не мигрирует PostgreSQL.
- Публичный порт 25565, systemd `copimine-game.service`, AuthMe, LuckPerms и
  рабочий мир не затрагивались.
- Для публичного переключения нужна отдельная проверенная резервная копия
  мира и БД и эквивалент авторизации.