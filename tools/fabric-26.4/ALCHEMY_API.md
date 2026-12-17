# CopiMine Fabric 26.4 · рецепты алхимии

Редактор сайта обращается к серверной части сайта. Только серверная часть сайта имеет доступ к ключу и к игровому серверу. Проверьте сессию администратора, право редактирования и CSRF перед записью. Не отдавайте браузеру ключ или произвольный прокси.

## Подключение

Сервис слушает `127.0.0.1:25842` на машине Minecraft. Для сайта на другой машине используйте закрытый туннель с локальной привязкой. Ключ задаётся переменной окружения `COPIMINE_ALCHEMY_TOKEN`, порт задаётся через `COPIMINE_ALCHEMY_PORT`. Без отдельного ключа длиной от 32 символов API отключён. Ключ чтения публичной статистики для этого маршрута не используется.

- `GET /api/v1/admin/alchemy/recipes` возвращает объект с полями `revision` и `recipes`.
- `PUT /api/v1/admin/alchemy/recipes` принимает целый объект с исходной ревизией. Заголовки обоих запросов содержат `Authorization: Bearer <secret>`. При записи требуется `Content-Type: application/json`. Максимальный размер тела составляет 16 КиБ.

Фрагмент одной записи из `recipes` выглядит так

```json
{
  "chups": {
    "material": "sugar",
    "cost": 2,
    "shards": 1,
    "seconds": 60,
    "yieldLimit": 3,
    "nether": false,
    "enabled": true
  }
}
```

Сохраняйте все 12 идентификаторов. Для отключения рецепта задайте `enabled=false`. Разрешены только материалы `wheat`, `sugar`, `kelp`, `honeycomb`, `cactus`, `cocoa_beans`, `redstone`, `glowstone_dust`, `glow_berries`, `charcoal`, `blaze_powder`, `ender_pearl`. Количество материала задаёт `cost` (1–16), число осколков аметиста задаёт `shards` (1–8). Осколки должны быть в основной руке. На варку даётся 20–180 секунд. Качество ограничивает результат, верхний предел задаёт `yieldLimit` (1–3). Для `nether=true` требуется Незер и огонь душ над песком душ под котлом.

## Пример для серверной части сайта на Node.js

```js
const url = 'http://127.0.0.1:25842/api/v1/admin/alchemy/recipes'
const headers = {
  Authorization: 'Bearer ' + process.env.COPIMINE_ALCHEMY_TOKEN,
  'Content-Type': 'application/json'
}

export async function loadCatalog() {
  const r = await fetch(url, {headers, signal: AbortSignal.timeout(5000)})
  if (!r.ok) throw new Error('Alchemy GET ' + r.status)
  return r.json()
}

export async function saveCatalog(edited) {
  const r = await fetch(url, {
    method: 'PUT', headers, body: JSON.stringify(edited),
    signal: AbortSignal.timeout(5000)
  })
  if (r.status === 409) throw new Error('Обновите каталог и разрешите конфликт вручную')
  if (!r.ok) throw new Error('Alchemy PUT ' + r.status)
  return r.json()
}
```

Передайте в `saveCatalog` изменённую копию результата `loadCatalog`. Оставьте ревизию, при которой оператор начал редактирование. Сервис присваивает следующую ревизию сам. Повтор без изменений сохраняет номер. При тайм-ауте перечитайте каталог и проверьте, сохранилась ли запись.

| HTTP | Значение |
|---|---|
| 200 | Прочитан или сохранён каталог |
| 400 | Неверные поля, состав или диапазоны |
| 401 | Нет доступа |
| 409 | Версия уже изменилась |
| 413 / 415 | Превышен размер или неверный тип тела |
| 503 | Не удалось записать файл |

Сервер сохраняет изменения в `config/copimine/alchemy.json` атомарной заменой файла. Новые партии используют свежий каталог во всех мирах. На следующем тике обновляются открытые каталоги. Устаревший запрос на старт возвращает актуальные составы без списания. Уже оплаченная партия сохраняет срок и предел выхода. Во время перезапуска, выхода или истечения таймера незавершённая партия теряется.
