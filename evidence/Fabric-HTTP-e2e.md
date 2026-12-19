# CopiMine Black: браузерные формы ↔ Fabric

**Единый сквозной прогон прошёл.** Точный игровой JAR: `54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309` (SHA-256). Новый сайт, Fabric 26.4 / Java 25 и одна изолированная локальная PostgreSQL 17.12. Ещё 10 отдельных регрессий банковского модуля прошли.

1. Один из двух тестовых игроков добыл и внёс четыре физических АР. «Шёлковое касание» работало без Shift, обычная кирка дала ванильный алмаз. В игре переведена одна АР второму игроку.
2. Оба вошли обычными HTML-формами с реальными тестовыми cookie, установили собственные тестовые банковские PIN и увидели в кабинетах **3/1 АР**. Без правильного Origin форма перевода отклонена.
3. Второй игрок отправил 1 АР первому через настоящую форму нового сайта и игровой API. Повтор не списал АР дважды. Балансы стали **4/0 АР**.
4. На странице товара форма отобразила цену 2 АР. Отправка устаревшей цены 1 вернула отказ, баланс остался 4. Правильная оплата и повтор дали **одну покупку, одно списание 2 АР и одно зачисление 2 АР казне**. Покупка появилась только в кабинете владельца.
5. Владелец забрал ровно один купленный предмет у физического прилавка. Повтор не выдал второй. Игровая запись сохранена; PostgreSQL подтвердил статус `DELIVERED`, единственное списание и единственный повторяемый перевод. Итог: **игроки 2/0, казна 2 АР**.

HTTP проверялся штатными маршрутами и браузерными HTML-формами через ASGI, а не через публичный HTTPS. Minecraft использовал встроенные тестовые подключения к реальному серверу, не ручной клиент. Привязки двух тестовых игроков и одна позиция каталога подготовлены в одноразовой базе; деньги, физические АР и покупки не подставлялись. Продакшен, реальные аккаунты, почта, реальные платежи и ПК пользователя не менялись.

```text
FULL_AR_ORDINARY_CONTROL_PASS vanillaLootDiamond=true physicalDrop=true
FULL_AR_MINING_PASS fourSilkDrops=true withoutShift=true cyanNoFoilLegacyAndNew=true
BLACK_SITE_HTTP_READ_PASS two_native_locally_seeded_verified_identities=true cookie_login=true pin_forms=true real_html_balance=3/1
BLACK_SITE_HTTP_TRANSFER_PASS legitimate_form=true game_rpc=true origin_denied=true replay_once=true balances=4/0
FULL_AR_NATIVE_PASS mined=4 silkWithoutShift=true vanillaControlPhysical=true inventoryPickups=4 physicalDeposits=4 nativeTransfer=1 protectedDelivery=true replaySafe=true ownerInventory=1
BLACK_SITE_HTTP_END_TO_END_PASS exact_Fabric=true genuine_login=true server_form=true price_guard=true site_debit_once=true treasury=2 private_delivery=true native_saved_receipt=true
```
