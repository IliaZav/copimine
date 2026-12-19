# Нативные проверки 0.14.8

**Артефакт итоговой интеграции:** `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`.

На точном исходном 0.14.7:

```text
SERVICE_LAYOUT_BASELINE_RED lockedEndHomeUnavailable=true physicalStationsAbsent=true
SITE_SKIN_ROSTER_NATIVE_RED: cached skin never reaches a late ready client: delivered=0
```

На точном итоговом 0.14.8, с ограниченной локальной копией маршрута:

```text
COPIMINE_SERVICE_LAYOUT_REFUSED state=refused reason=non-air target, nothing replaced
COPIMINE_SERVICE_LAYOUT_READY id=fixture-service-row writes=0 approach=15 slots=3
COPIMINE_SERVICE_LAYOUT_INSTALLED id=fixture-service-row writes=3 approach=15 slots=3
SERVICE_LAYOUT_NATIVE_PASS mode=green clearRoute=24 nativePanels=3 noOperator=true breakDenied=true lockedEndFallback=true noTransactions=true
COPIMINE_SERVICE_LAYOUT_VERIFIED id=fixture-service-row writes=0 approach=15 slots=3
SITE_SKIN_ROSTER_NATIVE_PASS lateNegotiation=true readyReceipt=true textureOnce=true slimPreserved=true
```

Холодный старт (отдельный JVM, тот же изолированный мир):

```text
COPIMINE_SERVICE_LAYOUT_VERIFIED id=fixture-service-row writes=0 approach=15 slots=3
SERVICE_LAYOUT_NATIVE_PASS mode=reopen clearRoute=24 nativePanels=3 noOperator=true breakDenied=true lockedEndFallback=true noTransactions=true
SITE_SKIN_ROSTER_NATIVE_PASS lateNegotiation=true readyReceipt=true textureOnce=true slimPreserved=true
PICKUP_DB_RESULT PENDING DELIVERED ONE_CHECKOUT_DEBIT
PICKUP_RESTART_PASS restoredNativeItem=1 previousReceipt=true noDuplicate=true
```

Первый точный игровой тест с настоящим PostgreSQL, обычной добычей, физическими меню, покупкой через сервис сайта и контролируемым длинным тиком:

```text
PICKUP_BACKLOG_GREEN fullNoDebit=true queuedCancelled=true sameReceipt=true owner=1 other=0
```

Нативно отдельно проверены точные слои мира/данжа, выборов и алхимии. Не выдавать стенд, выборку ассетов и агрегированную готовность служб за визуальную приёмку реальным пользователем, бой с официальными наградами или проверку резкого аварийного выключения во время уже начатой записи.
