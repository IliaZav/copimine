# CopiMine R119 — поддержка 3 настоящих блоков в PacketEvents

База: точный R118 `721db4a3e8ea003192cf766b78769c2189a4af462441fb5a84e01cd7453ba505`.
Кандидат R119 `60f5c9cbe1fc61cb8e6d23cd25b8065126744c2905adc5421aa47d49cd14ccd2`, 79 105 073 байт.

## Что сделано

В R115 три модовых BlockItem пришлось ограничить из-за фактически неподдерживаемых registry state ID в штатном Grim/PacketEvents. Теперь bridge добавляет исключительно точные native IDs трёх существующих блоков версии 26.4:

| Блок | Block type | State ID |
|---|---:|---:|
| copimine:bank_terminal | 1314 | 37843 |
| copimine:election_tribune | 1315 | 37844 |
| copimine:artifact_shop_counter | 1316 | 37845 |

Нет подмены ванильными блоками, отключения checks, whitelist по имени, перехвата/игнорирования пакетов или изменения ограничений античита и санкций. Проверяются точный protocol version, single state, исходная полная коллизия, fluid/replace и движение материала, hardness 3.5, resistance 1200, исходный requiresCorrectTool=true. При ошибке регистрации возвращается точное исходное состояние таблиц; если rollback не доказан, запуск останавливается. Ни дроп, ни рецепты, ни экономика не менялись. Изменены только исходные классы bridge/registry и служебные метаданные JAR.

## Проверки

- Исходные Grim/PacketEvents: полная ванильная таблица 37840 состояний и 1686 Item mappings проверена до/после; 61 native item type, 122 реальных packet roundtrips, 0 неподдерживаемых, неизвестный ID отклоняется.
- Три настоящих `ClientboundBlockUpdatePacket`: Minecraft encode → PE decode → PE encode → Minecraft decode; полная Grim movement collision соответствует native full cube. Это не приближённая ванильная подстановка.
- Отдельное реальное TCP-подключение 26.4 обычного игрока, signed fixture attestation, AuthMe. Нативная `/give` выдаёт по 2 экземпляра, получены 3×2; настоящие use-item-on пакеты разместили три блока, оплачено 3 из инвентаря, реальные серверные full cube collision на трёх координатах. Реальные start/stop destroy + tick/rotation на нормальной скорости сломали все три; заменены на воздух, коллизии исчезли, исходный requiresCorrectTool/no-drop сохранён. Полное отдельное TCP reconnect после отключения: точный сохранённый инвентарь 3×1, AuthMe успешно. 2239 + 172 пакета, сервер exit0, no illegal flag or invalid packet. Не графический клиент.
- На том же SHA отдельный server-authoritative AC: 7/7 легитимных сценариев без watchlist/санкций, 12/12 синтетических нарушений — текущие санкции; 13 authenticated flagged subjects, prelogin rejection не записан на чужую личность. Bridge auth/detail/list/clear/replay PASS. Никаких реальных платных читов не использовано.

## Сборка

`build119.py <exact R118.jar> <out R119.jar>` использует прежний LAB Java 25 и точные оригинальные PE API/adventure-key SHA, проверяет список изменённых ZIP entries. Отдельный fixture `tests/run_native_block119.py`; `tests/run_blockprobe119.py` — точная R119 integrated проверка карты на изолированном LAB. Никаких секретов, private records, prod test accounts или игровых сценариев в production.
