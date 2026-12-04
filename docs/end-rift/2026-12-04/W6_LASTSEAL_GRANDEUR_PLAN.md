# План доработки: Волна 6 и Фаза 6 (Последняя печать) — 2026-12-04

Основание: `D:\Downloads\CopiMine_End_Rift_Master_V7_2026-11-26.md` (§6, §9–§14),
арена `[2014,71,2014]..[2082,111,2082]`, пол боя ~72, круг раскрытия —
radius из approved-плана (30±). Владелец тестирует сам; нативная приёмка — не
наша категория (`NATIVE_BLOCKED` до его прогона).

## 1. Что УЖЕ реализовано (проверено чтением кода 2026-12-04)

### Волна 6 (§6.1–§6.7) — код полный
- Пробуждение в 3 бита с бюджетом ≤100 т (`RiftRamEncounter.tickAwakening`,
  логи `RIFT_RAM_AWAKENING beat=N`), boss bar скрыт на время пробуждения.
- 7 контактов / 7 бронепластин / 5 выпусков роя (`RiftRamPolicy.ARMOUR_PLATES`,
  `createArmor()` — 7 секций, checkpoint-восстановление без воскрешения скинутых).
- Движущиеся землетрясения 5–6 фронтов, перекрытие фронтов до 3 живых
  (`RamMovingEarthquakePolicy`, BEATS 5/6, warning 12t, front 36t, период 0.8 с).
- Стан 100 t + слепота 40 t на принятый рывок, промах не считается.
- Главная башня 17 блоков, 4 уровня, стадии 1/2/3 (`WaveSixTowerPolicy`),
  пушки 4 стороны, кузня, лучник с тройным выстрелом, небесный град (2 стадии
  заряда, 3 залпа, 18–30 стрел), разрывная стрела (AoE), `RIFT_RAM_AWAKENING`.
- Настоящие траншеи: реальный LAVA в маске, `HazardMutationJournal`-владение,
  восстановление по cell-журналу, мосты, `rescueRamFromForge()`.
- Заграждения яруса строительства: BUILDING→SOLID→SHATTER, cap 6, рывок в стену
  ломает её без потери щита.

### Фаза 6 / LAST_SEAL (§9.5 п.4, §12, §13) — код полный по каркасу
- HP защитника 200…1000 по ростеру (`TentacleGuardianPolicy.perGuardianHealth`),
  фиксируется на попытку, без вторичного масштабирования.
- Multipart-хитбоксы вдоль сэмплированной позы (`PermanentKaguneRig`, 6 секций,
  slime-носители с `GENERIC_SCALE`, позиционирование каждые 20 т).
- Красная вспышка на принятом ударе (bridge `tentacleHurtFlashAt` →
  `EndRiftTentacleRenderer` `OverlayTexture.pack` + tint `0xFFFF6868`).
- Зацикленный idle 7 с с фазовым сдвигом по seed (`EndRiftTentacleAnimator.
  poseAt`, cosine-сшивка, `loopDurationMillis=7000`), HOLD-клип зациклен.
- Захват: telegraph 24 t → success 16 t → HOLD 44 t (2.2 с) → THROW 14 t;
  освобождение при смерти/выходе/падении кокона; союзники не прерывают удержание.
- Бросок к внешнему краю арены: `launchTowardArenaEdge` + `safeTentacleThrowLaunch`
  (8 направлений × 3 высоты × 4 масштаба, проверка всего полёта `hasSafeFlight`),
  ровно один урон 10 HP, fall lease, без повторного захвата.
- Ровно 4 заклинания кокона: луч (400 t активных / 2400 t КД, `CocoonBeamPolicy`),
  извержение 5×5 (5 стволов, `LastSealConstructRuntime.ERUPTION_STEMS`),
  кольцо — 3 ряда × разрывы 2 блока, смена разрывов между рядами, подъём ~5 блоков
  (`KaguneRingGapPolicy`, `LastSealRingRuntime`), групповая атака — залп копий
  по нескольким игрокам (`lanceVolleyTargets`, до MAX_LANCE_LANES).
- Кольцо: батч одним ItemDisplay, 24–192 инстанса с подделением, волновая
  анимация стволов (`ringInstanceRise`, floor 0.70), серверный swept-контакт.
- Арена: раскрытие 12–16 с (`LastSealArenaReveal`), композиция 5–7 разломов /
  12–20 ветвей / 4–6 пластов / 20–35 обломков / 7 сегментов печати
  (`LastSealSceneCompositionPolicy`), звёздная глубина портала End на дне
  разломов как render-материал (§13.1, `RenderTypes.endPortal()`).
- Наземный финал: падение кокона, ×1.5 урон один раз, regen=0, повреждённые
  текстуры, прогрессивное разрушение milestone 20%/10%, эпичная смерть 14 с.
- Импакт: `playBossImpactPresentation` + `BossCameraShake*` (клиент) — есть на
  слэмах, chest strike, chest beam, repel-прелюдии кольца.

## 2. Доработки (конкретные пробелы, найденные сегодня)

### A. Фаза 6 — ИИ вместо «тупых таймеров» (главный пункт владельца)
Сейчас `tickLastSealMajorCast` (CopiMineEndEvent ~60635) выбирает касты кокона
по фиксированному расписанию `LastSealMajorCastSchedule` (due-времена 105/175/235,
КД 240/275/880, ring ≤2) и вызывает `castCurrentBossSpell(boss, КОНКРЕТНЫЙ_SPELL)`
напрямую, минуя `BossBrain`. Мозг (`BossBrain` → `BossIntentSelector` →
`BossTargetSelector` → `BossAbilitySelector`) уже умеет контекст (кучность,
изоляция цели, LOS, история), но в LAST_SEAL не участвует в выборе тяжёлого слота.

Сделать:
1. Новый `LastSealCastSelector` (domain, pure): на вход — снимок восприятия
   (`BossPerceptionSnapshot`), готовность кастов (КД/лимиты сохраняются как
   жёсткие ворота), состояние боя (держит ли щупальце игрока, активное кольцо,
   резервации). Выход — какой из 3 пуловых кастов попытаться (луч остаётся
   отдельным арбитром со своим КД 2400 t).
   - KAGUNE_ERUPTION (5×5): вес ↑ при кучной группе (2+ игрока в 7.5 блоках) —
     уже есть `geometryMatch`, перенести в выбор тяжёлого слота.
   - KAGUNE_STAB (залп копий): вес ↑ при разрозненной партии/изолированной цели.
   - RING: вес ↑ когда игроки держатся среднего радиуса (кольцо от центра до
     края их достаёт), лимит 2 за осаду сохраняется.
   - Анти-повтор: история принятых кастов (уже есть `bossBrain.recordAccepted`).
   - Запрет неизбежных комбинаций: не выбирать тяжёлый каст, пока щупальце
     держит игрока (`permanentGuardianCaptureActive`) — уже гейтится, сохранить.
2. `tickLastSealMajorCast`: вместо `cast -> castCurrentBossSpell(boss, spell)`
   передать предикат готовности в брейн-путь: собрать available из готовых
   кастов, вызвать `chooseCurrentBossDecision` (он уже строит snapshot и
   ранжирует), взять верхний валидный. `LastSealMajorCastSchedule` остаётся
   источником КД/лимитов (не «первый по due», а «все готовые → контекстный выбор»).
3. Тесты: `test_last_seal_cast_selector.py` (чистая политика: кучи→eruption,
   изоляция→stab, средний радиус→ring, анти-повтор, лимит ring=2, отказ при
   удержании игрока), плюс правка существующих контрактов расписания.

### B. Бросок «по дуге очень высоко к краю арены»
Сейчас `TentacleThrowPolicy`: HORIZONTAL_SPEED=2.0, VERTICAL_SPEED=0.72 —
низкая плоская дуга; `safeTentacleThrowLaunch` скорит только дальность
(`score = distance - |heading|*0.45`), высоты {launch.y, .54, .38} — выбор
систематически падает на самую плоскую.

Сделать:
1. Поднять авторский вертикальный профиль: VERTICAL_SPEED 0.72 → 2.54
   (apex ≈ 30 блоков — «монументальная дуга», приземление по-прежнему внутри
   арены и проверяется `hasSafeFlight`,
   drag 0.91/0.98 сохраняется). Горизонт 2.0 не трогать (дальность ~20 блоков
   до края — соответствует «далеко к внешнему краю»).
2. Скоринг в `safeTentacleThrowLaunch`: при равной безопасности предпочитать
   БОЛЬШУЮ высоту дуги — `score = distance + heightBonus - headingPenalty`,
   heightBonus = (высота_варианта / launch.y) * 1.5, при distance >= порога края.
3. Проверки не ослаблять: `hasSafeFlight`, единственный урон, fall lease,
   запрет броска в safe zone/защищённые клетки — без изменений.
4. Тесты: обновить `TentacleThrowPolicyTest`/пробники: apex нового профиля,
   «высокая дуга выбирается, когда безопасна», «плоская дуга — fallback при
   низком потолке» (heights-поиск уже содержит низкие варианты).

### C. Импакт от каждого действия
Проверить и добить презентацию на контактах, где её нет:
- попадание кольца (ряд задел игрока) — сейчас только `host.hit` + lift; добавить
  `playBossImpactPresentation(SLAM)` в точке контакта + короткий клиентский cue;
- попадание копия (STAB lane) и ствола извержения 5×5 — `renderBossContactImpact`
  с соответствующим Kind;
- бросок: удар при выпуске уже даёт урон — добавить визуальный «хлыст» кончика
  (переиспользовать filaments из construct presentation) в момент THROW_RELEASE.
Всё — через существующие `BossImpactGeometryPolicy.Kind` и `BossVisualCuePolicy`,
без новых систем.

### D. Волна 6 — доработок кода не требуется
§6.1–§6.7 закрыты (см. §1). Нативная приёмка (три бита пробуждения, кадры башни/
Тарана/траншей) — за владельцем; в ledger это остаётся NATIVE_BLOCKED до его
прогона.

### E. Что НЕ трогаем
- Waves 1–5, Personal Echo, лучник W6, HUNT/RAGE не возвращаем.
- §12.3: ровно 4 заклинания кокона — никаких пятых.
- §13.1: портал End — только render-материал на дне разломов (уже так).
- Числа-ориентиры (толщина кольца 1.3–1.8, интервалы 10–15 с) — рабочий баланс,
  не меняем без замеров.

## 3. Порядок и доказательства
1. A → B → C (сервер + при необходимости клиент), тесты контрактов на каждый пункт.
2. Локальный гейт `tests/RunEndRiftEventChecks.ps1` (GATE_EXIT=0), таргетные pytest.
3. Коммит/пуш, зелёный CI финального SHA (static ~32 мин, java-plugins ~24 мин).
4. Пересборка/репин jar только если менялся серверный код: штатный
   `build/tools/repin_end_event.py`, деплой `deploy_plugin_only.sh`, бэкап.
5. Нативные кадры/логи (биты AWAKENING, кольцо, бросок, луч) — владелец;
   в ledger помечаем его пункты NATIVE_BLOCKED/ожидает владельца.
6. Обновить `V7_TRACEABILITY_MATRIX.md` (V7-10/23/50) и ledger секцией
   Release 2026-12-04b.

## 4. Статус реализации (2026-12-04)

- **A (ИИ) — сделано.** `LastSealMajorCastSchedule.tryStart` получил rank-seam;
  `CopiMineEndEvent.rankLastSealCasts` прогоняет ГОТОВЫЕ касты через
  `chooseCurrentBossDecision`, принятые касты пишутся в `BossBrain`.
  Кучи → eruption (+5 geometry), изоляция → stab (+4), анти-повтор и лимит
  кольца сохранены; КД/лимиты остаются жёсткими воротами.
  Тесты: `LastSealMajorCastScheduleRankingTest`,
  `test_end_rift_last_seal_cadence.py::test_last_seal_casts_follow_the_brain_not_a_blind_timer`.
- **B (бросок) — сделано.** `VERTICAL_SPEED` 0.72 → 2.54 (apex ≈30 блоков,
  полёт ≈2.8 с), поиск дуги скорит высоту (`heightShare*5`) и дальность,
  плоско-низкие варианты остаются fallback; `hasSafeFlight` проверяет весь
  полёт (окно 80 тиков, иначе 30-блочная дуга отвергалась бы и молча падала
  на низкую). В момент выпуска добавлен видимый «хлыст»: вспышка
  `SWEEP_ATTACK`, шлейф `END_ROD`/`CRIT` по направлению броска и звук удара.
  Тесты: `TentacleThrowPolicyTest`, `test_tentacle_throw_keeps_the_high_arena_arc`.
- **C (импакт) — сделано.** Кольцевые ряды, копья и стволы 5×5 вызывают
  `renderBossContactImpact` перед уроном; удержание завершается по политике
  44 тика, а не по `48L`.
  Тесты: `test_kagune_contacts_show_a_visible_impact`,
  `test_permanent_hold_uses_the_policy_window`.
- **D (волна 6) — код уже полный**, изменения не требовались; нативные кадры
  остаются за владельцем (`NATIVE_BLOCKED`).
- **Проверки:** compile OK (Temurin 25.0.4.1), targeted pytest 170 passed,
  gate `GATE_EXIT=0` (154 passed, 2 skipped), `diff --check` чист.
- **Не трогали:** Waves 1–5, Personal Echo, HUNT/RAGE, пятую способность кокона,
  функциональный End-портал.

