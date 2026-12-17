# Карта мира / BlueMap

Для Fabric 26.4 официальный аналог старого BlueMap-плагина — **BlueMap
5.31-fabric**. Он поддерживает Minecraft 26.4 и работает как обычный мод на
выделенном сервере; отдельный Bukkit-плагин не нужен.

## Закреплённый артефакт

| Поле | Значение |
|---|---|
| Проект | BlueMap |
| Версия | `5.31-fabric` |
| Файл | `bluemap-5.31-fabric.jar` |
| SHA-256 | `29a683439e01a01fe6eea0bbaec2caf3b84f006c673446ddd91f5edb25287a72` |
| Манифест | `tools/fabric-26.4/fabric-mods.json` |

JAR не вкладывается в CopiMine: BlueMap скачивает клиентские ресурсы Mojang
по своей лицензии и имеет собственный веб-сервер.

## Установка

1. Скачать закреплённый JAR из `fabric-mods.json` в `mods/` сервера.
2. Один раз запустить сервер: появятся `config/bluemap/core.conf` и
   `config/bluemap/webserver.conf`.
3. В `core.conf` установить `accept-download: true` только если владелец
   подтвердил принятие EULA Mojang.
4. В `webserver.conf` установить:
   ```yaml
   ip: "127.0.0.1"
   port: 8100
   ```
   Тогда карта не открывается наружу напрямую; её отдаёт loopback-прокси или
   SSH-туннель.
5. Перезапустить сервер или выполнить `/bluemap reload`.
6. Проверить `/cmmap status` и HTTP `http://127.0.0.1:8100/`.

## API и команды

- `/cmmap status` — доступность, bind и порт.
- `/cmmap reload` — перечитать настройки (только администратор).
- `GET /api/v1/map` — публичный снимок:
  ```json
  {"schema":1,"data":{"available":true,"backend":"bluemap",
    "interactive":true,"bind":"127.0.0.1","port":8100,
    "url":"http://127.0.0.1:8100/","configLoaded":true}}
  ```
- Без BlueMap `available=false`; API не притворяется, что карта работает.

## Ограничения

- Это не встроенная карта CopiMine. При отсутствии мода отдельного
  самописного рендера тайлов нет; API честно сообщает `available=false`.
- Порт 8100 должен оставаться loopback-only, если карта не должна быть
  публичной.
- Реальная отрисовка, FPS и внешний вид карты в браузере требуют отдельной
  проверки на стенде.