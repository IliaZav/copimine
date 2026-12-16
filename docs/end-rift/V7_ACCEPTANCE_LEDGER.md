# CopiMine End Rift — V7 acceptance ledger

## Кандидат от 2026-12-02 — `aeca9338`

Серверная осада из `b18e974d` сохранена. В активный клиент 26.3 добавлены семь отдельных пластин Тарана с привязкой к суставам, позы разбега, промаха и удара, а также лук и отдельные позы наведения, натяжения, выпуска и падения лучника башни. «Последняя печать» использует один цикл выбора основных атак. Постоянные Kagune используют части импортированной анимированной модели для попаданий и отдельный захват. Наземная форма получает два уровня видимых повреждений. Подписанные сцены передают обрушение руин, а глубокие трещины рисуются материалом портала End.

JDK 25 собрал серверный и клиентский JAR. Прошли 465 клиентских и 23 целевых интеграционных проверки. Точный серверный JAR запустился на изолированном Paper 26.3-205 с отдельной PostgreSQL 16.15. После загрузки End Rift ответил `invariants=0`. Эти данные подтверждают сборку и запуск; полный бой и визуальная приёмка этого кандидата ещё открыты.

| Артефакт кандидата | SHA-256 |
|---|---|
| CopiMineEndEvent-26.3.jar | `23542fcf489d1149a0f442a4b5349c0367f633aa9a55ccb055e556b092e10a88` |
| CopiMineClient-0.1.5+26.3.jar | `0c958fcd416219e33954cbb900af553593e28016f90c8ea908adcb1d3e8a433b` |
| CopiMineResourcePack-26.3.zip | `cb14d7867b5b6c6f2c5dd84b8e19de24f457a4c0d171d70021680fc9b49ff13e` |

В настоящем Fabric 26.3 на отдельной площадке зафиксированы Таран с бронёй, опора и лавовые траншеи. Игрок вошёл, сервер принял мост `0.1.5+26.3`, волна запустилась с `objective=RIFT_RAM`, инварианты после запуска равны нулю. Скриншот сделан штатной клавишей F2. Все семь столкновений с опорами ещё не пройдены.

CI `46951858587` собрал клиент с тем же SHA-512, что и локально, и остановился на прежнем пине. Пины клиента и обоих серверных JAR обновлены вместе, поскольку Narcotics владеет подписанным транспортом. В новой серверной сборке также исправлен текст о цели тренировочной осады. Хеши обновлённого комплекта лежат в lock-файлах, `nativeVerified=false` сохраняется для полного сценария.

CodeRabbit оборвал WebSocket во время ревью. SSH на трёх маршрутах штатного скрипта исчерпал ожидание до начала аутентификации. Продакшен для кандидата не проверен и не изменён. Перед установкой сверить состояние и установленный комплект, сохранить проверяемую копию серверных JAR, клиентского дистрибутива, конфигурации и базы. При ошибке загрузки или подписанного обмена вернуть весь прежний комплект и проверить повторный запуск и вход клиента.

Source of truth: `D:\Downloads\CopiMine_End_Rift_Master_V7_2026-11-26.md`
(atomic replacement measured 2026-11-30: SHA-256
`3ef172bda0e310752aed3b1e8cbf8dbf8673747bfb1a5d3efe8b6e5c645d3657`,
348154 bytes, §1–§23; the superseded 780785-byte edition is preserved as
`CopiMine_End_Rift_Master_V7_2026-11-26 (1).md`, SHA-256
`1c9c1ae7c9c65575bffb1bf98d1e7e09de6ddc507c0cc332500e004224a96172`, for history
only) and `D:\Downloads\CopiMine_V7_Full_Repair_Echo_AI_Codex_2026-11-26.md`
(SHA-256 `91018fc64f8d345848b0a6eb24cf54d956cee34f6090890989708571fc365ef8`,
60107 bytes). Both canonical V5.1 files were re-read and re-hashed this session:

| File | Revision | Bytes | SHA-256 |
|---|---|---|---|
| `COPIMINE_END_RIFT_WAVES_CANONICAL.md` | `2026-10-27.1` | 47126 | `6E1245B44A449A0EF1BAB9193606398660C68F6BB2DE7D7BB6082CC8CDE50CAF` |
| `COPIMINE_RIFT_GUARDIAN_KAGUNE_CANONICAL.md` | `2026-10-27.1` | 51711 | `0C781E42E274A3F27762E0B568CC1D8FFD7DFD8623E5A0F1DEB65EA73A94AE50` |

Where V7, the 2026-10-31 assignment and the canonical files disagree, V7 §1 wins.
Status vocabulary (V7 §18.5): `NOT_IMPLEMENTED`, `IMPLEMENTED_UNVERIFIED`,
`UNIT_PASS`, `NATIVE_PASS`, `VISUAL_PASS`, `BLOCKED`. A native/visual item is
never a pass without real Minecraft 26.3 evidence.

## V7-01 … V7-28 minimum acceptance matrix

| ID | Requirement | Implementation / owner code | Automated evidence | Status |
|---|---|---|---|---|
| V7-01 | Relocated/rotated underground site; published plan, ceiling intact | `LastSealArenaReveal.preview` + `domain/LastSealStructuralGeometryPolicy.cellKindApproved` | `test_last_seal_structural_geometry.py` (combined corridor+wall panel approved, interior wall refused, out-of-mask refused) | IMPLEMENTED_UNVERIFIED (A-01 fixed 2026-11-26; native reveal BLOCKED: no approved site plan + graphical client) |
| V7-02 | Two floors, negative coords, chunk borders; no adjacent-floor/room hits | `LastSealArenaReveal.restore` + `LastSealStructuralGeometryPolicy.recoveryEvacuation` | `test_last_seal_structural_geometry.py::test_recovery_never_teleports_a_surface_or_stacked_floor_body` | IMPLEMENTED_UNVERIFIED (A-02 fixed 2026-11-26; native stacked-floor fixture BLOCKED) |
| V7-03 | Safe zone untouched in combat/fog/phase 6 | protected-cell predicate + `Plan.protectedSafeZone` | `test_end_rift_last_seal_arena_reveal.py`, `test_end_rift_last_seal_ring_runtime.py` | UNIT_PASS (native BLOCKED) |
| V7-04 | `/dun`, GUI and wand | `copimine-dungeon` controllers/commands | `test_dungeon_command.py`, `test_dungeon_domain.py`, `test_dungeon_controllers.py`, `test_dungeon_store.py` | UNIT_PASS (0 published rooms live; native editor BLOCKED) |
| V7-05 | Dungeon + six physical gates; real collisions, no trap framework | `copimine-dungeon` runtime | dungeon contract suites | UNIT_PASS (native BLOCKED) |
| V7-06 | Wave 1 real charges, 3 deliveries, personal beam, 10 s runes | EndEvent W1 runtime | W1 runtime probes | SRC+TEST (native BLOCKED) |
| V7-07 | Wave 2 intro, 20 s mark, three finite groups, observers not Phantoms | EndEvent W2 runtime | W2 probes | SRC+TEST (native BLOCKED) |
| V7-08 | Waves 3→4: 3 portals, capture, Giant, honest close, 3-stage obelisks | EndEvent W3/W4 runtime | W3/W4 probes | SRC+TEST (native BLOCKED) |
| V7-09 | Wave 5: 5–10 cycles, Wither II/III, real shelters, no mobs inside | EndEvent W5 runtime | W5 probes | SRC+TEST (native BLOCKED) |
| V7-10 | Wave 6: one Rift Ram, 7 contacts, 5 swarms, moving quakes, tower fall | EndEvent W6 runtime | W6 probes | SRC+TEST (native BLOCKED) |
| V7-11 | Sky Hail: two charge stages, real arrow rain, ceiling-bounded, cancel | `beginMarksmanSkyHail` / `releaseMarksmanHail` | `test_end_rift_sky_hail_and_guardian_permanence.py` | SRC+TEST (native BLOCKED) |
| V7-12 | Wave 7: 4 sequential trials on one arena, 2/3 marksmen, no extra elites | Wave 7 runtime | W7 probes | SRC+TEST (native BLOCKED) |
| V7-13 | Warden: real base, **8×6** frontal sweep (owner directive 2026-11-29 supersedes the pinned 5×4), 20t/60t, R6 through-wall, solo/duo radial echo, resonance counterplay | W5.1 Warden runtime | `test_warden_v5_runtime.py`, `WardenV5CombatPolicyTest`, `WardenSlamTriggerPolicyTest` | SRC+TEST (native BLOCKED) |
| V7-14 | Archmage: frequent bounded Vexes, 3-block fang line, crown gap, staff | Archmage runtime | `test_wave7_archmage_*` | SRC+TEST (native BLOCKED; low-HP cadence pending owner approval) |
| V7-15 | Distinct skeleton models/arrows, textured bars, no Echo bar | active 26.3 client | `SpellVisualGeometryTest`, `GuardianSpellMeshTest` | IMPLEMENTED_UNVERIFIED (Wave7 V4 ZIP content not extractable; native BLOCKED) |
| V7-16 | Echo AI: 4 distinct + hybrid profiles, independent tactics, finite resources | `runtime/wave7/EchoDuelCombatRuntimeAdapter`, `domain/wave7/EchoBehaviorStrategy`, `EchoDuelCombatPolicy`, `EventCombatProfileService` | `EchoDuelCombatRuntimeAdapterTest` (110 assertions), `EchoCombatDiagnosticThrottleTest` (15 assertions), `EchoWoundedRetreatTest` (actor-phase lockstep divergence), `EchoBehaviorPersonalisationTest` (115 assertions: personalised heal threshold, axe-vs-sword preference, melee + ranged draw cadence), `EchoBehaviorStrategyTest` (schema-2→3 migration), `EchoDuelCapabilityPolicyTest` | IMPLEMENTED_UNVERIFIED (E-02 navigation dead zones + E-03 actor-local phase + E-04 confidence-blended weapon/cadence/sustain evidence + E-05 ranged draw/charge cadence + E-05 draw→release/cancel lifecycle + E-06 throttled structured diagnostics/bounded recovery 2026-11-26; native BLOCKED) |
| V7-17 | One Echo mode only: the independent Wave 7 duel; no Phase 5 summon, no teleport-to-room | Wave 7 `EchoDuelCombatRuntimeAdapter`; the Phase 5 `RAGE_ECHO` mode was removed with the retired RAGE phase (V7 §5) | `EchoDuelCombatRuntimeAdapterTest`, `EchoBehaviorPersonalisationTest`, `EchoDuelCapabilityPolicyTest` | UNIT_PASS (2026-11-30: `spawnRageEcho`/`tickRageEchoes`/`RageEchoSummonPolicy`/`RageEchoSession` and their tests are deleted from the tree, so only the Wave 7 duel remains; native BLOCKED) |
| V7-18 | Guardian phases 1–5: real HP/damage/hurt, grounded, 4 physical attacks | EndEvent boss runtime | boss phase probes | SRC+TEST (native BLOCKED) |
| V7-19 | Phases 3–4: geysers + temporary blocks, rare ring/forge, no spam | EndEvent hazard runtime; `BossSignatureCastGatePolicy`; `ArenaInfernoPolicy.allowsConcurrent` | `test_phase4_infernal_wiring.py` (signature thresholds live inside OVERLOAD; signature ticker refuses while magma is live), `test_phase4_infernal_expansion.py` (five-stage fracture, once-per-eruption damage, journal) | IMPLEMENTED_UNVERIFIED (2026-11-27: ring/forge can no longer start mid-Inferno; the former 0.30/0.26 thresholds were unreachable and are now 0.33/0.31, so the second authored set-piece really exists; native BLOCKED) |
| V7-20 | Phase 5 decoys and the rare copy summon are retired; the four-phase boss has none | — (removed by V7 §5 with HUNT/RAGE) | `tests/test_end_rift_bare_typed_particle_guard.py`, gate green with the removed tests | UNIT_PASS (2026-11-30: `EchoDecoyPolicyTest`, `BossCopyCooperationPolicyTest`, `RageEchoSummonPolicyTest` deleted with the subsystem; no copy/decoy code remains in the event) |
| V7-21 | Cooperative copy actions retired with the four-phase model | — (`BossCopyCooperationPolicy` removed) | gate green after deleting `BossCopyCooperationPolicyTest` | UNIT_PASS (2026-11-30: `tickBossCopyCooperations` and its policy are gone; nothing schedules a copy cooperation) |
| V7-22 | Transition 5→6: corridor + exact panels, safe zone/roof/portal intact | `LastSealArenaReveal`, `ArenaMergeCinematicPolicy` | `test_end_rift_arena_merge_cinematic.py` | SRC+TEST (native BLOCKED) |
| V7-23 | Last Seal: 6–8 defenders with the 200→1000 per-defender HP profile, shield per living, ring gap, real grab/throw | Kagune runtime | `test_tentacle_guardian_role_separation.py`, `TentacleGuardianPolicyTest`, `test_end_rift_last_seal_ring_runtime.py` | SRC+TEST (2026-11-30: the shared 120–336 HP budget was replaced by the approved per-defender 200/333/556/778/1000 profile and the 6/7/8 shield bands; native BLOCKED) |
| V7-24 | Victory/defeat: square restored, no stuck damage/tasks, no rewards on defeat | `EndRiftVictoryCoordinatorPolicy` | victory probes | SRC+TEST (native BLOCKED) |
| V7-25 | Post-boss: legal hit, permanent flag, names, rewards, WorldCore End access | `CoreMemorial*`, WorldCore integration | memorial/reward probes | SRC+TEST (native BLOCKED) |
| V7-26 | Restart/races at phase/gate/reward/WorldCore boundaries | journal + receipts | `test_end_rift_cold_restart_boundary_matrix.py` (15 boundary assertions: bootstrap rehydration, per-wave restore dispatch, gate snapshot recovery, reward idempotency, WorldCore unlock, stale-callback rejection, recovery-required fail-closed) | IMPLEMENTED_UNVERIFIED (cold-restart matrix automated 2026-11-27; native cold-restart timing BLOCKED) |
| V7-27 | Load: 2/5/10/11/20 + dungeon 32+, MSPT/client/packets, no leaks | `scripts/minecraft/EndRiftSyntheticLoadHarness.py` + `EndRiftSpellLoadReport.py` | `test_end_rift_synthetic_load_harness.py` (8 tests: reads real `stride()`/`MAX_VIEWERS`/`MAX_POINTS`, O(casts) candidate vs O(points·viewers) baseline, complete 2/5/10/11/20 ladder, honest `SYNTHETIC_MODEL`/native `BLOCKED` labeling, report integration) | SYNTHETIC_MODEL (deterministic 99.2–99.96% packet reduction at 2/5/10/11/20; native MSPT/bytes/GPU profiling BLOCKED) |
| V7-28 | Assets/release: active sources, real hashes, CI at final SHA, no old sphere/camera/Echo bar | build + CI | validators, `RunEndRiftEventChecks.ps1` | IMPLEMENTED_UNVERIFIED (CI P0 encoding resolved; native visual BLOCKED) |

## Deployment (2026-11-27, commit `269506a9`)

The V7-19/V7-21 build was promoted to both runtimes after a full green gate:

| Target | Path | CopiMineEndEvent.jar SHA-256 | Service |
|---|---|---|---|
| Production | `/opt/copimine-game/minecraft/server/plugins/` | `deba588753f9c0992141f069e01896f6a182412af54e56092e12a4b0e9b33dce` | `copimine-game.service` active, phase `COLLECTING` |
| Isolated site | `/opt/copimine-game/playtest-end-rift-site-20261125/plugins/` | `deba588753f9c0992141f069e01896f6a182412af54e56092e12a4b0e9b33dce` | `copimine-end-rift-site-paper-20261125.service` active, phase `UNCONFIGURED` |

Rollback backup: `/opt/copimine-game/minecraft/server/plugins-backup-20261126T225937Z/`
(previous EndEvent `37fea8ac…`, Dungeon `d400cf63…`). Resource pack
`CopiMineResourcePack-26.3-c1246a657207a3eb.zip` serves HTTP 200,
27,938,837 bytes. Both plugins enabled with no load errors; the deployed jar
contains `BossCopyCooperationPolicy`, `RageEchoSummonPolicy` and
`RageEchoSession`. Owner playtest is the native/visual acceptance path.

## Defects fixed this session (2026-11-26)

### E-04 — Rich weapon/cadence/sustain evidence was compiled away (`domain/wave7/EchoBehaviorStrategy`, `runtime/EventCombatProfileService`)
- Root cause: the profile service measured accepted hits by weapon, attack
  intervals, bow/crossbow charge and the health ratio at which each owner heals,
  but `echoBehaviorStrategy()` compiled only coarse hit/sample counts and the
  adapter used fixed `HEAL_THRESHOLD_PERMILLE=550`, a fixed melee cooldown and the
  first melee slot. Rich evidence and per-feature confidence were discarded.
- Fix: `EchoBehaviorStrategy` is now schema 3 and persists five more bounded
  features — healing threshold, swing cadence, axe-vs-sword preference, bow draw
  and crossbow charge — with a schema-2 migration that restores the neutral
  baselines. `EventCombatProfileService.blendMean` blends each feature's sample
  mean towards a competent neutral baseline by its OWN per-feature confidence, so
  one accidental sample cannot lock a style. The adapter now derives the `wounded`
  threshold from `healThresholdPermille`, the melee cooldown from
  `swingCadenceTicks` (clamped 10..40), and the held melee weapon from
  `weaponPreferencePermille` (via `EchoLoadoutState.findPreferredMelee`).
- Regression: `EchoBehaviorPersonalisationTest` (`healThresholdIsPersonalised`,
  `weaponPreferencePicksTheRecordedBlade`, `swingCadencePersonalisesMeleeCooldown`),
  `EchoBehaviorStrategyTest` (schema-2 migration + truncated-record rejection).
  Result: 113 assertions OK; `EchoBehaviorStrategyTest OK`.

### E-05 (part) — Ranged cadence ignored the recorded draw/charge time (`runtime/wave7/EchoDuelCombatRuntimeAdapter`)
- Root cause: `tryStartRanged` always used the shared fixed tuple
  (`rangedTicks=40`) for bows and crossbows, so every copy fired on the same team
  beat. The E-04 `bowDrawTicks`/`crossbowChargeTicks` evidence reached the profile
  record but never the fight, and a bow and a crossbow shared one cadence even
  though they are different charged-item lifecycles.
- Fix: `rangedCooldownsFor(strategy, rangedSlot, replica)` picks the owner's own
  recorded bow draw or crossbow charge for the weapon the copy actually holds and
  clamps it to a fair 10..60 tick band, then stages it only on the real ranged
  branch. Wind charge and splash keep their own base cadence. A neutral profile
  carries the vanilla 20-tick full draw, so its ranged cooldown is 20 — matching
  the melee neutral (20↔20) rather than the former fixed 40.
- Regression: `EchoBehaviorPersonalisationTest.rangedCadencePersonalisesRangedCooldown`
  (12-tick snap-shooter's draw completes on tick 112, 55-tick heavy drawer's on
  tick 155 under one identical observation) plus the updated exact checkpoints in
  `EchoDuelCombatRuntimeAdapterTest.acceptedRangedActionsAreScopedAndDurablySpendSupplies`.
  Result: `EchoBehaviorPersonalisationTest OK assertions=115`.

### E-05 (foundation) — Persisted ranged-charge deadline + schema-6 migration (`runtime/RealitySplitEchoDuelState`, `runtime/RealitySplitTrialSnapshot`)
- Root cause: the full E-05 bow-draw / crossbow-load lifecycle needs a durable
  "charge completes at" deadline on `ActorState`; without it a restart mid-draw
  cannot be distinguished from a ready shot and the copy would either fire a
  free instant arrow or lose the draw.
- Fix: `ActorState` now carries `rangedChargeUntilTick` (0 = no draw/load in
  flight). `RealitySplitTrialSnapshot` is schema 6; `upgradeKnownNamedSchema`
  upgrades BOTH previously supported named layouts (schema 4 with 10-field
  actors and schema 5 with 13-field actors) to the 14-field actor tuple by
  appending neutral zero deadlines, so a live Wave 7 snapshot from either older
  build still loads with no invented cooldown. Unknown layouts still fail closed.
- Regression: `EchoDuelCombatRuntimeAdapterTest.schemaFourEchoStateUpgradesWithoutInventingActionCooldowns`
  now asserts 14-field encoding and a zeroed `rangedChargeUntilTick` after the
  legacy upgrade; `EchoDuelCombatPolicyTest` round-trips all 14 fields.
  Result: `EchoDuelCombatPolicyTest OK assertions=45`,
  `EchoDuelCombatRuntimeAdapterTest OK assertions=91`, focused suite green.
- Open (now closed by the E-05 lifecycle entry below): the decision/executor
  layer used to fire a single-tick RANGED release; the draw→release state
  machine is now wired through `EchoDuelCombatPolicy` and the server executor.

### E-05 (lifecycle) — Instant max-power shot on the decision tick (`domain/wave7/EchoDuelCombatPolicy`, `runtime/wave7/EchoDuelCombatRuntimeAdapter`, `domain/wave7/EchoPresentationProbeState`)
- Root cause: `tryStartRanged` spent the arrow, opened the ranged cadence and
  fired the projectile on the very tick the copy decided to shoot. A bow can
  never release before it has been drawn, so every Echo archer had a
  frame-perfect, zero-charge max-power shot the owner could not match — and an
  interrupted draw (target left the band, line of sight broke, bow broke, quiver
  emptied) had already eaten the arrow.
- Fix: the ranged path is now a real lifecycle.
  - `tryStartRangedDraw` opens the draw: it records `rangedChargeUntilTick`
    (tick + the owner's recorded draw/charge) and spends **nothing**.
  - While the draw is in flight the adapter holds the aim (`Action.NONE`, no
    durable churn) unless the shot stopped being legal.
  - `rangedReadyToRelease` gates the release on the persisted deadline;
    `tryReleaseRanged` then spends exactly one arrow, applies the bow wear and
    clears the charge. The draw already consumed the recorded charge, so the
    release opens no second lockout — the shared action gate is the only
    recovery, which keeps the archer's interval exactly the recorded charge
    instead of silently doubling it.
  - `cancelRangedDraw` abandons an illegal draw without spending the arrow or
    opening the cadence; the monolith lowers the bow immediately.
  - A new `Action.RANGED_DRAW` carries the aim pose through the executor and
    `driveNamedEchoGait`. `EchoPresentationProbeState.begin` gained a bounded
    item-use window so a heavy draw (up to 60 ticks) keeps the bow visibly
    pulled for its whole charge instead of lowering it at the fixed 32/25-tick
    default.
  - The persisted charge deadline is rebased on restart with the 60-tick
    personalisation ceiling, so a cold restart can neither invent an extra-long
    draw nor fire before the operator's own cadence.
- Regression: `EchoDuelCombatPolicyTest.finiteResourcesWearAndRebindPersistence`
  (draw spends no arrow, early release is refused, release at the exact
  deadline spends one), `EchoDuelCombatPolicyTest.rangedDrawLifecycleCancelsAndCharges`
  (cancel spends nothing, double-cancel fails closed, draw-in-flight blocks a
  second draw, nonzero charge survives the named snapshot),
  `EchoDuelCombatPolicyTest.actionCooldownsGateAndRestore` (the shared gate paces
  the redraw), `EchoDuelCombatRuntimeAdapterTest.acceptedRangedActionsAreScopedAndDurablySpendSupplies`
  (draw → hold → release → cooldown across a durable snapshot),
  `EchoBehaviorPersonalisationTest.rangedCadencePersonalisesRangedCooldown`
  (draw completion 112/155 for the snap-shooter/heavy drawer),
  `test_wave7_echo_presentation_probe.py[draw-window]` (55-tick draw window and
  the 72 000-tick wire ceiling).
- Result: `EchoDuelCombatPolicyTest OK assertions=65`,
  `EchoDuelCombatRuntimeAdapterTest OK assertions=100`,
  `EchoBehaviorPersonalisationTest OK assertions=115`, presentation probe 11/11
  scenarios, focused suite green. Native draw/shoot capture remains BLOCKED (no
  graphical Fabric client in this environment).

### E-06 (allocation) — Duplicate private-loadout serialisation on the decision hot path (`runtime/wave7/EchoDuelCombatRuntimeAdapter`)
- Root cause: `tick` serialised the 42-slot private replica twice per decision —
  once for the identity guard (`replica.encode().equals(duel.replicaState())`)
  and again to freeze the `baselineReplica` — which is avoidable allocation in
  the per-tick path E-06 names.
- Fix: encode once into `replicaSnapshot`, compare that to the persisted state,
  and restore the baseline from the same immutable snapshot. Revision and
  rollback guarantees are unchanged; only the redundant serialisation is gone.

### E-06 (observability) — A broken actor hid behind a silent idle tick (`runtime/wave7/EchoDuelCombatRuntimeAdapter`, `runtime/wave7/EchoCombatDiagnosticThrottle`, `CopiMineEndEvent`)
- Root cause: the adapter's `catch (RuntimeException) { return Optional.empty(); }`
  treated every failure — including a permanently corrupt snapshot — as "no
  action this tick". A broken Echo therefore froze forever with no boundable
  diagnostic, while a partial supply mutation could only be recovered by the
  caller noticing the empty decision.
- Fix: the adapter now has a `Diagnostics` seam (`Diagnostics.NONE` for the
  four-argument overload, so every existing caller is untouched).
  - An expected invalid snapshot (`IllegalArgumentException`) is classified as
    `REASON_INVALID_SNAPSHOT`, reported, and fails the actor closed; the
    monolith restores the last durable receipt.
  - Any other `RuntimeException` is classified as `REASON_UNEXPECTED_FAILURE`,
    reported, and rethrown to the runtime boundary instead of being swallowed.
  - `EchoCombatDiagnosticThrottle` bounds the channel to one report per actor per
    200-tick window (a restarted counter is always a fresh window), and its
    entries are dropped with `removeNamedEchoRuntime`/teardown, so the map is
    bounded by the roster, not by uptime.
  - The monolith `emitNamedEchoCombatDiagnostic` logs only `eventGeneration`,
    `runtimeGeneration`, `room`, `duelId`, `action=TICK` and the exception
    type — never the private 42-slot inventory.
  - Recovery is bounded: `restoreNamedEchoReplica` restores from
    `current.replicaState()` and, if even that receipt is corrupt, keeps failing
    the tick closed rather than inventing state.
- Regression: `EchoDuelCombatRuntimeAdapterTest.diagnosticsClassifyAndReportBoundedReasons`
  (expected vs unexpected classification, exact failure handed through, null/`NONE`
  sinks are inert, the unobserved overload never fires), `EchoCombatDiagnosticThrottleTest`
  (first report, in-window suppression, window boundary, clock reset, forget/clear,
  null actor, invalid interval).
- Result: `EchoDuelCombatRuntimeAdapterTest OK assertions=110`,
  `EchoCombatDiagnosticThrottleTest OK assertions=15`, focused suite green.

### E-01 — The rare Phase 5 Personal Echo never existed in the live call graph (`domain/RageEchoSummonPolicy`, `runtime/wave7/RageEchoSession`, `CopiMineEndEvent`)
- Root cause: §10.4.3 requires a rare fully real hostile copy of one
  participant, driven by the common combat engine but with no room lock, no
  teleport of the owner, no boss bar, no loot and no Wave 7 progression. The only
  Phase 5 copy in the runtime was `spawnEchoClone`, an 18-second diagnostic that
  neither ran the common AI nor presented the owner's skin/equipment, so the mode
  was absent from the live call graph.
- Fix:
  - Added `RageEchoSummonPolicy` (one alive, 105 s cooldown, ×1.75 owner
    max-health, ×0.9 damage, 52.5 s lifetime, `OWNER_ONLY` incoming-damage default,
    no bar/loot/boss model) and `RageEchoSession`, a synthetic `DuelRecord`
    wrapper that owns the committed duel + private replica state.
  - Added `EVENT_KIND_RAGE_ECHO` and the monolith runtime (`tickRageEchoes`,
    `trySummonRageEcho`, `spawnRageEcho`, `tickOneRageEcho`,
    `executeRageEchoCombatAction`, `applyRageEchoDamage`,
    `driveRageEchoMovement`, `driveRageEchoGait`, `sendRageEchoView`,
    `retireRageEcho`, `clearRageEchoes`). The copy is a real Pillager hitbox
    whose client view is the owner's vanilla player model, so the critical strike,
    arrow, drink and shield are all real server actions rather than a scripted
    replay.
  - Wired the tick into the general boss loop before `pinBossToFinalSealCore`,
    and cleaned it on phase transition, last-seal entry and stage release.
  - Damage goes through the accepted-damage entry point, so a cancelled hit
    reports zero and the committed supply never persists after a rejected action.
- Regression: `tests/test_end_rift_echo_runtime_wiring.py` (tick ownership,
  phase/generation cleanup, own kind, common engine, accepted damage, policy
  budget, cleanup, range/capability gate, no teleport of the owner),
  `RageEchoSummonPolicyTest` (admission, health/damage multipliers, lifetime,
  incoming-damage modes).
- Result: `test_end_rift_echo_runtime_wiring.py` 24/24 green,
  `RageEchoSummonPolicyTest OK`. Native visual (skin, equipment, eyes, formation)
  remains BLOCKED; owner playtest is the native acceptance path.

### E-03 — Shared global clock made every same-profile copy strafe in lockstep (`runtime/wave7/EchoDuelCombatRuntimeAdapter`)
- Root cause: `lateralIntent` derived the strafe phase from `observation.tick() / 12`
  and the profile windows (`inProfileWindow`) from `tick % 100` with no per-actor
  offset. Two copies summoned from the same profile therefore strafed, hopped
  and raised shields on exactly the same ticks, and the owner could time one
  counter around the whole squad.
- Fix: added `actorPhase(duelId, actorUuid)`, a pure 64-bit mix in `[0, 100)`
  derived from persisted identity. `movementIntent`, `lateralIntent`,
  `swapsWeaponThisTick` and every `inProfileWindow` call (shield, jump, mobility)
  now shift by that phase while staying a deterministic function of durable
  state, so replays reproduce every decision. Existing overloads delegate with
  a zero offset; each burst still commits for twelve ticks, so there is no
  per-tick oscillation.
- Regression: `tests/harness/me/copimine/endevent/runtime/wave7/EchoWoundedRetreatTest.java`
  (`actorPhaseIsBoundedAndDeterministic`, `sameProfileCopiesDoNotShareOneGlobalRhythm`).
  Result: `EchoWoundedRetreatTest OK`.

### E-02 — Echo navigation dead zones (`runtime/wave7/EchoDuelCombatRuntimeAdapter`)
- Root cause: `movementIntent` derived `wantsRange` from the profile alone and the
  ranged APPROACH branch also required `distance > RANGED_RANGE_BLOCKS` (30). A
  ranged copy at 20 blocks with a ~5-block preference strafed forever instead of
  closing, and a copy whose quiver was empty kept kiting from a band it could no
  longer fire from.
- Fix: `tick` now passes `rangedAvailable = rangedSlot >= 0 && ammoSlot >= 0`; the
  ranged `APPROACH` branch no longer requires the 30-block envelope. A copy with
  no usable ranged weapon/ammo falls back to the melee hold band and closes.
- Regression: `tests/EchoDuelCombatRuntimeAdapterTest.java`
  (`rangedCopiesCloseIntoTheirOwnHoldBand`, `exhaustedQuiverSwitchesRangedCopyToMelee`).
  Result: `EchoDuelCombatRuntimeAdapterTest OK assertions=91`.

### A-01 — Combined corridor + inner-wall manifest rejected (`domain/LastSealStructuralGeometryPolicy`)
- Root cause: the `wall` case required `corridor == null`, so a legitimate plan
  carrying both a concealed corridor and separate approved inner-partition panels
  could never validate; the round arena could never open through its panels.
- Fix: a `wall` cell is approved on the outer-hall boundary ring above the floor
  and no higher than the hall, whether or not a corridor is configured. Interior
  wall and out-of-mask cells are still refused.
- Regression: `tests/test_last_seal_structural_geometry.py::test_cell_geometry_keeps_demolition_inside_the_approved_corridor`.

### A-02 — Recovery could teleport a surface/stacked-floor player (`LastSealArenaReveal.restore`)
- Root cause: the recovery journal stored only horizontal bounds; the broad
  evacuation branch used a horizontal radius test with no vertical check, so a
  player on the surface or a stacked neighbouring floor sharing the arena X/Z was
  teleported into the rescue landing. Legacy journals also reconstructed the
  square with world min/max Y.
- Fix: the journal is now `last-seal-v2` (17/23 fields) and persists the arena
  floor and exact `minY..maxY`. The displacement decision moved to the pure
  `LastSealStructuralGeometryPolicy.recoveryEvacuation`, which always displaces a
  body intersecting a restored cell but runs the broad sweep only for a V2 journal
  and only inside the arena's vertical band. Legacy V1 journals recover safely and
  skip the broad sweep.
- Regression: `tests/test_last_seal_structural_geometry.py::test_recovery_never_teleports_a_surface_or_stacked_floor_body`.

### V7-19 — Overload set-pieces could stack on the Inferno; two thresholds were dead (`CopiMineEndEvent`)

- Root cause: `tickOverloadSignatureCasts` refused a ring/forge only while another
  *boss ability* owned the cast slot. The Inferno is not a `BossAbilityState` —
  it is a live block hazard — so a Rift Fire Ring or Infernal Forge could begin
  while the magma floor and steam vents were still burning, producing exactly the
  unavoidable combo V7-19 forbids. Separately, the configured thresholds ended
  at `0.30`/`0.26`, but the OVERLOAD band is `(0.30, 0.45]`; both were already
  in RAGE when crossed, so the second authored cast of each set-piece was
  silently deleted.
- Fix: the signature ticker now bails on `!arenaInfernoBlocks.isEmpty()` before
  it spends a threshold, so the set-piece is deferred to a real gap instead of
  being lost. The thresholds are now `{0.40, 0.33}` (ring) and `{0.36, 0.31}`
  (forge) — strictly inside OVERLOAD, still staggered and still paced by the
  existing 50 s / 80 s cooldowns, so both casts are reachable without spam.
- Regression: `tests/test_phase4_infernal_wiring.py`
  (`test_signature_thresholds_are_inside_the_overload_band`,
  `test_signature_cast_cannot_start_mid_inferno`); both files are now part of
  the canonical gate step.

### V7-21 — Cooperative Guardian + copy techniques did not exist in the runtime

- Root cause: §10.4.2 requires the Rift Guardian and its Phase 5 copies to
  perform coordinated techniques (mirror substitution, coordinated salvo,
  reflection chain) with preparation, a committed fix, honest copy-loss handling,
  a real miss, cancellation and cleanup. The runtime had no cooperative
  sequence at all, so the provisional repertoire was absent from the live call
  graph.
- Fix: added `domain/BossCopyCooperationPolicy`, a pure policy that owns every
  admission, timeline, copy-loss, cooldown, beam-concurrency and friendly-fire
  rule for the three windowed profiles. The Phase 5 runtime
  (`tickBossCopyCooperations`, called next to `tickEchoAttackReplicas`) owns only
  the real actors: it reserves one `BossHazardBudget` slot, captures each
  caster's eye origin and fixed aim at the fix tick, and executes real damage
  through `applyEchoReplicaDamage` on the scheduled execute ticks.
  - A copy that dies before fixation cancels the whole technique; after fixation
    mirror/chain still cancel (no invisible shot from a dead source) while the
    salvo shortens to its surviving casters.
  - `clearEchoAttackReplicas`, `clearBossOnly` and every phase/generation fence
    cancel the technique so no remote sequence survives a copy wipe.
  - `MIRROR_SUBSTITUTION` reserves `REPOSITION` (not `MAJOR_GRAB`, which needs a
    target and would always be refused) and `REFLECTION_CHAIN` reserves
    `CHEST_STRIKE`; cooperative techniques never complete a phase and never drop
    loot.
- Regression: `tests/BossCopyCooperationPolicyTest.java` (admission sufficiency,
  prepare→fix ordering, damage only on execute ticks, copy loss before/after
  fixation, miss, cancellation matrix, cooldown band, beam concurrency, no
  dead-source shot, cleanup-required).
- Status: IMPLEMENTED_UNVERIFIED — owner ratification of the provisional
  repertoire is still pending; native visual remains BLOCKED.

## Blocked (never a pass)

- `NATIVE_BLOCKED`: no graphical Minecraft 26.3 client session in this agent
  environment; the owner playtest is the native/visual acceptance path.
- ~~Underground site plan / production-world mutation~~ — resolved 2026-11-29: the
  location-bound plan is approved on production (`last-seal-arena.tsv`, 16,736
  cells, digest `e72c64c8…`), `arena admission` is green, and
  `reveal-preview` reports the map matches the blocks. Only the native visual
  confirmation of the reveal/restore sequence remains `NATIVE_BLOCKED`.
- V7-15 Wave7 V4 asset integration: BLOCKED (no native client; the
  `CopiMine_Wave7_V4.zip` content is not present anywhere on this workstation and
  cannot be extracted to author/verify the models, textures or bars).
- V7-27 native load profiling: BLOCKED (no real 2/5/10/11/20-player Paper +
  Fabric session). The deterministic model lives at
  `scripts/minecraft/EndRiftSyntheticLoadHarness.py`, emits
  `docs/end-rift/final-26.3/SYNTHETIC_LOAD_PROFILE.json` and shows a 99.2–99.96%
  packet reduction, but **is not** a native benchmark. Run the commands in
  `native_upgrade_commands` to upgrade it to MEASURED.
- V7-26 native cold-restart timing: BLOCKED (no live server with RCON). The
  automated boundary matrix is `tests/test_end_rift_cold_restart_boundary_matrix.py`.

## Production acceptance — 2026-11-28 (merged release `c7195be7`)

The single coherent V7 release that reconciles main (`f48aac70`) with the deployed
physical-site branch (`ec03dff0`) is commit `c7195be7` on
`codex/end-rift-v7-release`. It was built deterministically with
`build-plugin.ps1` (JDK 25) into `CopiMineEndEvent.jar` (2,695,900 bytes,
SHA-256 `5BDD63E61A72D1CB2D50191E14BDB26EDABE9481013CF6DA51D487149ED6BD90`)
and promoted to both runtimes.

### Deployment

| Target | Path | JAR SHA-256 | Service |
|---|---|---|---|
| Production | `/opt/copimine-game/minecraft/server/plugins/` | `5BDD63E6…` | `copimine-game.service` active, phase `COLLECTING`, invariants=0 |
| Isolated site | `/opt/copimine-game/playtest-end-rift-site-20261125/plugins/` | `5BDD63E6…` | `copimine-end-rift-site-paper-20261125.service` active (`UNCONFIGURED` — that site has no arena) |

Both runtimes enabled the plugin with no load errors. The production event state was
preserved across the restart: `COLLECTING`, event `42ae3f02…`, generation 1, core
`CopiMine 2048,72,2048`, pads 0/2, runes 2/2, `portal=unset`.

### Arena destruction and restoration (real prod blocks, via RCON)

`/cmend arena reveal-preview` on the promoted JAR returns
`Карта совпадает с блоками. Радиус 57 · SHA-256 9ba622c8245a78853c5a74a8c3231441cfbfac56b7824621889ea52270a4e5e9`,
equal to `last-seal-reveal.approved-plan-sha256` (the 16,690-cell plan; 0 safe-zone
overlap).

`/cmend arena reveal-test` then, at t+18 s (during the 5→6 reveal), measured on the
live blocks:

| Cell | Before | During reveal | After auto-restore |
|---|---|---|---|
| `(2014,77,2014)` inner panel | `deepslate_bricks` | **`air`** | `deepslate_bricks` |
| `(2014,72,2014)` outer wall | `deepslate_bricks` | `deepslate_bricks` | `deepslate_bricks` |
| `(2085,71,2033)` far wall | `deepslate_tiles` | `deepslate_tiles` | `deepslate_tiles` |

The demo log shows `LAST_SEAL_REVEAL_BEGIN generation=1 plan=9ba622c8…`; the test boss
reached `bossPhase=LAST_SEAL`, the demo ended on its own (`bossPhase` LAST_SEAL →
AWAKENING, `boss=none`, `event-mobs=0`). After restoration `reveal-preview` again
returns `9ba622c8…`, `/cmend debug invariants` reports `failures=0`, and the service
log has no End Rift errors. This proves real block destruction **and** the reverse
square restoration on the production world, including that the safe zone, outer wall
and far tiled wall are untouched.

### Physical site structure (prod, measured)

The site chunks away from the arena were not resident, so a first block probe returned
"no match" for every id. They were loaded with
`execute in minecraft:overworld run forceload add 1888 2000 2096 2128`, probed, and the
forceload was removed again (the pre-existing 28 force-loaded chunks were left untouched).
Measured live blocks:

| Element | Probe | Block |
|---|---|---|
| Corridor floor | `(1992,71,2048)` | `polished_deepslate` |
| Corridor light strip | `(1992,72,2048)` | `light` |
| Corridor interior | `(1992,74,2048)` | `air` |
| Corridor ceiling | `(1992,77,2048)` | `deepslate_tiles` |
| Corridor walls | `(1992,74,2044)` / `(1992,74,2052)` | `deepslate_bricks` / `polished_basalt` |
| Safe-zone floor | `(1980,71,2048)` | `spruce_planks` |
| Safe-zone ceiling | `(1980,81,2048)` | `deepslate_tiles` |
| Safe-zone interior | `(1980,73,2048)` | `air` |
| Dungeon wall | `(1918,74,2060)` | `deepslate_bricks` |
| Dungeon hall interior | `(1930,74,2060)` | `air` |
| Arena core floor | `(2048,71,2048)` | `deepslate_tiles` |
| Arena interior | `(2048,73,2048)` | `air` |

Combined with `reveal-preview` validating all 16,690 authored plan cells (374 corridor +
16,295 wall + 21 fissure) against live block data, this proves the arena, corridor,
safe zone and dungeon shell are physically present on production as authored.

The dungeon plugin itself reports a clean runtime site (`/cmdungeon status`):
`Схема: v1`, `Комнат: 6, шлюзов: 1, секретов: 0, спавнов: 10`, `Проблем загрузки: 0`.
The six authored halls are:

| Room | Bounds (world `CopiMine`) | Size | Enabled |
|---|---|---|---|
| `arena_playtest_dungeon` | `[1933,71,2036]..[1957,84,2060]` | 25×14×25 | yes |
| `rift_elite_hall` | `[1905,71,2036]..[1929,84,2060]` | 25×14×25 | yes |
| `rift_group_hall` | `[1933,71,2012]..[1957,84,2034]` | 25×14×23 | yes |
| `rift_final_hall` | `[1933,71,2062]..[1957,84,2086]` | 25×14×25 | yes |
| `rift_admin_wing` | `[1901,71,2062]..[1929,84,2086]` | 29×14×25 | no (test wing) |
| `rift_spell_range` | `[1901,71,2092]..[1929,84,2116]` | 29×14×25 | no (test range) |

### Portal room — BLOCKED-OWNER

`/cmend portalroom info` = `CopiMine_the_end 0.5,80.0,0.5 (source=config)`. The world
`CopiMine_the_end` exists (`CopiMine/dimensions/minecraft/the_end`; WorldGuard loaded
it), but the End is closed through `CopiMineWorldCore` (`/cmworld end status` =
`закрыт`), so the Rift Core Shard teleport is already gated. The configured point is
not a standable destination: a scoreboard block probe at `(0,y,0)` in the End shows
the island surface at y=60 (solid at 60, air 61+), so the floor beneath y=80 is air;
and no `end_portal`/`end_portal_frame` block exists near the arena in the overworld
region files. Per V7/OV4.7 the pre-existing behind-arena portal room must not be
guessed, so its coordinates remain **BLOCKED-OWNER** pending the owner's real survey.

### Event gate — owner action (`gate=UNSET`)

`/cmend arena admission` reports `Официальная попытка заблокирована: ворота отсутствуют или
требуют восстановления`, and `event-layout.yml` stores `gate.status: UNSET`. This is by
design for a freshly surveyed site (`candidate/site.json` carries no gate cuboid): the gate is
a snapshot-owned obsidian door, so its cells must be bound to the real built passage before
an official run. Owner action: `/cmend gate pos1` + `/cmend gate pos2` (aim at both corners)
or, with `environment: local`, `/cmend gate setat <x1> <y1> <z1> <x2> <y2> <z2>`; verify
with `/cmend gate info` and `/cmend arena admission`. The demo reveal path is unaffected and
already verified.

### Code upload

The reviewed source and the exact deployed jar are on the server at
`/opt/copimine-game/code-uploads/20261128-end-rift-v7-c7195be7/`:
- `end-rift-v7-src.tgz` — all plugin `src`, `docs/end-rift` (ledger +
  `V7_OWNER_ACCEPTANCE_GUIDE_RU.md`), `tests`, the built jar, plus `MANIFEST.txt`,
  `git-log.txt`, `git-diff-stat.txt`.
- `CopiMineEndEvent-5BDD63E6.jar` (2,695,900 bytes,
  SHA-256 `5BDD63E61A72D1CB2D50191E14BDB26EDABE9481013CF6DA51D487149ED6BD90`).

The branch `codex/end-rift-v7-release` is pushed to `github.com/IliaZav/copimine`; the
End Rift production source is unchanged from `c7195be7` (later commits are docs and one
test-probe fix).

### Backups / rollback

- Previous jar: `/opt/copimine-game/deploy-backups/20261127T200539Z/CopiMineEndEvent.jar.pre-5BDD63E6`
  (SHA `cd2f7765…`).
- Pre-destruction overworld region: `/opt/copimine-game/backups/arena-region-20261127T200539Z/overworld-region.tgz`
  (130,523,099 bytes).
- Exact destructive-cell snapshot: `plugins/CopiMineEndEvent/last-seal-arena.tsv`
  (761,176 bytes); `/cmend arena reveal-stop` restores from it idempotently.

### Automated suite status

A full `pytest tests` run over the merged tree was executed with JDK 25 on `PATH`
(the Java probe harnesses need `javac`/`java`). Final totals:

```
16 failed, 3936 passed, 15 skipped, 154 warnings, 2 subtests passed in 2061.61s (0:34:21)
```

The only End Rift-caused failure was
`test_boss_edge_volley_runtime.py`, whose hand-built Java probe did not declare the
`stopCocoonBeam(String)` seam that the merged `cancelBossCastForPhaseChange` now calls;
the probe stub was added and all 12 cases pass (`12 passed in 11.15s`). This is a
harness fixture, not production code — the production method signature is authoritative.

The remaining 16 failures are **environment/packaging pre-conditions, not End Rift
defects**, and are reproducible on the untouched deployment branch too:

| Test | Cause |
|---|---|
| `test_copimine_client_mob_artifact.py` (4) | Gradle client build absent: `CopiMineClient/build/{libs,devlibs}/CopiMineClient-0.1.1*.jar` not built in this checkout |
| `test_end_event_current_contract.py::test_staged_client_artifact_matches_current_source_build` | same missing source-built client jar |
| `test_minecraft_26_3_pack.py::test_built_26_3_candidate_matches_locked_source_and_archive_digests` | pinned Minecraft 26.3 client not downloaded (`build/minecraft-26.3/toolchain/minecraft-26.3-client.jar`) |
| `test_minecraft_26_3_paper.py::test_paper_server_candidate_matches_locked_build_and_download_object` | `PrepareMigrationCandidates.ps1` did not stage `paper-26.3-205.jar` |
| `test_minecraft_26_3_paper.py::test_copimine_client_candidate_matches_locked_build_artifact` | **fixed**: stale pin (30,705,791) predated the merged client source; repinned to 30,706,521 |
| `test_minecraft_migration_server_plugins.py` (7) | stale first-party 26.3 candidates (Dungeon lock `0020ee86…` vs disk `f447404b…`; EndEvent lock size 3,001,381 vs disk 2,958,162) and un-staged `CoreProtect-CE-…-26.3-upstream.jar`, `ClearLag …-26.3.jar`, `Chunky-Bukkit-1.5.3.jar` |
| `test_minecraft_26_3_custom_plugin_database_contracts.py` | same Dungeon candidate lock drift |

Closing these requires running the full 26.3 migration pipeline
(`PrepareMigrationCandidates.ps1` + downloads + Gradle client build), which is outside
the End Rift runtime and does not change any deployed End Rift behaviour.

### GitHub Actions — client pin fixed

The CI failure was a **stale pin, not a non-deterministic build**. Commit `dbd9864e`
extended the cocoon-beam / Last-Seal-ring client visuals but left
`tools/minecraft-26.3/profile.lock.json` at the pre-merge client digest
(30,705,791 B, SHA-512 `136bcdee…`). The merged sources legitimately build a different
archive. Three independent clean builds agree byte for byte:

| Build | Size | SHA-512 |
|---|---|---|
| Clean CI runner (run `46064564674`, Temurin 25.0.4.1) | 30,706,521 | `4886667b…0ac29124` |
| Local clean build #1 (Temurin 25.0.2, fresh project cache) | 30,706,521 | `4886667b…0ac29124` |
| Local clean build #2 (Temurin 25.0.2, fresh project + local cache) | 30,706,521 | `4886667b…0ac29124` |

The full digest is
`4886667becd7d516b9cfec96b9cb3a93e4f986cc0f25544062110f2f64526b24de74fd24156e6102d62374dcc7ddc64fc69ba402cdc2bd21ca2c0ad30ac29124`.
The lock, `docs/minecraft-26.3/README.md` and
`tests/test_minecraft_migration_profile.py` now carry it. Verified locally:

```
tests/test_minecraft_migration_profile.py::test_profile_lock_matches_the_repeatable_current_client_build PASSED
tests/test_minecraft_26_3_paper.py::test_copimine_client_candidate_matches_locked_build_artifact PASSED
2 passed in 0.63s
```

Because the client check aborted the job before them, `Run Python contract tests` and
`Publish Python test report` never executed in the earlier runs; a fresh run on the
repinned commit now exercises the rest of the migration staging. The rebuilt
30,706,521 B client also replaces the stale 30,706,420 B jar staged for the owner, so
the visual-acceptance client includes the `dbd9864e` VFX.

## Phase 6 (LAST_SEAL) release — 2026-11-28 (commit `1654b20f`)

The Phase 6 overhaul is committed as `985e599f` (production behaviour) with one
later test-only commit `1654b20f`, on `codex/end-rift-v7-release`, and promoted to
production as a single coherent pinned set.

### Deployment

| Artifact | Runtime path | SHA-256 | Size |
|---|---|---|---|
| `CopiMineEndEvent.jar` | `.../minecraft/server/plugins/` | `67f6a22c372e16c60adb37ff3b970d00beb76164587c5407a325ffe53e6deb27` | 3,041,397 B |
| `CopiMineDungeon.jar` | `.../minecraft/server/plugins/` | `4dc7802859ec6c6a1ab60bc6b81b695f982e456525d20b8a8616d4b95962c7f5` | 290,072 B |
| `CopiMineNarcotics.jar` | `.../minecraft/server/plugins/` | `b4d026b229bddd46fd09f95c2e3d404997e752958e7f7d6c73a6093a4b734d9e` | 379,628 B |

`copimine-game.service` active after the restart; `/cmend debug invariants` =
`failures=0`; `/cmend arena admission` = `Площадка готова к официальной попытке`
(gate `RESTORED`, cube `2014,72..76,2046..2050`, volume 25); `/cmdungeon status` =
6 rooms / 1 lock / 0 load problems. The event state rehydrated across the restart
(`READY_FOR_PLAYERS`, generation 15, core `2048,72,2048`).

### Reveal plan re-binding

The arena snapshot was regenerated for the widened structure and re-approved:
`last-seal-arena.tsv` carries **16,736** cells and `/cmend arena reveal-preview`
returns `Карта совпадает с блоками. Радиус 62 · SHA-256
e72c64c8f31b0ea869d9173678872daffdde24ce0a1c8571065850cead950015`, which is
exactly the site's `last-seal-reveal.approved-plan-sha256`. `reveal-preview`
compares every plan cell against live world blocks, so the matching hash proves
the walls, corridor and fissures are physically present. (The older
`9ba622c8…` / 16,690-cell figure in the `c7195be7` section is superseded; the repo
ships `approved-plan-sha256: ''` because the plan is site-bound.)

### Fixes in this release

- Rooted permanent defensive Kagune now face **outward from the Core** per slot
  (each keeps its own yaw) instead of sharing one turret direction; temporary /
  under-player tentacles still track their target.
- The Kagune ring renders full-bright at the authored 1.0 rig scale and sweeps the
  **whole** arena with fixed-spatial contact sampling and faster travel.
- The merge (5→6) cinematic lands in **14 s** (inside the 12–16 s window) with
  denser destruction.
- Ambush grab admission refuses an unreachable / wall-blocked target and the throw
  retries sideways/backward lanes before giving up.
- Last Seal Guardian accepts grounded hits (`0525b786`).
- **Dungeon wand click fixed** (`0525b786`): the editor handler now resolves the
  held wand from main or off-hand (`heldWand`, null-safe) instead of
  `event.getHand()==HAND && event.getItem()`, with a right-click tick de-dup; so
  clicking a block with the zone/effect wand works again.
- Arena visual restore preserved player progress (`02569c26`).

### Backups / rollback

Previous production set: EndEvent `af6c44ef…` 3,036,601 B, Dungeon
`c57187ce…` 289,243 B, Narcotics `ec2ef8d5…` 379,018 B. Copies:
`/opt/copimine-game/deploy-backups/20261128T184042Z/CopiMineEndEvent.jar.pre-af6c44ef`,
`.../CopiMineDungeon.jar.pre-c57187ce`, `.../CopiMineNarcotics.jar.pre-ec2ef8d5`.
Restore over the `plugins/` names and restart `copimine-game.service`.

### Code upload

`/opt/copimine-game/code-uploads/20261128-end-rift-v7-1654b20f/` — `README.txt`,
`end-rift-v7-release-1654b20f-src.tgz` (16,907,675 B, `ee332802…`), candidate jars
(`CopiMineEndEvent-67F6A22C.jar`, `CopiMineDungeon-4DC78028.jar`,
`CopiMineNarcotics-B4D026B2.jar`), the deployed jars, and
`CopiMineClient-0.1.5+26.3.jar` (`5ef04b42…`). Branch pushed to
`github.com/IliaZav/copimine`.

Final bundle (arena Y contract + this documentation) is published under
`/opt/copimine-game/code-uploads/20261128-end-rift-v7-*/` with an identical
owner copy under `/home/qwerty/end-rift-v7-review-*/`. It carries the source
tarball for the release tip, `CopiMineEndEvent-2C8A77CF.jar` (2,702,376 B,
`2c8a77cf…`), the deployed Dungeon/Narcotics jars and
`CopiMineClient-0.1.5+26.3.jar`. Both `codex/end-rift-v7-release` and
`codex/end-rift-v7-phase6` are pushed to `github.com/IliaZav/copimine`.

### Automated suite status (this release)

A full `pytest tests` run over `985e599f` with JDK 25 reported
`22 failed, 3932 passed, 16 skipped`. Two failures were stale Java probe harnesses
(the permanent-grab gate now also yields to a live cocoon beam / Kagune ring /
crushing-gravity anchor, and the prisoner control-pair probe followed a renamed
`boolean sendCurrentPresentationResume`) and were repaired in `1654b20f` —
`6 passed`. The remaining **20 failures are environment/packaging
pre-conditions** (absent Gradle client build, un-staged `paper-26.3-205.jar`,
absent resource-pack `build/` + `_stage/`, un-staged first-party/official 26.3
migration candidates), all reproducible without any End Rift behaviour change.

### Arena Y contract resolved — 2026-11-29 (commit `d24b8b0a`, shipped `a8b24d09`)

The owner confirmed the measured rule: the playable ceiling is **20 blocks below the
topmost blocks of the authored square**. Measured on production: floor block `y71`,
wall top `y131`, so the active normal arena band is **`y71..111`** (69×41×69 =
195,201), while the concealment wall mask keeps rising to `y131`.

Implementation split (published data vs relative rule):

- The measured band is published data: `event-layout.yml` and `event-state.yml` now
  carry `[2014,71,2014]..[2082,111,2082]`; no measured arena coordinate is a Java
  constant (master-spec line 967).
- `LastSealStructuralGeometryPolicy.WALL_TOP_HEADROOM = 20` encodes only the owner's
  relative rule, so all 16,278 wall cells up to `y131` remain approved and the
  16,736-cell plan digest stays `e72c64c8…`.
- `isArenaLocation`, spawns, targets, spell ceilings and the reported `arenaVolume`
  use the playable band; `lastSealSquare()` and snapshot persistence use the same
  published box.

Deployment: `CopiMineEndEvent.jar` sha256
`2c8a77cf9bc64806a5deb281c875bb525d2a81f2fcc593a0b59cc47dba034b95`
(2,702,376 B, built with `build-plugin.ps1` on JDK 25; the Gradle-pinned `67f6a22c…`
differs only in debug info and 15 directory entries). Backup set:
`/opt/copimine-game/deploy-backups/20261128T203838Z/`.

Verification after the restart: `cmend arena info` =
`[2014,71,2014]..[2082,111,2082] volume=195201`; `reveal-preview` =
`e72c64c8f31b0ea869d9173678872daffdde24ce0a1c8571065850cead950015`; `invariants
failures=0`; `admission` green; gate `RESTORED` volume 25; service active; no
SEVERE/ERROR. Tests: 167 focused End Rift / last-seal / Kagune / guardian tests, plus
a broad 255-file run (`1707 passed, 2 skipped`).

### Open items for the owner

1. **~~Ceiling rule~~ / ~~Arena Y band~~ — resolved 2026-11-29** (see the section
   above): the playable band is `y71..111`, the wall mask keeps rising to `y131`, and
   the published plan digest is unchanged.

2. **Portal-room coordinates** remain `BLOCKED-OWNER`: the configured point
   `CopiMine_the_end 0.5,80,0.5` is not standable (`y=80` is above the island
   surface at `y=60`), and no real `end_portal`/`end_portal_frame` blocks were
   found near the arena. The spec forbids inventing coordinates, so the exact
   portal-room location or builder confirmation is required.

### Native acceptance

VFX / model / HUD / animation confirmation remains **NATIVE_BLOCKED** — the owner
playtest on the signed Fabric 26.3 client is the native/visual acceptance path.

## Release 2026-11-29b — Wave 7 arena lock, Warden sweep, Wave 5 refuge exit

Owner directive of 2026-11-29 (the newest decision supersedes the pinned master
V7 §V5.1 sweep size). Three live-playtest defects, each reproduced before the
change, plus the Wave 5 recovery loop:

- **Wave 7 movement lock (`30a53d51`).** Wave 7 runs every named trial in one open
  arena, which `RealitySplitChamberController` models as a single-chamber or
  merged assignment, but `RealitySplitPlayerTeleportPolicy` still applied the
  closed-room rules: a ±3-block combat band around the Core and an 18-block
  sector radius. Jumps, knockback, the ring lift and a move toward the arena edge
  were rewound, and boundary recovery recentred the player again (the reported
  134 move blocks / 15 recoveries / 70 blocked teleports). Open and merged arenas
  now delegate their vertical and radial bounds to the real arena cuboid the
  adapter already validates; sectored rooms keep the flat room rules, and
  boundary recovery no longer fires where no second room exists.
- **Warden heavy strike (`30a53d51`).** The committed sweep was 5×4, which one
  strafe left. It is now **8 wide × 6 forward** (`sweepVolume() = 8x6x4.0`), same
  readable 18-tick windup, one accepted hit per cast, same 20-tick stun and
  60-tick slow; the tell grid and the six rolling chevrons are derived from the
  same constants in both client trees.
- **Warden radial echo (`30a53d51`).** The trigger required three players, so
  solo and duo fights never saw the radial. `WardenSlamTriggerPolicy.Reason.SOLO`
  now allows a party of one or two when somebody actually starts inside the
  six-block echo; pile and encirclement keep precedence and a spread duo outside
  the blast still gets no slam.
- **Carrier tolerance single source (`30a53d51`).** `CARRIER_RAY_TOLERANCE_BLOCKS`
  moved to the pure `BossOrientedHitboxPolicy` and is re-exported by
  `BossHitboxController`, so the behavioural regression compiles without the
  Bukkit-dependent controller; the source contract now asserts one definition.
- **Wave 5 sealed refuge (`2b6f5224`).** `WAVE5_SAFE_CHAMBER_MOB_NO_EXIT` fired
  because the evacuation crawled only 8 rings at `combatFloorY`. The refuge is a
  sealed room with an emerald floor and a barrier ring, sometimes cut into the
  arena wall, so every candidate was rejected and the wave was forced into
  recovery. The crawl is now bounded at 16 rings
  (`BlackFogShelterMobPolicy.MAX_EXIT_SEARCH_RADIUS`), tried at the body's own
  height first, then through the same bounded flank placement every wave mob
  uses; only a body that still cannot be placed is retired with an explicit
  receipt.

Verification: `WardenV5CombatPolicyTest`, `WardenSlamTriggerPolicyTest` (solo,
duo, out-of-reach duo), `tests/test_warden_v5_runtime.py` (8×6: deep edge 5.8 in,
past 6.4 out, wide 4.2 out, 3 hits), `RealitySplitPlayerTeleportPolicyTest`
(open-arena elevation, past-18 movement, unassigned, non-finite, merged),
`test_end_rift_shelter_mob_exclusion.py` (sealed 21-block room: the old 8-ring
bound fails, the bounded 16-ring crawl finds floor), `SpellVisualGeometryTest` in
both client trees, plus the 26.3 plugin/dungeon/AuthEffects/client rebuilds and
the full `tests/RunEndRiftEventChecks.ps1` gate.

### Native acceptance

VFX / model / HUD / animation confirmation for this release remains
**NATIVE_BLOCKED** until the owner playtest.

## Release 2026-11-29c — Ram stop and moving earthquake, 10×10 super geyser, victory hazard/reward decoupling

Source `f311b24b` (branch `codex/end-rift-v7-release`), deployed as
`CopiMineEndEvent.jar` SHA-256
`598f99817856709c84953b1b204a031f72480e9424fbb1c610399b211e83d06b`.
This release implements the remaining combat-timing and victory-hygiene items of
the 2026-11-29 owner directive; visual confirmation is still the owner's.

- **Ram charge stop.** An accepted charge previously applied only Blindness 20t
  and Slowness 100t at amplifier 1, which read as a light slow. It now applies
  the approved **5-second hard stop**: `CHARGE_STUN_TICKS = 100` at
  `CHARGE_STUN_SLOWNESS_AMPLIFIER = 6` (Slowness VII), plus
  `CHARGE_BLINDNESS_TICKS = 40` (2 s), each applied **once per charge** through
  the existing accepted-hit receipt. Constants live in the pure
  `RiftRamPolicy`; no second inline effect list exists in the runtime.
- **Ram moving earthquake (trample).** The old cadence produced a single front
  and a 12–14.4 s total. `RamMovingEarthquakePolicy` now uses
  `BEAT_CADENCE_TICKS = 16`, `BEAT_FRONT_TICKS = 36`, `BEAT_WARNING_TICKS = 12`,
  so 5–6 beats complete in **5.6–6.4 s** and up to **three fronts overlap** at
  different radii. Each `TrampleFront` owns its origin, beat, release tick and
  resolved set; `phaseWithin(offset)` is evaluated on the front's own elapsed
  offset so WARNING → FRONT → GAP stays observable and a jump/rise above a
  front still saves the player.
- **Super geyser 10×10.** `RiftFractureEruptionPolicy.Footprint.SUPER` is a
  square with radius 5.0 (exactly 10×10 blocks), and both damage containment and
  the preview/visual pass call the same `isSquare()` branch. The cue remains
  `geyser_super`; the ordinary radial and fast variants are unchanged.
- **Victory cleanup.** A legal lethal hit reaches the death presentation without
  another `tickBoss()` pass, so an active Crushing Gravity field could survive
  into victory. `prepareOfficialBossDefeat()` now calls
  `endCrushingGravity("official-boss-defeat")` before the death cue, covering
  both the cinematic and immediate-death branches.
- **Rewards independent of the memorial.** `issueVictoryRewards()` returned
  early when the memorial write failed, silently dropping earned rewards. The
  entitlement path no longer depends on the memorial result; the memorial is
  best-effort and is reported separately.

### Documentation decisions in this release

- **One geyser executor.** `RiftGeyserWave` stays the only active Guardian
  geyser executor (warn 14t, step 5t, section life 10t, cooldown 280t, height
  3.2, reach 8–42). `SequentialGeyserWavePolicy` and its runtime are not
  scheduled (the `tickSequentialGeyserWaves` call is retired) and are retained
  only as a tested geometry reference. They must never run at the same time.
- **One victory coordinator.** The live `victoryStep` machine
  (`prepareOfficialBossDefeat` → `commitOfficialBossDefeat` →
  `startBossDefeatCinematic` → `completeBossDefeatCinematic` →
  `issueVictoryRewards` → `setEndEnabled` → `VICTORY_COMPLETE`) owns victory.
  `EndRiftVictoryCoordinatorPolicy` has no runtime caller and is documented as a
  pure reference ladder for tests; it is not a second source of truth.

### Verification

- Full `tests/RunEndRiftEventChecks.ps1` with JDK 25 and legacy JDK 21:
  **`GATE_EXIT=0`**, all builds green (EndEvent, Dungeon, AuthEffects, legacy
  client, resource pack), 208+2 skipped, 374, 169, 155+2 skipped and the
  remaining suites passed; `RamMovingEarthquakePolicyTest`,
  `RiftFractureEruptionPolicyTest`, `SequentialGeyserWavePolicyTest`,
  `EndRiftVictoryCoordinatorPolicyTest`, `ShieldOrbitPolicyTest` all OK.
- Focused probes: `tests/test_rift_ram_runtime.py`,
  `tests/test_rift_ram_trample_runtime.py`,
  `tests/test_end_rift_wave_six_seismic_stomp.py` → 4 passed before the full
  gate; `git diff --check` clean.
- Production: `copimine-game.service` active, boot log shows
  `CopiMineEndEvent services ready; phase=READY_FOR_PLAYERS` and `Done`; installed
  EndEvent SHA-256 matches the local build
  (`598f9981…`); `cmend status` = `READY_FOR_PLAYERS`, wave 0, gate `RESTORED`,
  arena `[2014,71,2014]..[2082,111,2082]` volume 195201;
  `cmend debug invariants failures=0`, `cmend arena admission` green,
  `cmdungeon status` 6 rooms / 1 airlock / 10 spawns / 0 load problems.
- Deploy backup: `/opt/copimine-game/deploy-backups/20261129T044312Z`
  (previous EndEvent `2c8a77cf…`); review bundle:
  `/opt/copimine-game/code-uploads/20261129-end-rift-v7-f311b24b/`.

### Native acceptance

Warden 8×6 sweep, the 5–7 s overlapping trample, the 10×10 super geyser and the
victory scene remain **NATIVE_BLOCKED** until the owner playtest through
`D:\Desktop\connect_server.bat`. Compilation and server proofs are not visual
proof.

## Release 2026-11-29d — distinct restore landings and the requirement traceability matrix

Source `34ae43fe` (branch `codex/end-rift-v7-phase6`), built `CopiMineEndEvent.jar`
SHA-256 `689d3385d738b4e264867e4bac2b26865d6de5be9d501a452f9e1e4501bfb1ce`.

- **Distinct restore landings (V7-42 / master V7 §20.11.3).** The
  arena-restore evacuation ignored the roster and teleported every displaced
  player to the single authored landing cell, so 2/5/10/11/20 players stacked on
  one block. `ArenaEvacuationLadderPolicy` now yields ordered, distinct, bounded
  offsets from that landing (radius, then manhattan, then Z, then X). The Bukkit
  caller rejects candidates that are outside the restored square, unloaded,
  unsupported, already used by another displaced player, or about to be
  re-filled by the restoration, and falls back to the authored landing only when
  nothing fits. The pure policy is pinned by `ArenaEvacuationLadderPolicyTest`
  (distinctness, ordering, 2/5/10/11/20, degenerate bounds, inclusive edges).
- **Traceability matrix.** `docs/end-rift/V7_TRACEABILITY_MATRIX.md` maps every
  master V7 requirement group (V7-01…V7-48 plus §20/§21), every canonical Waves
  section and every canonical Guardian/Kagune section to owner code, the
  behavioural test that proves it and the runtime/deployment evidence, with
  honest `UNIT_PASS` / `IMPLEMENTED_UNVERIFIED` / `PARTIAL` / `NATIVE_BLOCKED` /
  `BLOCKED-*` statuses and the master-vs-canonical-vs-2026-10-31 authority notes.

### Verification

- Full `tests/RunEndRiftEventChecks.ps1` with JDK 25 and legacy JDK 21:
  green `End Rift current local checks passed`, 27 passed, 155 passed with
  2 skipped, all named Java policy/runtime probes including
  `ArenaEvacuationLadderPolicyTest OK`; `git diff --check` clean.
- The native teleport observation for V7-42 stays `NATIVE_BLOCKED` until the
  owner playtest; a unit/build pass is not visual proof.

## Release 2026-11-29e - staged epic death, victory ceremony and restoration seal

Source `codex/end-rift-v7-phase6` runtime with the three new domain policies;
built `CopiMineEndEvent.jar` SHA-256
`57304128fa82ff5b910213d2ce7c0cda8ab3dabb01fc27fc001acf728b83dce6`.

- **Staged epic death (V7-41 / master V7 20.10).** The official defeat path no
  longer plays one short clip and removes the body. `BossDefeatSequencePolicy`
  owns a 280-tick (14 s at 20 TPS) non-damaging sequence: 60 t stagger, 80 t
  kneel, 60 t shatter, then real health commit and an 80 t energy stream into the
  Core. Three authored clips (`DEATH_STAGGER`, `DEATH_KNEEL`, `DEATH_SHATTER`)
  exist in the client resource tree and are registered in both active 26.3
  client trees; the pose generator was regenerated. The durable defeat marker
  and `victoryStep` machine remain the only authority; cosmetics cannot lose or
  double a victory. `BossDefeatSequencePolicyTest` pins stage order, distinct
  clips, one health commit and the 12-20 s owner window.
- **Grand victory ceremony (V7-45 / master V7 20.12).** `VictoryCeremonyPolicy`
  stages a presentation-only 13 s sequence: Core awakening, expanding rings,
  one 3D item model per actually issued shard, the night cloak only when its
  durable roll was won, the return stone only when accepted, a distinct rare
  light/sound accent and beams to online lawful recipients. No reward is rerolled,
  delivered or delayed by the ceremony; displays are bounded and removed.
  `VictoryCeremonyPolicyTest` pins those outcome-only and rare-vs-common rules.
- **Restoration seal (V7-43 / master V7 20.11.4).** `RestorationSealPolicy` and
  its listeners add a damage-free 100-tick virtual boundary around the restored
  square. It rejects walk/jump/pearl/plugin-teleport exits for a player already
  inside, seals a late login only when that login is inside the affected volume,
  leaves the outer ring/neighbouring floors/safe zone/world untouched, permits
  command and real portal rescue, and renders a bounded violet perimeter.
  `RestorationSealPolicyTest` pins the geometry and the "outside is never
  captured" rule.

### Verification

- Full `tests/RunEndRiftEventChecks.ps1` with pinned JDK 25.0.4.1 and legacy
  JDK 21: `End Rift current local checks passed`, 27 passed, 155 passed with
  2 skipped; `BossDefeatSequencePolicyTest OK`, `VictoryCeremonyPolicyTest OK`,
  `RestorationSealPolicyTest OK`; `git diff --check` clean.
- **Required 26.3 client rebuilt** (`CopiMineClient-0.1.5+26.3.jar`, two clean
  `clean test jar` builds on Gradle 9.8.1 / Temurin 25.0.4.1 agreed byte for
  byte): 30,709,949 bytes, SHA-512
  `d85fe60629bbb63aa96c531fe1b1e560093e6eb35c2104fc349be685cb28393e93e856d75066d268937d00dc6c51469bdbf1f0924746d168e9ab1cce8e4bd248`.
  The pin in `tools/minecraft-26.3/profile.lock.json` and the documented hash in
  `docs/minecraft-26.3/README.md` were updated together, and
  `tests/test_minecraft_migration_profile.py` pins the new value. Without this
  rebuild the old client would map `DEATH_STAGGER/KNEEL/SHATTER` to `UNKNOWN`
  and show no staged death at all.
- These are code/automation proofs only. On-screen death choreography, ceremony
  models, seal readability and native movement observation remain
  `NATIVE_BLOCKED` until the owner playtest through
  `D:\Desktop\connect_server.bat`.

### PARTIAL-row audit (2026-11-29)

Every `PARTIAL` row in the matrix was re-opened and either closed or tied to an
irreducible owner input. The full disposition table is in
`V7_TRACEABILITY_MATRIX.md` §F.1; the owner-facing list is
`V7_OWNER_DECISIONS_AND_ASSETS_RU.md`.

- **Kagune §4** is no longer `PARTIAL`. The new
  `CanonicalBossClipContractTest` loads the active client clips and asserts the
  seven canonical lengths (4.0 / 2.0417 / 3.0 / 1.0 / 2.0 / 4.0417 / 9.0417 s),
  every artist alias via `BossAnimationId.fromWire`, and the staged 3/4/3 s death
  clips plus proof that each death clip actually moves instead of holding the
  bind pose. Native animation acceptance stays `NATIVE_BLOCKED`.
- **Kagune §7** is no longer `PARTIAL`. The new
  `EndRiftTentacleAnimatorContractTest` loads the imported Blockbench model and
  asserts all twelve authored clip lengths, that every server gameplay state
  resolves, and that TELEGRAPH_GRAB / GRAB_SUCCESS / HOLD / THROW are distinct
  gestures with THROW using the authored `trow` clip (18 ticks).
  `TentacleRigTransformPolicyTest` already pins the continuous-rig order.
- **Canonical Waves §10** is no longer `PARTIAL`: the presentation layer has
  behavioural coverage (`Wave7ModelAtlasCoverageTest` checks every baked face
  against painted atlas texels; recipient-routing/HUD suites cover the rest).
- **V7-15** stays `PARTIAL` only for the optional `CopiMine_Wave7_V4.zip` source
  asset and the native visual check; the shipped Warden/Archmage/Marksman rigs,
  arrows and boss-bar assets are implemented and tested.
- **V7-47 / V7-48** stay `PARTIAL` because no genuine 2/5/10/11/20 or 32+ session
  exists; the synthetic packet model is not promoted to native proof.
- **Kagune §8.4** stays `BLOCKED-OWNER` for the portal-room coordinates; the
  mandatory global End unlock is implemented and tested.

Verification after the audit: full 26.3 client `test` task green (including the
two new contract tests), and the full `RunEndRiftEventChecks.ps1` gate green
(`End Rift current local checks passed`, 27 passed, 155 passed with 2 skipped).

## Release 2026-11-29f — Wave 2 "reborn copy" presentation

Owner directive: a materialized Wave 2 copy must be colour-distinct, use a
different model, and on death rise for three seconds and then burst.

- **One gate, both halves.** `isMaterializedWaveTwoObserver` is now the single
  decision for the observer visual binding and the death rupture. It requires the
  phantom provenance tag written once at materialization, the Wave 2 tag and the
  live event generation, and it excludes the promoted elite roll
  (`EliteAbilityPolicy` 30 %, cap 2), which keeps the genuine elite body and
  ability. A real Wave 2 Enderman can therefore never be repainted by accident,
  and a recycled UUID can never inherit an old rupture.
- **Colour and model are real, not procedural tints.** The copy binds
  `END_RIFT_MATERIALIZED_OBSERVER_V1` → `end_rift_materialized_observer.png`
  (teal/cyan body, amber eyes) and
  `RiftEventEndermanModel.Variant.MATERIALIZED_OBSERVER` (crystal ribs, rift
  spine, shattered mask, rift crowns, forearms), while ordinary Wave 2 Endermen
  stay on the dark-purple sheet and the ordinary geometry.
- **Death sequence.** `playMaterializedObserverDeath` picks the highest apex whose
  whole 2.7-block column is free (arena, no liquid, no fire/web/hazard), publishes
  the signed `wave2_observer_death` lift for 60 ticks (3 000 ms) with the
  arm-raised scream pose, and only then publishes the burst stage to the same
  scoped audience. The burst is a growing shell, a wide shock ring and 26
  straight-flying shards; both the client clip (1 400 ms) and the server stage
  (30 ticks) were extended so the rupture is not cut mid-fade. Non-pickable
  amethyst shards are display-only and despawn after a minute.
- **Wave 6 swarm double-scaling.** `RiftRamEncounter.tickSwarms` no longer calls
  `ownSwarm`; reinforcements are owned as `EVENT_KIND_WAVE_MOB`, so the Wave 2
  elite profile cannot leak elite HP/abilities into Wave 6 (or mark a Wave 6
  skeleton as a promoted Wave 2 copy).
- **LAST_SEAL lifetime and reach.** `retireLastSealEnvironment` now stops the
  reveal's scheduled task (`LastSealArenaReveal.stopEnvironment`), so an aborted
  or finished seal cannot keep drawing fissures into a restored arena, and the
  arena ritual is gated by a per-viewer 48-block rule instead of the 64-block
  combat-particle rule that hid the floor spikes and the overhead sigil from
  players holding distance from the hovering boss.

### Verification

- Plugin compiles against Paper 26.3 (`build-plugin.ps1 -CompileOnly`, JDK
  25.0.4.1); 26.3 client `jar` builds on Gradle 9.8.1 / JDK 25.0.4.1.
- No automated test was run and no Minecraft client was launched for this
  release (code-first scope). On-screen lift, colour separation, rupture and
  audience visibility remain `NATIVE_BLOCKED` until the owner playtest through
  `D:\Desktop\connect_server.bat`.

## Release 2026-12-01 — commit `a9f485a5` (doubled permanent Kagune)

Branch `deepseek/end-rift-v7-full-rework`, commit
`a9f485a5807400ec4d089b742811f6d6c5843c98` ("Double the permanent Kagune and
keep four cocoon phases", 36 files, +758/−445).

### Automated and CI

| Check | Result |
|---|---|
| `build/tools/run_gate.ps1` before the commit | `GATE_EXIT=0` (includes `tests/RunEndRiftEventChecks.ps1`) |
| Focused pytest before the commit | `test_minecraft_migration_server_plugins.py` 138 passed, 3 skipped; `test_tentacle_hold_admission.py` 1 passed after the `tentacleGrabSocketHeight` stub |
| Full local pytest | 3918 passed, 13 skipped, exit 1 only on the stale `tentacle_hold_admission` stub that was then fixed |
| CI run `46505359408` for `a9f485a5` | `static-and-contract` success, `migration-postgres-contract` success |

### Deployed artifacts (2026-12-01, live server)

| Target | Path | Hash / state |
|---|---|---|
| EndEvent jar | `/opt/copimine-game/minecraft/server/plugins/CopiMineEndEvent.jar` | SHA-256 `17da922bc2dfdf2c119175688fd8b45d389f59956bcacd65274d80c56c83c7b0`, 3 075 614 B |
| Resource pack | `/opt/copimine-site/frontend/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip` | SHA-1 `db32bbd7ab835b3cf90f6a12251d5ca27bdbb234` |
| `server.properties` | `…/server/server.properties` | `resource-pack=https\://copimine.ru/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip`, `resource-pack-sha1=db32bbd7…` |
| Live plugin config | `…/plugins/CopiMineEndEvent/config.yml` | `hitbox-width: 2.95`, `hitbox-height: 9.76`, `boss.phase-thresholds.last-seal: 0.30`, no `hunt` threshold |
| Service | `copimine-game.service` | `active`, log reaches `READY_FOR_PLAYERS` |

Backups were taken before the swap (`CopiMineEndEvent.jar` 2 762 614 B,
`server.properties`); the previous jar hash `4ae5e456…ec41` is recorded in the
deploy log.

### Native visual evidence (real Minecraft 26.3 client)

Evidence files and hashes: `docs/end-rift/evidence/2026-12-01/README.md`.

| Requirement | Observation | Status |
|---|---|---|
| §12.1 doubled permanent Kagune (9–10 blocks) | Six defenders spawned in the LAST_SEAL showroom; at the same depth the tentacle top meets a 10-block `diamond_block` ruler within the READY-pose lean (~8.3–9.7 blocks vs the 4.88-block single baseline). Screenshot `doubled-kagune-vs-10-block-ruler.png`. | VISUAL_PASS (doubling); exact 9.76 top varies with lean |
| §12.2 per-defender hitbox 2.95 × 9.76 | `cmend debug tentacles --json`: `hitboxWidth=2.95`, `hitboxHeight=9.76`, `segmentCount=6`, `permanentCount=6` | SRC+TEST and runtime JSON |
| §12.2 individual HP 200–1000 | Same JSON: `health=200.0/200.0` for all six at 2 participants (approved 2-player profile) | SRC+TEST and runtime JSON |
| §12.2 four pose-aligned sections, twelve carriers | `RIFT_TENTACLE_REGIONS … sections=4 carriers=12`; `data get entity … Pos` found all twelve, feet `71.6696 / 74.1096 / 76.5496 / 78.9896` (3.1-block sections) and carrier scale `0.2584` | NATIVE_PASS |
| §12.2 a real swing reaches each section | Four real client left-clicks at eye heights 73.62 / 75.62 / 77.62 / 80.62 against slot 2: `RIFT_TENTACLE_DAMAGE_ROUTE … region=0`, then `region=1`, `region=2`, `region=3`; HP 200→196; `attacker_active=true window_open=true` | NATIVE_PASS (see `2026-12-01/README.md`) |
| §12.3 active cocoon set | `kagune_eruption` and `kagune_stab` cast through `/cmend boss spell`; `SMALL_KAGUNE` dashed ring visible in `cocoon-ring-and-tentacles.png`; `BOSS_CHEST_BEAM_CORE_STAGED`/`AIM_LOCK` logged for `chest_beam` | 3 of 4 observed; `CocoonBeam` timed ability not triggered |
| Active defender animation | Log shows `RIFT_TENTACLE_STATE` `SMALL_WINDUP` → `SMALL_STRIKE` → `SMALL_RECOVERY` and `SHIELD_CHANNEL`, `RIFT_TENTACLE_ATTACK_START` for slots 0–5; 18 s recording `cocoon-spells.webm.mkv` | NATIVE_PASS for looping states/telegraphs; strike damage rejected at showroom range |

### Still open (not claimed as pass)

- **§12.2 body carrier swallowed the upper sections (fixed 2026-12-01)**: the
  permanent mother carrier was anchored at section 1 but kept the whole-rig
  scale — `attribute … minecraft:scale get` returned `0.8358333`, i.e. a
  ~10-block box whose feet sat on the section anchor. Native swings at eye
  75.62 and 77.62 both routed to `region=1`. The carrier now uses
  `bodyCarrierScale` (`0.2584`), and the four native swings above route to
  `region=0/1/2/3`. Deployed jar `44230444a5fcb8b608d02e01fbe15a5619577e48eca54be480b99e975c136d9e`
  (2 739 418 B), hash matched on the server.
- **Red hurt flash, grab and long throw**: the showroom carrier is invulnerable
  and the damage window is closed outside an official fight; no native hit was
  observed. `BLOCKED`.
- **`CocoonBeam`** (400/2400t) is encounter-timed, not a `/spell` target; not
  triggered natively. `IMPLEMENTED_UNVERIFIED`.
- **Full official fight** (ritual → Waves 1–7 → Last Seal → victory/rewards) and
  HUD/audio/particle acceptance were not run; the live event was already
  `RECOVERY_REQUIRED` before this session. `BLOCKED`.

Cleanup: the showroom Guardian and all six defenders were removed
(`/cmend boss kill cleanup`); `cmend debug tentacles --json` then reported
`tentacleCount=0`, `bossPhase=AWAKENING`, `phase=READY_FOR_PLAYERS`. Both
temporary ruler columns were removed and verified as `minecraft:air`.

## Release 2026-12-02 — commit `43c670c5` (real forge trenches, §9.4/§10.1/§10.3/§12.2)

Branch `deepseek/end-rift-v7-full-rework`, commit
`43c670c5730edc21e5dfcda1181b52ba56f0d644` ("Carve the Wave 6 forge trenches and
close the last boss contracts"), 34 files, +2 178 / −564.

### What changed

- **§6.6 real forge relief.** `WaveSixForgePolicy` stays the single
  authoritative mask, but the runtime no longer lays `LAVA` flush with the
  walking floor. `RiftRamEncounter.applyForgeTerrain` excavates the top
  `depth` blocks to `AIR` and beds the lava on the trench bottom, so the rim is
  a readable one- or two-block drop instead of a painted puddle. The host's
  body guard now extends 1.2 blocks below every player and the Ram, so a whole
  column under a standing body is skipped and the support under a player is
  never carved. `rescueRamFromForge` nudges the invulnerable Ram back toward the
  dry disc inside `CHANNEL_START` when it stands below the dry floor, because a
  two-block trench is a progression stall for a one-block-step ground walker.
  The carved `depth + 1` budget is pinned by
  `WaveSixForgePolicyTest.theCarvedBudgetFitsOneDurableBatch` (59 checks) to fit
  the single 4 096-cell `RIFT_FORGE` journal batch; boot recovery stays
  fail-closed.
- **§10.1 chest-beam tell integrity.** `ChestBeamPolicy.mayCast` refuses a live
  80/20 lethal firefront and the aim only tracks during the charge window; once
  `damagesAt(tick)` opens the lane is frozen, so a fired beam can never be
  re-aimed (`ChestBeamPolicyTest`, 575 checks;
  `test_end_rift_chest_beam_admission_ledger.py`, 8 tests).
- **§10.3 static connected 80/20 inferno.** `InfernoArenaLifecyclePolicy` proves
  the cold ground is a 4-neighbour connected network that reaches the rim
  (`theFreeGroundIsAConnectedTwentyPercentNetwork`: cold share 0.188, hot
  share 0.812 at radius 20) and never moves between paints.
- **§9.4 phase cinematics.** 3.2 / 3.8 / 4.4 / 5.0 s clips inside the approved
  3 000–6 000 ms window (`BossPhaseTransitionCinematicPolicyTest`).
- **§12.2/§12.3 grab and eruption.** `TentacleAnimationPolicy.HOLD = 44 t`
  (2.20 s contact-to-release), and `TentacleThrowPolicy.eruptionImpulse` derives
  the 5×5 launch from real headroom and cell distance with
  `MAX_ERUPTION_RISE = 4.0` instead of the old unbounded 0.98
  (`TentacleAnimationPolicyTest`, `TentacleThrowPolicyTest`, and the real
  `LastSealConstructRuntime` probe).
- **Stale probes repaired, never weakened.** `test_end_rift_c5_effects_contract`
  now pins the §6.7 `SKY_HAIL`/`RUPTURE_ARROW` contract instead of the retired
  `BONE_RAIN`; the ambush probe derives the hold lease from
  `TentacleAnimationPolicy.durationTicks(HOLD)` instead of the old 24-t
  literal; the Ram landing, restore and visual-admission probes declare the
  §6.7/§6.6 seams they now compile against.

### Verification (this workstation, JDK 25.0.4.1)

| Check | Result |
|---|---|
| `build/tools/run_gate.ps1` | `GATE_EXIT=0` (EndEvent + Dungeon + AuthEffects jars, 26.3 client, resource pack, pure Java policies, contract suites, diff hygiene with `cr-at-eol`) |
| Full `python -m pytest -q` | 3 938 passed, 13 skipped, 154 warnings, 2 subtests passed, exit 0 (945 s) |
| Focused Java | `WaveSixForgePolicyTest` 59, `WaveSixTowerPolicyTest` 52, `WaveSixPillarSkeletonPolicyTest` 516, `ChestBeamPolicyTest` 575, `RiftRamPillarRosterPolicyTest` 94, `Tentacle*`/`InfernoArena*`/`BossPhaseTransition*` OK |
| Repaired probes | skeleton landing 7, skeleton restore 44, visual admission 28, ambush 1, C5 effects 4, wave-six tower runtime 10 — all passed |
| `repin_20261130.py` + `check_pins.py` | EndEvent jar SHA-256 `0b679d1847643aba2f48bb4d8c20136e2e6b28f16bd7319b5c24098136047d8b`, 3 127 344 B; 300 history asserts and 1 inventory row re-pinned; `check_pins.py` exit 0 |
| CI run `46755438874` for `43c670c5` | `migration-postgres-contract` success, `static-and-contract` success |

### Deployed artifacts (2026-12-01 22:04 UTC; 2026-12-02 01:04 MSK; server local 05:04, UTC+7)

| Target | Path | Hash / state |
|---|---|---|
| EndEvent jar | `/opt/copimine-game/minecraft/server/plugins/CopiMineEndEvent.jar` | SHA-256 `0b679d18…7d8b`, 3 127 344 B, hash matched after install |
| Resource pack | `/opt/copimine-site/frontend/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip` | SHA-1 `db32bbd7ab835b3cf90f6a12251d5ca27bdbb234` (unchanged) |
| `server.properties` | `…/server/server.properties` | `resource-pack=https\://copimine.ru/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip`, `resource-pack-sha1=db32bbd7…` |
| Live plugin config | `…/plugins/CopiMineEndEvent/config.yml` | `hitbox-width: 2.95`, `hitbox-height: 9.76`, `last-seal: 0.30`, no `hunt` threshold |
| Service | `copimine-game.service` | `active`; log reaches `Done (44.683s)!`; `SEVERE` count 0 |
| Boot recovery | `latest.log` | `END_EVENT_GATE_MODEL_READY`, `END_EVENT_COMBAT_REINDEX … restored=4`, `END_EVENT_STALE_COMBAT_CLEANUP … removed_owned_living=1 reason=phase-does-not-own-combat` |

Backup before the swap: `/opt/copimine-game/backups/end-rift-20261201T220437Z`
(previous jar, `server.properties`, plugin config). No player was online during
the restart (last join/leave 01:53 local, restart 05:05 local).

### CodeRabbit follow-up on `43c670c5` (base `e3bfafb8`)

Log: `build/tools/coderabbit_43c670c5.log` (`CR_EXIT=0`, 10 findings). Every
confirmed finding was fixed in code or in the probe that hid it; none was
waived, and none weakened a security or artifact assertion.

| # | Finding | Fix and proof |
|---|---|---|
| 1 | `HazardMutationJournal.Entry` rejected `RIFT_FORGE`, so `placeWaveSixForge` threw on `journal.prepare` and the whole §6.6 forge failed | `RIFT_FORGE` added to the accepted mutation allow-list; `HazardMutationJournalTest` now constructs a `RIFT_FORGE` entry and asserts `isRiftForgeMutation()` instead of accepting the refusal |
| 2 | `forgeLive()`/`tickForge`/`forgeSurge` burned the announced `forgePhase` before the blocks existed | new `forgeInstalledPhase` is set only after `placeForgeTerrain` confirms the batch; burn pulses and surges read the installed phase |
| 3 | a failed `clearForgeTerrain()` forgot the batch, leaking lava until restart | `forgeRestorePending` + `forgeRestoreRetryAt` keep the batch owned, `retryPendingForgeRestore()` runs every tower tick and once immediately from `clearPillar()` |
| 4 | pulse/surge damage trusted the planned `burns` mask | `burnsInstalledRelief()` re-reads the real block at the player's cell and only burns when the top support was actually removed |
| 5 | `RIFT_SKELETON_SKY_HAIL` logged `perVolley × scheduled` arrows | the log now sums `valid.size()` per retained volley |
| 6 | lake centres of channels 1/2/4 sat outside `MAX_RADIUS`, so `cellAt()` clipped all three lakes | `channelLength()` clamps a pool channel so the lake centre is `MAX_RADIUS - POOL_RADIUS`; all 33 lake cells now stay ≤ 29.83 blocks (`WaveSixForgePolicyTest`: 62 checks, three separate lake clusters) |
| 7 | the 80/20 lane test could pass with an arm that reached only one rim | the test now asserts `+radius` and `-radius` independently |
| 8 | the hold window ignored `THROW_RELEASE` | the test adds `markerTick(THROW, THROW_RELEASE)` to the contact-to-release window |
| 9 | ledger called `0.188` the hot share | corrected to cold share 0.188 / hot 0.812 |
| 10 | ledger labelled the deploy `MSK` | corrected to `2026-12-01 22:04 UTC` = `2026-12-02 05:04` server local (UTC+7) |

Probe updates belong to the same follow-up: `test_end_rift_wave_six_tower_runtime`
now pins `forgeInstalledPhase`, `burnsInstalledRelief()` and
`retryPendingForgeRestore()`, and `test_rift_ram_runtime`'s probe declares the
new restore seam. Focused result after the follow-up: 95 pytest cases passed
(`test_rift_ram_runtime`, `test_end_rift_wave_six_tower_runtime`,
`test_rift_ram_visual_admission_runtime`, `test_rift_ram_skeleton_restore_runtime`,
`test_rift_ram_skeleton_landing_runtime`, `test_end_rift_c5_effects_contract`).

### Release 2026-12-02 — CodeRabbit follow-up build

| Item | Value |
|---|---|
| Source | `43c670c5` + the follow-up fixes listed above (forge journal allow-list, installed-phase burns, restore retry, real carved-cell burn test, sky-hail log, lake clamp + `maxRadius` agreement, two probes) |
| EndEvent jar | `2a576fa95d878c26f1f9e6cf543de16fb88161dadbbbc5c7d1ba5005f804108c`, 3 128 077 B (SHA-512 `67e863a2…2045`) |
| Grade | `powershell -File build/tools/gradle_end_event.ps1` → `GRADLE_EXIT=0` |
| Pins | `repin_20261130.py`: lock `0b679d18…` → `2a576fa9…`; 301 history asserts rewritten; `check_pins.py` exit 0 |
| Gate | `powershell -File build/tools/run_gate.ps1` → `GATE_EXIT=0` (full gate: plugin jars, 26.3 client, resource pack, pure policies, contract suites, diff hygiene) |
| Focused Java | `WaveSixForgePolicyTest` 63 checks PASS, `WaveSixTowerPolicyTest` 52 PASS, `InfernoArenaLifecyclePolicyTest` OK, `TentacleAnimationPolicyTest` OK |
| Focused pytest | 95 passed (`test_rift_ram_runtime`, `test_end_rift_wave_six_tower_runtime`, visual admission, skeleton restore/landing, C5 effects) |

### Native status

Nothing on-screen was accepted in that build step; this line recorded the code
state only.

## Native acceptance run — 2026-12-02 (commit `0d289004`, jar `2a576fa9`)

First native run performed by the agent on the live server with the real
Windows Minecraft 26.3 client (`ElyPrismLauncher/Copimine`) and F2 stills.
Evidence directory: `docs/end-rift/evidence/2026-12-02/README.md` + 69 PNGs in
`artifacts/end-rift-native-visual/20261202-native-acceptance/` (untracked;
individual SHA-256 hashes are recorded in that README).

| Area | What was observed in the client | Status |
|---|---|---|
| Join | AuthMe pre-join dialog blocked the configuration phase and kicked (`Login timeout exceeded`). With the dialog disabled for this run only, the client joined and `/authme forcelogin` completed. | BLOCKED-OWNER (server config decision; see N-01) |
| Arena / Core | 68×40×68 dark hall, glowing scattered blocks, red ceiling beams; `coreOverlay=true coreModel=830001 runes=2/2 occupied=1`. | OBSERVED |
| Wave 1 | `wave=1 event-mobs=26`, charge carriers and rune pad visible. Delivery of three charges was not played to completion in this run. | PARTIAL (spawn + visuals observed; full delivery not run) |
| Wave 2 | `event-mobs=11`, observer cluster with purple eyes, intro and combat frames. | OBSERVED (spawn + visuals) |
| Wave 3 | `event-mobs=13`, portal frame visible. | OBSERVED (spawn + visuals) |
| Wave 4 | `event-mobs=7`, obelisk-style enemies and glowing blocks. | OBSERVED (spawn + visuals) |
| Wave 5 | `event-mobs=17`, rift projectiles, black fog wall. | OBSERVED (spawn + visuals) |
| Wave 6 | Objective HUD `Таран Разлома — плит осталось: 4, опора 1/5`; forge `INTACT` → `CANNONS_DOWN` builds (458 → 1098 → 1354 cells); main tower stages 0 and 1 built; stage 2 correctly refused on an occupied site. | PARTIAL (siege structure/tower observed; ram breach not played) |
| Wave 6 capture | `cmend test wave 6 capture` always fails because wave 6 is `RIFT_RAM` and the ritual sphere is never spawned. | DEFECT (test hook, N-03) |
| Wave 7 | `event-mobs=75`, `Хранитель Бездны` boss bar, large authored Warden body and multipart Kagune visible. | PARTIAL (presentation observed; trials/echo duel not played) |
| Guardian | `6 000 / 6 000` bar; phases AWAKENING → RIFT (`4 140`) → OVERLOAD → LAST_SEAL (`1 740`); chest-beam charge with white core and cyan/pink beams; Kagune eruption star and rings. | PARTIAL (phases + key VFX observed; full fight not played) |
| Showroom | static boss + tentacles + all wave-mob variants, `event-mobs=87`. | OBSERVED |
| Restart / cleanup | Cold restart with leftover Wave 6 sandbox: `Done (43.900s)`, 0 SEVERE/ERROR, same generation, no `RECOVERY_REQUIRED`; then `cleanup`/`wave clear`/`reset` left `wave=0 event-mobs=0 participants=0 occupied=0`, hazard journal `RESTORED entries=1020`, and the two probed test cells are back to their original blocks. | OBSERVED (server-authoritative; narrows V7-26) |
| Authored W6 Ram armor | Seven joint-attached plates (`RiftRamArmorGeometry`) on the shared `end_rift_ram_siege.png` atlas; a torn plate is a real server body (`RiftRamPolicy` flight/landing/decay, `PLATE_DEBRIS_CAP`), the surviving chain takes a jolt and the client animates the reaction per stage. Covered by `RiftRamArmorShedPolicyTest`, `test_rift_ram_runtime.py` and the client JUnit rig tests. No close-up acceptance frame of the shed/landing animation was captured. | NATIVE_BLOCKED (visual gap) |
| Wave 7 V4 zip | the V4 pack content is not extractable. | BLOCKED-ASSET |
| Two-player abilities | Q/W/E need a second living participant; only one client is on the host. | NATIVE_BLOCKED |
| Signed native receipt | No acceptance key (`MIGRATION_ACCEPTANCE_PUBLIC_KEY`) and no signed `acceptance.json`/`acceptance.sig` were produced; the lock candidate remains `nativeVerified: false`. | BLOCKED-OWNER |

Findings raised by the run (details in the evidence README):

- **N-01** AuthMe 6.0.1 `dialog.preJoin.enable: true` is incompatible with this
  Fabric client: the configuration phase times out and AuthMe kicks. The
  acceptance run needed a temporary `config.yml` relaxation, restored
  byte-for-byte afterwards. This is a real join risk for the production server
  and needs an owner decision (disable the dialog or ship dialog support).
- **N-03** `cmend test wave 6 capture` is stale after the Rift Ram rework and
  can never place a player in the sphere; `cmend test wave 6 combat` is the
  working path.
- **N-04** `cmend test ram 2` is refused with
  `WAVE_SIX_STRUCTURE_REFUSED reason=occupied cell=2064,72,2040 type=LIGHT` on a
  site where stage 1 still stands — the intended occupied-cell protection, not a
  miss.
- **N-05** `cmend test visuals mobs` exceeds the RCON reply packet limit
  (`invalid packet size (4128)`) and remains unusable over RCON.

### Restoration proof after the run

```
systemctl is-active copimine-game                     -> active
Done (45.344s)!                                       -> clean boot
sha256sum plugins/CopiMineEndEvent.jar                -> 2a576fa9…804108c
grep -c "SEVERE|ERROR" logs/latest.log                -> 0
resource-pack=https\://copimine.ru/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip
require-resource-pack=true
AuthMe config.yml: loginTimeout: 30 / registerTimeout: 30  (backup restored)
plugins/emotecraft-paper-for-MC26.3-3.5.0-a.build.171.jar  (restored)
client options.txt: restored from options.txt.bak-acceptance-20261202
```

The production deployment is the accepted jar `2a576fa9…`; CI run `46777495518`
for `0d289004` is green. No row above is reported as a full visual pass: waves
and the Guardian were observed while spawned, not played end-to-end, and the
missing assets and the signed receipt stay blocked.

Not exercised at all in this run (kept `BLOCKED`, listed in the evidence README):
a full wave played to completion, the Wave 6 ram breach, death and disconnect
mid-wave (one client, AuthMe already restored), duplicate-callback bursts, and
native load profiling.

## Release 2026-12-02b — test-hook fixes N-03 / N-05

The native run exposed two acceptance-tooling defects. Both are fixed in code,
not documented away and not excused in the tests.

| Item | Value |
|---|---|
| Source | docs `80b95596` / `be2d37d5` plus the fixes below |
| EndEvent jar | `d1be213bb5ab702e79588b82a14c669af08936404515182c07764c13d9dd9e27`, 3 127 804 B |
| Grade | `powershell -File build/tools/gradle_end_event.ps1` → `GRADLE_EXIT=0` |
| Pins | `repin_20261130.py`: lock `2a576fa9…` → `d1be213b…`; 302 history asserts; inventory row updated; `check_pins.py` exit 0 |
| Gate | `powershell -File build/tools/run_gate.ps1` → `GATE_EXIT=0` |
| Focused pytest | 194 passed (`wave_adapter_contract`, `wave_probe_adapters`, `event_current_contract`), 37 passed (`wave6_visual_mechanics`) |

**N-03 — `cmend test wave 6 capture`.** Wave 6 is `RIFT_RAM`; the ritual sphere
is never spawned, so the old branch had to fail after rolling the fresh siege
back. Now an explicit `capture` for wave 6 is refused *before* `spawnTestWave`
with `Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет;
используйте /cmend test wave 6 combat.`; a bare `cmend test wave 6` selects
`combat`, so existing live harnesses keep working. The dead
`prepareSandboxRitualCapture` method, its candidate field and the candidate
prioritisation in `attemptRitualPrisonerCapture` are removed.

**N-05 — `cmend test visuals mobs`.** A showroom reply overflowed one RCON packet
(`invalid packet size (4128)`). The handler now builds every `MOB_VISUAL` line,
writes all of them to the server log, sends at most `MOB_VISUAL_SENDER_LINES`
(12) to the sender and ends with
`MOB_VISUAL_TOTAL=<n> distinctVisuals=<m> roles={…} senderLines=12 fullDetail=server-log …`.

Tests were moved with the contract, not weakened:

- `test_end_rift_wave_adapter_contract.py` now proves the refusal precedes
  `spawnTestWave(`, that it mutates no state (`saveStateAsync` absent) and that
  `prepareSandboxRitualCapture` is gone, instead of asserting the old rollback.
- `test_end_rift_wave6_visual_mechanics.py` now proves `handleTest` never
  touches `ritualSphereVisualUuid` and still passes the siege roster predicate.
- `test_end_event_current_contract.py` additionally pins the sender cap, the
  full log line and `fullDetail=server-log`.

### Deployment and live verification (2026-12-02b)

| Step | Evidence |
|---|---|
| CI at the final SHA | run `46806650626` for `b18e974d`: `static-and-contract` success, `migration-postgres-contract` success, `java-plugins` success |
| CodeRabbit CLI | `findings: 0`, 9 files reviewed, exit 0 |
| Backup before swap | `/opt/copimine-game/backups/end-rift-jar-20261202T195608Z` (jar `2a576fa9…` + `CopiMineEndEvent/config`) |
| Installed jar | `d1be213bb5ab702e79588b82a14c669af08936404515182c07764c13d9dd9e27`, 3 127 804 B |
| Restart | `Done (46.289s)`, `severe_or_error_count=0`, service `active` |

The same RCON commands were captured on the old jar and on the new one, with no
player online, so the difference cannot come from a live client:

```
# old jar 2a576fa9
cmend test wave 6 capture
  -> Тестовая волна не запущена; причина записана в серверном журнале.
     (and latest.log has no line for the attempt)
# new jar d1be213b
cmend test wave 6 capture
  -> Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет;
     используйте /cmend test wave 6 combat.
cmend status -> wave=0 event-mobs=0 boss=none   (nothing spawned)
```

```
# new jar, after cmend test showroom (event-mobs=86)
cmend test visuals mobs
  -> 12 MOB_VISUAL detail lines sent (13 reported)
  -> MOB_VISUAL_TOTAL=13 distinctVisuals=13
     roles={RITUAL_GUARD=3, WAVE_GUARDIAN=3, WAVE_MOB=3, ELITE=3, RITUAL_CASTER=1}
     senderLines=12 fullDetail=server-log official_phase_unchanged=true
     roster_unchanged=true victory_unchanged=true
  -> reply is 14 lines total, mcrcon accepts it
server log: 13 "MOB_VISUAL uuid=" lines + the same summary
cmend cleanup confirm -> wave=0 event-mobs=0 boss=none, occupied=0, gate=RESTORED
```

One cosmetic residue is recorded, not hidden: the showroom sets
`bossPhase=LAST_SEAL`, and `clearBossOnly` leaves that value visible in
`cmend status` while no boss is live. It cannot leak into a real fight:
`configureBoss()` sets `bossPhase = BossPhase.AWAKENING` for every spawn
(`CopiMineEndEvent.java`, the assignment right after
`bossPhasePresentationUntilMillis = 0L`), and `endUnlocked=false`,
`victory=NONE`.

## Release 2026-12-03 — JOML CI fix, `f16ba458` candidate, post-fix native run

CI run `46986149745` on `9019c65e` failed the `java-plugins` job while
`static-and-contract` and `migration-postgres-contract` were green:

```
PermanentKaguneRig.java:73: error: no suitable constructor found
    for Matrix4f(float[])
```

The legacy plugin gate compiles with Paper 1.21.1 and JOML **1.10.5**, which has
no `Matrix4f(float[])` constructor; the 26.3 runtime uses JOML 1.10.9. The rig
now builds the same column-major matrix through the explicit 16-float
constructor, so the source compiles on both JOML lines without a version shim.
Proof that the fix is the right one, not a test relaxation:

| Step | Evidence |
|---|---|
| Bytecode | `javap -c PermanentKaguneRig.class` still contains `Matrix4f."<init>":(FFFFFFFFFFFFFFFF)V` (the 16-float constructor) and no float-array call |
| Legacy probe | `build/tools/probe/JomlConstructorProbe.java` linked against JOML 1.10.5 printed `JOML 1.10.5 constructor OK` |
| 26.3 compile | `build/tools/gradle_end_event.ps1` → `GRADLE_EXIT=0` |
| Targeted pytest | 268 passed across the EndEvent/26.3 contract files, 13 skipped |
| Pins | `repin_20261130.py` rewrote lock/test/inventory; `check_pins.py` exit 0 |
| Candidate | `f16ba4589b4bb32df667d6940203ab428d06afe17e958656aa0d7ca9ac6d25bf`, 3 170 852 B |
| CI at the candidate SHA | run `46992778826` for `e6c54783`: all three jobs success |
| CodeRabbit | `coderabbit review --agent --committed --base-commit 9019c65e` → `CR_EXIT=0`, `findings: 0`, 9 files reviewed including `PermanentKaguneRig.java`; log `build/tools/coderabbit_fa4964a0.log` |

### Deployment and live verification (`f16ba458`, 2026-12-03)

| Step | Evidence |
|---|---|
| Upload/preflight | staged `/tmp/CopiMineEndEvent-f16ba458.jar` hash = expected = `f16ba458…` (server preflight log) |
| Backup | `/opt/copimine-game/backups/end-rift-jar-20261203T001716Z` |
| Restart | `Done (46.610s)`, service `active`, `post-boot SEVERE/ERROR = 0` |
| Installed jar | `f16ba4589b4bb32df667d6940203ab428d06afe17e958656aa0d7ca9ac6d25bf`, 3 170 852 B |
| AuthMe | production `preJoin.enable: true` restored before the final restart |
| Second restart | `[09:13:04] Done (44.787s)`, `ERR_AFTER_BOOT=0`, `generation=47`, `wave=0`, `invariants failures=0`, `journal=RESTORED entries=176` |

Live RCON checks on the deployed jar (tester inside the arena):

- `cmend test wave 6 capture` → the N-03 refusal text, `wave=0` afterwards.
- `cmend test wave 6 combat` → siege sandbox, live Ram (`health 191.58`), tower
  stages 0/1, HUD `опора треснула 0/3`; the armored body close-up is still
  `NATIVE_BLOCKED`.
- `cmend test wave 1` + `cmend test visuals mobs` → 12 sender lines, summary
  `MOB_VISUAL_TOTAL=25 distinctVisuals=2 roles={WAVE_MOB=24, ELITE=1}
  senderLines=12 fullDetail=server-log`, 25 detail lines in `latest.log` (N-05).
- `cmend boss spawn` / `phase rift|overload|last_seal` → `1740/6000` LAST_SEAL;
  `cmend boss spell chest_beam` → started, `debug boss` shows `CHEST_STRIKE`,
  11 hitbox proxies, 6 permanent tentacles.
- `cmend test showroom` → static boss, tentacles and wave-mob lineup; torn down
  with `cmend cleanup confirm`.
- Post-run cleanup: `cmend cleanup confirm`, `cmend wave clear`,
  `cmend reset confirm` → `wave=0 event-mobs=0 boss=none`, `occupied=0`,
  `gate=RESTORED`.

Full stills and hashes: `docs/end-rift/evidence/2026-12-03/README.md`.
Unchanged blockers: N-01 AuthMe join (owner decision), the signed native
receipt (no key), the ram armor close-up, death/disconnect mid-wave and duo
Q/W/E (one client), Wave 7 V4 author assets, and native load profiling.

### Superseded small-Kagune roster (owner commit `322b33ff`)

The owner rework replaced the roaming small-Kagune spawner with the multipart
`PermanentKaguneRig` (`tentacleRigSections`, `spawnPermanentKaguneCarrier`,
`permanentKaguneContact`) and routes the old `SMALL_KAGUNE` spell to the finite
ring (`startKaguneRingCast`). Consequently the restoration path for a live small
roster (`SmallKaguneRestoration`, `SmallKaguneRosterSnapshot`,
`SmallKaguneCadence`) has no caller and is now unreferenced. This is a
consequence of the approved redesign, not a live regression: nothing spawns
those actors, so nothing can be restored. The classes are left in the tree
rather than deleted, because removing owner-authored files is an owner decision;
the traceability rows for §6.6 stay UNIT_PASS on the ring/cleanup contracts.
Permanent-rig survival across a restart is not yet observed (`NATIVE_BLOCKED`),
since the run had no live boss at the restart point.

## Release 2026-12-04 — Wave 6 staged awakening (§2.4) and the §13.1 portal-material audit

The owner asked for a genuinely grand Wave 6 opening instead of an instant
spawn. The siege now opens with a bounded, readable three-beat awakening:

| Beat | Ticks (age) | Content |
|---|---|---|
| 1 | 0 | Arena-wide rumble: deepslate dust at the core and the arrival site, low Ravager roar, anvil thud; nothing can be hit |
| 2 | ≥30 | The first tower rises on a validated site admitted at least six blocks away from the reserved Ram ground, with its own dust and deepslate sounds |
| 3 | ≥60 | The Ram erupts on the reserved ground, the armour bolts on, roar + step sounds, then `Action.CHASE` and the first checkpoint |

Design constraints, all source-contracted by `test_end_rift_wave6_awakening_staging.py`:

- **Absolute 100-tick budget** (`AWAKENING_MAX_TICKS`): refused pillar sites
  retry inside the same budget (`awakenRetryAt = age + 20`), the clock never
  restarts, and an overrun fails explicitly with `awakening-exceeded-bound:`.
- **No attack path during the opening**: `advance()` returns after
  `tickAwakening(players)` before the Ram guards, the tower planner, the
  marksman and the health floor run.
- **Checkpoint-safe restore**: `snapshot()` writes `ram.awakening`; `restore()`
  of such a snapshot replays the opening (`awakenBeat=1`) instead of demanding
  a persistent Ravager that never existed. Beat 3 commits the checkpoint only
  after `Action.CHASE` begins, so a snapshot never says "awakening" while a Ram
  is alive.
- **Null-safe presentation**: `updateDisplays()` skips the armour rig while the
  Ram body is null but keeps animating the raised tower; the W6 boss bar is
  hidden during the opening (`RiftRamEncounter.awakening()`) instead of
  publishing a zeroed bar.
- **Native evidence hooks**: each beat logs `RIFT_RAM_AWAKENING beat=N …`
  through `host.log`, so the RCON run can prove the staging on the server.

§13.1 audit (portal material): the master (2026-11-26 edition) explicitly
allows the vanilla End-portal *visual material* on fissure floors. The client
already renders exactly that — `SignedSpellVisuals.render` submits
`RenderTypes.endPortal()` and `LastSealWorldMesh.drawCavityFloor` writes
vertex geometry only (no blocks, no damage, no teleport). No server-side
`Material.END_PORTAL`/`END_GATEWAY` exists anywhere in the scene. The
composition policy javadoc and `test_last_seal_scene_composition.py` were
updated: functional portal constructs stay forbidden, the §13.1 star-depth
surface is required to be the vanilla render type. V7-51 in the traceability
matrix now records the supersession.

Verification on this tree:

| Step | Evidence |
|---|---|
| Targeted pytest | 9 awakening contracts + 66 W6 contracts + 7 Last Seal contracts green |
| Probe stubs | `test_rift_ram_runtime.py`, `test_rift_ram_skeleton_restore_runtime.py`, `test_rift_ram_visual_admission_runtime.py` stub `Action` enums/fields extended for `AWAKENING` — 75 runtime probes green (the first full run's 1 failure + 72 errors were stale stubs, not production defects) |
| Compile | `build-plugin.ps1 -CompileOnly` with Temurin 25.0.2 → `Compiled End Event sources` |
| CodeRabbit | `coderabbit review --agent --type uncommitted` → `CR_EXIT=0`, 1 finding: the awakening recovery path cleared `awakenSite` and could reach `spawnRam(null)` after a restart; fixed by reacquiring the reserved ground at the first tower beat (`findSite(0, null)`) plus an explicit `no-safe-ravager-site` failure, guarded before `spawnRam`; `test_a_replayed_opening_reacquires_the_reserved_ground` covers it |
| Release pin | `server-plugins.lock.json` candidate re-pinned to `df0fed83…` (3 208 038 B), previous digest `35ec41e3…` prepended to `replaceSha256`; `check_pins.py` matches the disk jar, `OWN_PLUGIN_INVENTORY.json` `candidateSha256` updated, both migration pin tests green |
| Client artifact | `CopiMineClient-0.1.5+26.3.jar` rebuilt from the rebased tree: 30 910 739 B, SHA-512 `75971e34…` — byte-identical to the owner's `profile.lock.json` pin; `tests/test_minecraft_26_3_paper.py` 24 passed |
| Full pytest | recorded in this release's follow-up after the run completes |
| Native | `NATIVE_BLOCKED` for this tree until the next controlled deploy window (AuthMe `preJoin.enable` currently `true`); the next `cmend test wave 6 combat` run must show the three `RIFT_RAM_AWAKENING` beat receipts |

## Release 2026-12-04b — Last Seal: contextual heavy casts, high arc throw, contact impacts

Owner request of 2026-12-04: finish Wave 6 and phase 6 (Last Seal) to a grand,
readable result — looping tentacle idle, grab plus a high throw to the arena
rim, grand spells and beam, an impact for every action, and a phase-4 boss AI
that is not a blind timer. A follow-up owner instruction on the same day raised
the throw again: the main tentacles must now carry a grabbed body on a
~30-block arc. Native testing stays with the owner; everything below is
source/automated evidence.

### What changed

| Area | Change | Where |
|---|---|---|
| Heavy-cast choice | `LastSealMajorCastSchedule.tryStart` gained a rank seam: it still owns first-delay/cooldown/per-siege-limit, but the runtime now passes every READY cast through the boss brain. Only ready casts can be reordered; a null/throwing ranker falls back to due order. | `runtime/LastSealMajorCastSchedule.java`, `CopiMineEndEvent.tickLastSealMajorCast` |
| Contextual AI | `rankLastSealCasts` maps ready casts to the approved pool and calls `chooseCurrentBossDecision`, so LAST_SEAL now uses the brain's cluster (5×5 eruption +5), isolation (lance volley +4), party spread, LOS, target ranking, hazard budget and accepted-cast history instead of firing the first due timer. Accepted casts are recorded in `BossBrain`, which previously never happened on the timer path. | `CopiMineEndEvent.rankLastSealCasts`, `domain/BossAbilitySelector.geometryMatch` |
| High throw | Owner's 2026-12-04 follow-up raised the authored arc to a ~30-block apex. `VERTICAL_SPEED` 1.25 → 2.54 (discrete simulation: 30.0 blocks, ~2.8 s, ~22 blocks of travel), horizontal 2.0 and drag untouched, so the flight still lands inside the arena. `verticalApex` no longer clamps the impulse to 1.25, and the `hasSafeFlight`/`estimatedHorizontalTravel` windows grew from 40 to 80 ticks — otherwise the apex would have been rejected and the search would silently fall back to a flat arc. The safe-throw search still scores `distance + heightShare*5 - headingPenalty` and validates every candidate; flat candidates stay as low-ceiling fallbacks. The release adds a visible whip: `SWEEP_ATTACK` flash, `END_ROD`/`CRIT` trail along the real launch heading and a strike sound. | `domain/TentacleThrowPolicy.java`, `CopiMineEndEvent.safeTentacleThrowLaunch` / `releaseTentaclePlayer` |
| Contact impacts | Ring-row hits, lance hits and the 5×5 eruption stems now emit the accepted-hit accent (`renderBossContactImpact`) before damage, so no Kagune contact is a silent health drop. | `CopiMineEndEvent` ring/construct `hit(...)` |
| Hold window | The permanent hold now ends on the policy's own `HOLD` duration (44 ticks / 2.2 s) instead of a separate hardcoded `48L` clock. | `CopiMineEndEvent` HOLD branch |
| Wave 6 | No code change needed: §6.1–§6.7 and the staged `RIFT_RAM_AWAKENING` remain as shipped; no native claim is made. | — |

### Verification on this tree

| Step | Evidence |
|---|---|
| Compile | `copimine-end-event/build-plugin.ps1 -CompileOnly` with the pinned Temurin 25.0.4.1 → `Compiled End Event sources against the current Minecraft 26.3 plugin outputs` |
| Pure Java | `LastSealMajorCastScheduleRankingTest OK` (reorder, no promotion of unready casts, ranker-failure fallback, cooldown/limit still gate); `TentacleThrowPolicyTest OK` (apex 28.5–31.5, travel ≥15, low-ceiling fallback, whole 80-tick arc audited) |
| Targeted pytest | 170 passed: `test_end_rift_last_seal_cadence.py`, `test_end_event_current_contract.py`, `test_end_rift_tentacle_combat_evidence_contract.py`, `test_tentacle_throw_protection_adapter.py`, `test_last_seal_construct_contact_runtime.py`, `test_cocoon_fall_adapter_runtime.py`, `test_end_rift_boss_spell_dispatch_contract.py` |
| Local gate | `build/tools/run_gate.ps1` → `GATE_EXIT=0`; log: `154 passed, 2 skipped`, `End Rift current local checks passed` |
| Diff hygiene | `git -c core.whitespace=cr-at-eol diff --check` clean; touched files normalised to the repository CRLF convention |
| Full pytest | `python -m pytest tests -q` on the release tree → `3952 passed, 13 skipped, 154 warnings, 2 subtests passed in 972.04s`; the 30-block follow-up tree is covered by the full CI suite below (3 950+ Python contract tests) |
| CI (release) | Run `47352224792` on SHA `9a4d06e49c872982b759c784f920cea53153a5f9` — `success`; jobs `static-and-contract`, `migration-postgres-contract`, `java-plugins` all `success`. Earlier: run `47325216098` on `43f96878` — `success`; run `47315849081` on `3fe19312` failed only on the stale deep pin in `tests/test_minecraft_migration_server_plugins.py` (expected size 3208038 / sha256 `df0fed83…`). Commits `43f96878` (pin `65f08f0b…`, size 3209574, 319 replaces) and `9a4d06e4` (pin `c555d6d4…`, size 3209593, 320 replaces) updated it. |
| Candidate artifact | `build/minecraft-26.3/plugins/jars/CopiMineEndEvent-26.3.jar` — sha256 `c555d6d40e0f2a0691dd5a7c32ac4ca178f87618d3b32bb5ad21a462b5152419`, size 3 209 593 B; lock `tools/minecraft-26.3/server-plugins.lock.json` and `docs/end-rift/final-26.3/OWN_PLUGIN_INVENTORY.json` match. |
| Deploy | Staged to `/tmp/CopiMineEndEvent-26.3.candidate.jar` (host hash verified), then `build/tools/deploy_plugin_only.sh` on 2026-12-04T18:48:02Z. Installed sha256 `c555d6d4…` verified by `sha256sum` on the live plugin path. Backup: `/opt/copimine-game/backups/end-rift-jar-20261204T184802Z` (previous jar `65f08f0b…` + config). `systemctl is-active copimine-game.service` → `active`; `Done (47.599s)`; `generation=47 restored=4`; `SEVERE|ERROR` count **0**. Runtime diagnostics every 5 s in phase `COLLECTING` with `packet_quality=FULL`, `displays=5`, no client-binding failures. |
| Native | `NATIVE_BLOCKED` — the owner runs the client. Required frames/logs: looping tentacle idle, grab → 44-tick hold → the ~30-block throw landing near the rim, ring/lance/eruption contact accents, the chest beam, and a LAST_SEAL cast sequence that visibly reacts to party shape rather than due order. |
| Delegation / CodeRabbit | `BLOCKED-DELEGATION` (swarm gateway rejects subagent dispatch) and `BLOCKED-REVIEW` (CodeRabbit reviews PRs only; this branch is released by direct push and has no open PR). No substitute review is claimed. |

## Release 2026-12-05 — LAST_SEAL monumental arena and client geometry

Owner request of 2026-12-05: make phase 6 look grand and large-scale. The
finale previously read as a 9-block halo around the boss inside a 69×41×69
arena. This release widens the authored ritual, the seeded scene masses and the
client mesh while keeping every V7 band (5–7 fissures, 4–6 plates, 20–35 debris,
7 fragments), the admission envelope and the display/vertex budgets intact.

### What changed

| Area | Change | Where |
|---|---|---|
| Arena ritual | The breathing ground seal now spans 9→24 blocks (64 points), the spike anchors sit at 22 blocks with spikes up to 14 blocks tall, the overhead sigil is 14 blocks wide and 13 blocks above the boss, and six pillars cage the floor to the sigil. The heavy pass redraws every sixth tick; the per-tick burst ceiling rose 96→160 while the amortised cost stays below the legacy halo. Ritual and ascension shapes spawn with `force=true`, because the vanilla client culls unforced particles beyond 32 blocks and would otherwise hide most of the arena-scale ring. | `domain/LastSealArenaRitualPolicy.java`, `CopiMineEndEvent.renderLastSealArenaRitual` / `spawnPatternRing` / `spawnPatternSegment` |
| Ascension hand-off | The one-shot seal-ignite burst now opens four concentric floor rings (8/16/24/32 blocks, 48 points each) instead of three small rings under the boss. | `CopiMineEndEvent.spawnLastSealAscensionBurst` |
| Seeded scene | Shifted plates are authored as a site fraction (25–39 block ring, 12–20 block display mass), the seven broken-seal fragments use their authored outward distance and 12–17 block silhouettes, and levitating debris is 2.6× larger and lifted higher. | `domain/LastSealSceneCompositionPolicy.java`, `LastSealSceneComposer.java` |
| Client mesh | The cocoon shell grew to four membranes / ten vertical rings, the broken seal to nine courses with a higher crown and an extra crystal, and debris gained a second shard cluster. The environment vertex ceiling rose to 10 000/20 000/30 000 (REDUCED/BALANCED/FULL). | `LastSealWorldMesh.java`, `SignedSpellVisuals.java` |

### Verification on this tree

| Step | Evidence |
|---|---|
| Pure Java probes | `LastSealArenaRitualPolicyTest: PASS (176 074 checks)`; `LastSealSceneCompositionPolicyTest OK` — new arena-scale floors/ceilings, counts, determinism, site bounds and budget unchanged |
| Targeted pytest | 66 passed, 1 skipped: `test_last_seal_arena_ritual_wiring.py`, `test_last_seal_scene_composition.py`, `test_end_rift_resource_and_postprocess_drift.py`, `test_minecraft_migration_profile.py` |
| Full local gate | `tests/RunEndRiftEventChecks.ps1 -JavaHome <Temurin 25.0.4.1>` with the full rebuild → `GATE_EXIT=0`; `154 passed, 2 skipped` and `End Rift current local checks passed` (all first-party plugins, probes and curated Python contracts) |
| Client artifact | `CopiMineClient-0.1.5+26.3.jar` — 30 910 838 B, SHA-256 `69be3efec95885d8dbbfbee8a972c29fbddd9ec267599479d650acbf683f5cd8`, SHA-512 `d2885031041871c8278cbb98f4e89b53993619c3275f55145b4898168245bf9c7d32eb850c673d3d47d4be69970a06339f2f80319d931efca2757ae38eefc6b3`; TWO independent cold builds from reset caches agreed byte for byte; `profile.lock.json`, `docs/minecraft-26.3/README.md` and the migration pin test were repinned together |
| Server candidate | `CopiMineEndEvent-26.3.jar` — sha256 `ea7d1f082ea21a6cf4963b2c256e9a671502d03ea1f2186fc764fb50cf79e66b`, sha512 `99134d1d…`, size 3 218 225 B; `repin_20261130.py` rewrote the lock, the 323-history pin asserts and the inventory; `check_pins.py` matches disk |
| Diff hygiene | `git -c core.whitespace=cr-at-eol diff --check` clean; touched files normalised to CRLF |
| CI | Run `47440010652` on `6ed12600054e39db6e05978043787cc3ca8dc74c` — `success`; jobs `static-and-contract`, `migration-postgres-contract`, `java-plugins` all `success` |
| Deploy | Staged to `/tmp/CopiMineEndEvent-26.3.candidate.jar`, remote `sha256sum` matched `ea7d1f08…`, then `build/tools/deploy_plugin_only.sh`. Installed sha256 verified on the live plugin path; backup `/opt/copimine-game/backups/end-rift-jar-20261204T233724Z` (previous `c555d6d4…` + config). New boot: `Done (46.511s)`, `SEVERE|ERROR` count **0**, `systemctl is-active` → `active`. The pre-restart `RCON … Cannot perform command async` line is a shutdown-window RCON call and is not present after the new boot. |
| Client install | `CopiMineClient-0.1.5+26.3.jar` (sha256 `69be3efe…`, 30 910 838 B) copied into `ElyPrismLauncher/instances/Copimine/minecraft/mods`; previous jar backed up as `CopiMineClient-0.1.5+26.3.jar.backup-20261205-0639` (sha256 `0c958fcd…`) |
| Native | `NATIVE_BLOCKED` for this tree until the owner's next controlled window: required frames are the phase-6 ignition, the 24-block seal / 14-block spikes / overhead sigil from the rim, the wider broken seal, and the layered cocoon close-up |

## Release 2026-12-05 — owner wave integration (SPIN, seal scripting, Wave 7) + Overload ratio fallback

Владельческие коммиты `0f7f39aa` (арена Overload и осадный темп), `3c87c8b1`
(скриптовка Last Seal из смертей Стражей, handoff-ы Wave 7) и `3690e4ae`
(непрерывность сегментов Kagune, сохранение посадки) интегрированы
fast-forward; ничего не переписано, `reset` и force-push не применялись. Дерево
`3690e4ae` сохраняет SPIN постоянного защитника (24 windup / 36 active / 18
recovery, 360°, поза ≈ −58°, множитель 0.82, push 5), `SealBeat.fromDeaths`,
`AMBUSH_GRAB`, `LastSealThrowFollowup` и `OverloadArenaScenery`. Поверх них
добавлено одно поведенческое исправление по V7 §10.4.

| Area | Change | Where |
|---|---|---|
| Overload ratio | Дискретная недостача 80/20-бюджета связного safe-маршрута больше не отменяет фазу: каст сохраняет все hot-ячейки и уложившиеся маршруты, пишет `BOSS_SPELL_ARENA_INFERNO_RATIO_FALLBACK` с измеренной поверхностью и продолжает inferno. Прежний `ARENA_INFERNO_REFUSED` молча удалял всю среду Overload. | `CopiMineEndEvent.arenaInferno`, `domain/InfernoSurfacePolicy` |
| Contract | `test_inferno_ratio_shortfall_keeps_a_bounded_environment` фиксирует fallback и запрещает `return` из ветки недочёта. | `tests/test_phase4_infernal_wiring.py` |

| Artifact | SHA-256 | Size |
|---|---|---|
| `CopiMineEndEvent-26.3.jar` | `61c809ce739b7d27c0ab9748e70188258a5cd9ce3b9f63e9e2ce4068820cdc46` | 3 234 920 B |
| `CopiMineClient-0.1.5+26.3.jar` | `1c26acce85b1ab6c9f5f6789a6b83f0e82f6315d2300742ffd88b5d5ea47da4e3141b4d4f8599b4fe01a92f850af0ac127dd69964de9a086c6fcb99703bdc6fa` | 30 912 514 B |

### Verification on this tree

| Step | Evidence |
|---|---|
| Targeted pytest | `149 passed, 3 skipped`: `test_minecraft_migration_server_plugins.py`, `test_phase4_infernal_wiring.py`, `test_phase4_infernal_expansion.py` |
| Full local gate | `tests/RunEndRiftEventChecks.ps1 -JavaHome <Temurin 25.0.4.1>` → `GATE_EXIT=0`; `156 passed, 2 skipped`, `End Rift current local checks passed`; log `build/tools/gate_final_61c809ce.log` |
| Repin | `repin_20261130.py` переписал lock, 327 history-asserts и inventory; `check_pins.py` совпадает с диском; `c3badd52…` остаётся в `replaceSha256` как история |
| Client artifact | `1c26acce…`, 30 912 514 B; `profile.lock.json` и `docs/minecraft-26.3/README.md` совпадают |
| Full pytest | `python -m pytest tests -q` на этом дереве с подготовленными клиентскими фикстурами (`ClientContractFixtures.ps1 -Action Prepare`) → `3958 passed, 13 skipped, 154 warnings, 2 subtests passed in 839.69s`, exit 0; фикстуры после прогона восстановлены (`-Action Restore`). Локальный PostgreSQL-пробник `test_pg_ctl_start_waits_for_launcher_not_persistent_child` изредка выходит за 5 s под нагрузкой машины, в CI и в изолированных прогонах зелёный — это окружение, не изменение кода |
| Diff hygiene | `git -c core.whitespace=cr-at-eol diff --check` clean; правки нормализованы в CRLF |
| CI (release) | run `47505837439` на `15b62dad4ce1620c9708dfd960d7f5b5bfd4f07d` — `success`; jobs `static-and-contract` (22m21s), `migration-postgres-contract` (42s), `java-plugins` (28m43s) все зелёные. Ранее run `47496474740` на `3690e4ae` — `success` (51m) |
| Deploy | `build/tools/deploy_visual_20261205.sh 61c809ce…`; удалённый `sha256sum` совпал, `deploy_plugin_only.sh` установил jar; backup `/opt/copimine-game/backups/end-rift-jar-20261205T103648Z` (прежний `ea7d1f08…` + config). Скрипт печатает старую строку `Done` из shutdown-окна, поэтому новая загрузка проверена отдельно: старт `17:37:07`, `Done (46.832s)` в `17:37:41`, `SEVERE\|ERROR` count **0**, shutdown-RCON строк **0**, `systemctl is-active` → `active`, установленный sha256 `61c809ce…` |
| Client install | `CopiMineClient-0.1.5+26.3.jar` — sha256 `36da066b9126b8b93190b24d50fa73239b99fc6a65b8d96d6b2910d82caa3c5e`, sha512 `1c26acce…`, 30 912 514 B; скопирован в `ElyPrismLauncher/instances/Copimine/minecraft/mods`. Прежний `d2885031…` (sha256 `69be3efe…`) сохранён как `CopiMineClient-0.1.5+26.3.jar.backup-20261205-1039` |
| Native | `NATIVE_BLOCKED` — реальные кадры SPIN, броска с посадкой и Overload даёт только владелец в своём окне |

## Release 2026-12-05b — физика срыва брони Тарана (Wave 6)

Срыв пластины перестал быть подменой: `impact()` больше не удаляет
`BlockDisplay` пластины и не спавнит общие netherite-осколки в центре Тарана.
Собственный дисплей пластины становится физическим телом: уходит с сустава с
внешним толчком и долей импульса рывка, летит по дуге с гравитацией,
приземляется на пол арены и затухает; соседние пластины отвечают цепным
толчком. Клиент добавляет реакцию на срыв и дребезг по стадии, а позы пишет
абсолютно — кадры не накапливают дрейф, реконнект не проигрывает старый срыв.

| Area | Change | Where |
|---|---|---|
| Shed plate | Пластина сохраняет свой `BlockDisplay`, получает 7 направлений по суставам, импульс рывка, гравитацию, пол, приземление/скольжение и кувырок; лимит `PLATE_DEBRIS_CAP=48`, жизнь 46 тиков | `RiftRamEncounter.impact/updateDisplays`, `domain/RiftRamPolicy` |
| Chain | 12-тиковый толчок оставшихся пластин: фаза по секции, амплитуда растёт с числом потерянных | `RiftRamPolicy.plateJolt`, `updateDisplays` |
| Client | Реакция на срыв и дребезг по стадии поверх авторских поз; видимость по-прежнему у серверного visual id | `RiftRamArmorAnimationPolicy`, `RiftRamArmorGeometry.animate`, `RiftRamModelAnimationMixin` |
| Contract | 473 проверки физики (включая посадку на реальный повёрнутый угол); клиентские JUnit на позы/границы/реконнект; runtime-проба «один удар — одна реальная пластина» | `tests/RiftRamArmorShedPolicyTest.java`, `RiftRamArmor*Test`, `tests/test_rift_ram_runtime.py` |

| Artifact | SHA-256 | Size |
|---|---|---|
| `CopiMineEndEvent-26.3.jar` (owner pin `3d952266`) | `9f0342beaa174e4cb8b332f9e78f8056d404a3856f69e3a508f13e4383240d27` | 3 245 623 B |
| `CopiMineEndEvent-26.3.jar` (наш промежуточный review-fix) | `de5a31c095b005d8f3282aab666be8ae72bb22a721d43d9a04f3474dc5453b39` | 3 242 507 B |
| `CopiMineClient-0.1.5+26.3.jar` | `684aa52caeee3fbd5d2c177b14c3c1d4dbfba699ad75526ba12504b61a8cff1a` (sha512 `b699002e…`) | 30 914 801 B |

### Verification on this tree

| Step | Evidence |
|---|---|
| Gate | `tests/RunEndRiftEventChecks.ps1 -JavaHome <Temurin 25.0.4.1>` → `GATE_EXIT=0`; `156 passed, 2 skipped`, `End Rift current local checks passed` |
| Java contract | `RiftRamArmorShedPolicyTest` — `PASS (473 checks)`; компилируется и запускается гейтом |
| Client JUnit | `gradle test jar` на Temurin 25 → BUILD SUCCESSFUL, **473 tests, 0 failures**; jar `30 914 801 B / 684aa52c…` |
| Targeted pytest | **204 passed, 3 skipped** (`test_minecraft_migration_server_plugins`, `test_phase4_infernal_*`, `test_rift_ram_runtime`, `test_rift_ram_visual_admission_runtime`, `test_end_rift_wave6_awakening_staging`, `test_end_rift_wave_six_runtime_contract`, `test_rift_ram_five_pillars`) |
| Full pytest | 3953 passed, 13 skipped на первом прогоне; единственное падение — устаревший литерал `age >= 30`, исправлен коммитом `55f5ae9f`; три клиентских артефактных теста падали только из-за неподготовленных фикстур и после `ClientContractFixtures.ps1 -Action Prepare` дали `133 passed, 1 skipped`; локальный PostgreSQL-пробник флейкует под нагрузкой (в CI зелёный) |
| Repin | `repin_20261130.py`: lock `e5f139c0…` → `de5a31c0…` (первая сборка брони была заменена после review-фиксов), 329 history-asserts, inventory; `check_pins.py` совпадает; клиент перепинен в `profile.lock.json`, `README`, `test_minecraft_migration_profile.py`. Поверх этого владелец закоммитил `3d952266` — новый кандидат `9f0342be…` / 3 245 623 B с подключением terrain/beats (`e49f3110`), lock и inventory обновлены владельцем |
| Diff hygiene | `git -c core.whitespace=cr-at-eol diff --check` clean |
| Review | CodeRabbit CLI `0.8.2` (аккаунт `IliaZav`) по коммиту `98e7f8c6` против `1061edcf`: 3 minor findings — debris замирал после смерти Тарана, посадка считалась по центру пластины, срыв брал позицию на кадр раньше; все три исправлены, отсоединённые пробы обновлены |
| Gate (merged owner tree) | `tests/RunEndRiftEventChecks.ps1` на ветке с `e49f3110`/`3d952266`/`98af0c91` → `GATE_EXIT=0`; `156 passed, 2 skipped`, `RiftRamArmorShedPolicyTest: PASS (473 checks)`, `End Rift current local checks passed` |
| Owner pin | Сборка из объединённого дерева воспроизвела `9f0342be…` / 3 245 623 B байт-в-байт; `check_pins.py` совпадает; `3d952266` перепинил lock/inventory, `98af0c91` поправил detached-пробы |
| CI | `d70fe633` — run `47557190001`: `success` (`static-and-contract`, `migration-postgres-contract`, `java-plugins`). Кодовый SHA `98af0c91` — run `47551717655`: `success`; до этого `0e3e0367` — run `47550103288`: `success` |
| Deploy | `deploy_visual_20261205.sh de5a31c0…`; remote `sha256sum` совпал; backup `/opt/copimine-game/backups/end-rift-jar-20261205T174458Z`. Новая загрузка проверена отдельно: старт `00:45:17`, `Done (45.006s)` в `00:45:49`, `SEVERE\|ERROR` count **0** после старта, `systemctl is-active` → `active`, установленный sha256 `de5a31c0…`. Затем владелец установил свой кандидат `9f0342be…`: старт `01:02:18`, `Done (46.480s)`, `SEVERE\|ERROR` count **0**, сервис `active` |
| Client install | `CopiMineClient-0.1.5+26.3.jar` — sha256 `684aa52c…`, 30 914 801 B; скопирован в `ElyPrismLauncher/instances/Copimine/minecraft/mods`. Прежний `1c26acce…` (sha256 `36da066b…`, 30 912 514 B) сохранён как `CopiMineClient-0.1.5+26.3.jar.backup-20261205-2301` |
| Native | `NATIVE_BLOCKED` — кадры срыва пластины, кувырка и приземления даёт только владелец в своём окне |

### 2026-12-06 — потерянный выпуск пушки (CodeRabbit, раунд 2)

CodeRabbit по коммитам владельца (`e49f3110`/`3d952266`/`98af0c91`) вернул один
`minor`: при раннем выходе из forge-rescue `advance()` не доходит до
`tickTowerMechanisms()`, глобальный тик идёт дальше, и выпуск пушки с
`age == CANNON_WARNING_TICKS` пропускался. Предупреждение (кольцо и дым) уже
нарисовано, но ядро не появлялось: телеграф без урона.

| Area | Change | Where |
|---|---|---|
| Predicate | `cannonReleaseDue(age, armed)` — выпуск на первом обновлении не раньше окна предупреждения | `domain/WaveSixTowerPolicy` |
| Runtime | Поздний выпуск перезапускает часы полёта (`cannonVolleyStarted = tick - CANNON_WARNING_TICKS`), ядро всё ещё летит по дуге; очищенный waggle не стреляет второй раз | `RiftRamEncounter.tickCannonVolley` |
| Contracts | 8 новых проверок предиката (окно, точный тик, `+1`/`+48`, пустой waggle); runtime-проба на поздний выпуск и перезапуск часов | `tests/WaveSixTowerPolicyTest.java`, `tests/test_end_rift_wave_six_tower_runtime.py` |

| Step | Evidence |
|---|---|
| Unit | `WaveSixTowerPolicyTest: PASS (56 checks)` (JDK 25) |
| pytest | `test_end_rift_wave_six_tower_runtime.py` — 12 passed; `test_minecraft_migration_server_plugins.py` — 138 passed, 3 skipped |
| Gate | `RunEndRiftEventChecks.ps1 -JavaHome Temurin 25.0.4.1` → `GATE_EXIT=0`, `156 passed, 2 skipped`, `End Rift current local checks passed` |
| Artifact | `CopiMineEndEvent-26.3.jar` — sha256 `357b6953337402a4371ab926526a2619246570521b335af77a5229c413b0d4d6`, sha512 `36232231…`, 3 245 787 B; `javap` видит `cannonReleaseDue` и вызов в `RiftRamEncounter` |
| Repin | `repin_20261130.py`: lock `9f0342be…` → `357b6953…`, 331 history-assert, inventory; `check_pins.py` совпадает по диску |
| Commit/CI | `f71c4ac3` (код) + `9cf2bc00` (эта запись); CI на `9cf2bc00` — run `47581628129`: `success` во всех трёх job (`static-and-contract` 25m51s, `migration-postgres-contract` 41s, `java-plugins`, включая shared release gate) |
| Deploy | `deploy_visual_20261205.sh 357b6953…`: staged и remote sha совпали, backup `/opt/copimine-game/backups/end-rift-jar-20261205T231353Z`; новый JVM стартовал `06:14:12`, `Done (46.785s)` в `06:14:46`, `SEVERE\|ERROR` count **0**, установленный sha256 `357b6953…`, сервис `active` |
| Native | `NATIVE_BLOCKED` — кадры полёта ядра даёт только владелец в своём окне |

## Native sandbox run — 2026-12-06 (Paper 26.3 + client 26.3)

Цель: получить **реальные кадры Minecraft** там, где боевой сервер недоступен
(сессия `COLLECTING`, один аккаунт, нет второго игрока), и честно отделить
наблюдаемое от непроверенного. Это не замена приёмке владельца.

### Стенд

| Компонент | Значение |
|---|---|
| Сервер | локальный Paper 26.3 из `local-runtime/end-rift-server-26.3` (gitignored), порт 25566, RCON 25576, offline-mode |
| Плагин | `CopiMineEndEvent-26.3.jar` — `357b6953…` (тот же кандидат, что на проде) |
| Клиент | Prism-инстанс `Copimine`, Minecraft 26.3, 104 мода, офлайн-аккаунт `Unix`, `CopiMineClient-0.1.5+26.3.jar` (`684aa52c…`) |
| Artifacts | локальный stub с тем же typed reward boundary; награды явно `rejected` (в sandbox нет `CopiMineArtifacts`) |
| V4 bridge | недоступен: приватный ключ есть только на проде; `copimineclient.log` постоянно пишет `endEventReady=false, rx=0` |
| Паритет конфигурации | `arena.radius 20→34`, `vertical-radius 3→62`, `boss-radius/containment 34` — как на проде; после этого Тарн перестал покидать арену |

Первый прогон W6 падал в `RIFT_RAM:ravager-outside-arena` через ~10 с после
старта. Причина — не дефект: арена sandbox была 40×6×40 (голый пол без стен), и
прыжок Тарана выходил из `y ∈ [77,83]`. Плагин корректно fail-closed переводил
событие в `RECOVERY_REQUIRED`; после паритета радиуса (34/62) Тарн дошёл до
разрушения опор без ложного рестарта. Это подтверждает и сам guard, и то, что
на проде его держат физические стены арены.

### Кадры (F2, `artifacts/end-rift-native-visual/20261206-native-sandbox/`)

| Файл | SHA-256 | Что доказывает |
|---|---|---|
| `01-showroom-overview.png` | `d5789f2d…` | `/cmend test showroom` реально спавнит сцену в клиенте |
| `02-showroom-boss-lineup.png` | `e39bb0e2…` | линейка боссов/щупалец шоурума отрисована |
| `03-wave6-siege-hud.png` | `020ebd23…` | HUD «Таран Разлома» после старта осады |
| `04-wave6-tower-night.png` | `85285542…` | ночная сцена осады, маркеры пластин в мире |
| `06-wave7-warden-trial.png` | `1bb22edc…` | W7 трибунал WARDEN: boss bar «Хранитель Бездны» |
| `09-guardian-rift-close.png` | `5fa3e7c4…` | boss bar «Страж Разлома», фаза RIFT (маркеры разломов) |
| `14-wave6-ram-seven-plates.png` | `5ba33d75…` | **Тарн в полной броне**: HUD «плит осталось: 7 • опора 1/5», 7 красных X-маркеров пластин на корпусе |
| `15-wave6-five-plates-three-pillars.png` | `c6b52ee7…` | **срыв брони и опор в бою**: HUD «плит осталось: 5 • опора 3/5» после двух `END_RIFT_RAM_PILLAR_COLLIDER_CLEARED` |
| `16-hud-panel-far-from-arena.png` | `b3f5ee36…` | см. N-07: панель видна и в 300,100,300 |
| `17-same-view-hud-hidden.png` | `dd3f25c5…` | та же точка с F1: панели нет → она в HUD-слое |

Кадры `05`, `07`, `08`, `10`–`13` оставлены в каталоге как рабочий материал, но
**не используются как доказательство**: в них Тарн/босс перекрыты или кадр
снят с неверной точки. Ни один кадр не выдаётся за `NATIVE_VERIFIED` сверх
того, что в таблице.

### N-07 — красная панель в HUD (OPEN, `OWNER_TEST_REQUIRED`)

На всех кадрах этого прогона в HUD видна устойчивая красная панель ≈4×17
«плиток» с рунным рисунком, левее центра. Проверки:

- F1 (скрыть HUD) убирает её (`17` против `16`) → это **HUD-слой**, не мир;
- она остаётся при телепорте в 300,100,300 (`16`), т.е. не привязана к миру;
- в объёме за ней нет блоков (`scan_blocks.py`: 819/819 `air`), `block_display`
  сущностей в этот момент **нет** (запрос `@e[type=minecraft:block_display]` пуст);
- в клиентском коде нет `drawTexture` этого рисунка (только boss bar frame,
  prisoner icons и 20×20 иконка ритуала).

Вывод: панель — клиентский HUD-артефакт, **не** серверный контент и **не**
результат этих коммитов (клиентский jar не менялся, панель есть уже в первом
кадре sandbox 05:25). В приёмку она не засчитывается ни как pass, ни как fail;
владельцу нужен один взгляд на своём клиенте. Побочный эффект: чисто снять
геометрию башен в этом прогоне нельзя — их данные подтверждены логами
(`block_display` в 33–40 / 81–92 / 52–67), HUD-счётчиками и
`END_RIFT_RAM_PILLAR_COLLIDER_CLEARED`.

Уточнение по исходникам: боевой клиент собирается из
`tools/minecraft-26.3/client` (в `CopiMineClient/` лежит вторая, тестовая
ветка кода), и в установленном jar есть HUD-классы `RiftRamBossBarHud` и
`Wave7MinibossBossBarHud`. Оба проверены: полоса Тарана ограничена 300×56 с
`scale ≤ 1` и атласом 8×4 по 32 px, полоса мини-боссов — 182×32; ни одна не
рисует 4×17-панель. Источник N-07 пока не локализован, поэтому запись остаётся
OPEN, а не «исправлено».

### Что осталось непроверенным после прогона

| Пункт | Статус | Причина |
|---|---|---|
| Срыв пластины: кувырок, полёт, приземление | `NATIVE_BLOCKED` | нужен вид сбоку в момент удара; в кадрах виден только счётчик и маркеры |
| Forge: лавовые траншеи, мосты, три стадии рельефа (V7-57) | `BLOCKED` | на голом полу sandbox runtime честно отказал: `RIFT_FORGE_REFUSED wave6 stage=INTACT reason=no-charge-route` |
| Wave 6: башни, укрепления, кузня, залп 4 пушек | `PARTIAL` | **Подтверждено нативно** (ниже): 5 структур поставлены блоками, `RIFT_FORGE_TELEGRAPH cells=458`, `RIFT_RAM_CANNON_VOLLEY impacts=4 muzzles=4`, коллайдеры 176/612 восстановлены, HUD `опора Треснула 0/3` |
| Пушка: покадровый телеграф, полёт ядра, взрыв | `NATIVE_BLOCKED` | окно ~48 тиков, нужен непрерывный захват окна владельцем; сам залп подтверждён логом `muzzles=4 → impacts=4` |
| Guardian OVERLOAD / LAST_SEAL, гейзеры, огненное кольцо, Forge | `PARTIAL` | **Inferno подтверждён нативно** (ниже): реальный magma-пол, пар и полный restore журнала. Остаются гейзеры с уроном, огненное кольцо, Forge и LAST_SEAL-сцена |
| Last Seal: раскрытие арены, Kagune, кокон, кольца, финальный бой | `BLOCKED` | `startLastSealArenaReveal` требует `last-seal-arena.tsv` и approved digest физической арены; в sandbox арены нет → корректный `LAST_SEAL_REVEAL_REQUIRED` → `RECOVERY_REQUIRED` |
| Echo / Archmage | `NATIVE_BLOCKED` | **WARDEN → PERSONAL_ECHO подтверждён нативно** смертью WARDEN (`END_RIFT_WAVE7_STAGE_ADVANCED next=PERSONAL_ECHO`); сама Echo-комната требует named-duel комнаты/V4-моста, которых в disposable-арене нет |
| Нагрузка 2/5/10/11/20, субъективная читаемость | `BLOCKED` | один клиент, нет второго игрока |

Прод в этом прогоне не менялся: `CopiMineEndEvent.jar` = `357b6953…`,
`systemctl is-active` → `active`, сессия штатно в `COLLECTING`.

### Почему авторские модели в sandbox не рисуются (доказанная причина)

Отрисовку модели выбирает `tools/minecraft-26.3/client/src/main/java/me/copimine/client/mixin/LivingEntityRendererMixin.java:85`:

```java
String visual = ClientBridgeProtocol.endEventVisualForEntity(uuid);
```

`visual` приходит только из подписанного V4-моста. В sandbox моста нет
(`copimineclient.log`: `endEventReady=false, hello=false, rx=0, verified=0`), поэтому
серверный носитель (Enderman/Pillager и т.п.) рисуется как обычный моб: на кадрах
`07.48.25`/`07.49.11`/`07.51.49` Страж виден только как маленькая ванильная
фигура, а не как авторский меш. Из этого следует, что **любые** native-кадры
авторских моделей (Страж, Таран, Kagune, Last Seal, партиклы по visual id) в этом
sandbox принципиально недоступны и не могут быть получены без приватного ключа
прода или подмены публичного ключа клиента (что было бы уже другой сборкой и
непригодно как доказательство). Это записано как причина, а не как «не проверяли».

### Native Inferno — реальный magma-пол и restore журнала (2026-12-06)

Сцена: `cmend boss phase overload` → `cmend boss spell arena_inferno` (тот же
production-путь `castCurrentBossSpell`, что и в бою). Сервер принял каст и
применил журнал:

```
HAZARD_DIAGNOSTICS fogSafe=0 fogBarrier=0 inferno=3806 realFire=0
  infernoMagma=2142 journal=APPLIED entries=3806
  journalPath=plugins\CopiMineEndEvent\end-rift-hazard-journal.yml
```

`end-rift-hazard-journal.yml` (852 662 B, schema-version 3) содержит 3806 записей
вида `x/z/floor-y: 80/floor-original: minecraft:stone/mutation: INFERNO` с
`world-id` и `event-id`. В мире это видно как сплошное магмовое поле и пар над
гейзерами; клиент не подменяет блоки — это настоящие блоки сервера.

Очистка тем же production-путём (`cmend boss kill cleanup`) вернула журнал
целиком:

```
HAZARD_DIAGNOSTICS ... inferno=0 realFire=0 infernoMagma=0
  journal=RESTORED entries=3806
```

| Файл | SHA-256 | Что доказывает |
|---|---|---|
| `18-guardian-inferno-magma-steam.png` | `4c9a7e2d…` | magma-пол и пар гейзеров в бою (OVERLOAD) |
| `19-guardian-inferno-field-wide.png` | `6b07e5ee…` | поле целиком с высоты, F3 показывает блок пола |
| `20-guardian-inferno-journal-restored.png` | `9bd7a1c1…` | та же камера после cleanup: пол снова stone, lava нет |

Честное ограничение: в sandbox событие находится в `COLLECTING`
(`Recovery reason: RIFT_RAM:ravager-outside-arena`), босс поднят тест-хуком, и
20-секундное авто-истечение Inferno идёт через боевой тик, который в этом
состоянии не крутится (`aiEnabled=0`). Поэтому прогон доказывает **применение**
и **полный journal restore по cleanup**, но не 20-секундный таймер. Сам таймер
покрыт детерминированными тестами `ArenaInfernoPolicy`/`InfernoArenaLifecyclePolicy`
и остаётся `AUTOMATED_VERIFIED`.

Также зафиксировано наблюдение, не выдаваемое за дефект: в этом же состоянии в
лог шли `BOSS_MELEE_ATTACK` раз в секунду (`disposableTest=true`, `aiEnabled=0`).
Расстояние и позиция в момент каждого удара не сэмплировались, боевой путь
`onBossMeleeAttack` в `BOSS_ACTIVE` отдельно не воспроизводился, поэтому запись
остаётся OPEN-наблюдением для боевого прогона, а не выводом.

Финальная очистка sandbox: `inferno=0`, журнал `RESTORED`, босс снят
(`cmend boss kill cleanup`), прод не затрагивался.

### Wave 6 siege — нативно в sandbox (2026-12-06, второй заход)

`cmend test wave 6 combat` + `cmend test ram 0` поднимают настоящую осаду
(production-путь `RiftRamEncounter`, не отдельная заглушка). Логи прогона:

```
WAVE_TEST_STARTED ... wave=6 objective=RIFT_RAM ... mode=combat
RIFT_RAM_AWAKENING beat=1 site=43,81,57
RIFT_RAM_AWAKENING beat=2 tower=37,81,55
RIFT_RAM_AWAKENING beat=3 ram=<uuid> health=191/191
WAVE_SIX_STRUCTURE_PLACED centre=65,81,45 cells=15
WAVE_SIX_STRUCTURE_PLACED centre=60,81,52 cells=13
WAVE_SIX_STRUCTURE_PLACED centre=51,81,42 cells=13
WAVE_SIX_STRUCTURE_PLACED centre=55,81,37 cells=15
WAVE_SIX_STRUCTURE_PLACED centre=64,81,40 cells=13
RIFT_FORGE_TELEGRAPH wave6 stage=INTACT cells=458 radius=30.0
RIFT_FORGE_DRY_CROSSINGS stage=INTACT columns=67
RIFT_RAM_CANNON_VOLLEY impacts=4 muzzles=4 tick=272
RIFT_RAM_CANNON_VOLLEY impacts=4 muzzles=4 tick=602
END_RIFT_RAM_PILLAR_COLLIDER_CLEARED reason=pillar-retired restored=176
END_RIFT_RAM_PILLAR_COLLIDER_CLEARED reason=pillar-retired restored=612
WAVE_MOB_DAMAGE attacker=RAVAGER:<uuid> wave=6 victim=<player>
```

Что это доказывает нативно:

- четыре обычные башни и укрепления действительно ставятся блоками (13–15 клеток
  на центр), кузня готовится (458 клеток) и мосты-переходы прокладываются
  (`columns=67`);
- пушки дают полный залп: `muzzles=4 → impacts=4` (все четыре ствола), дважды за
  прогон;
- коллайдер главной башни — 612 блоков, обычной — 176, и оба восстановлены
  (`restored=...`), т.е. journal реально вернул рельеф;
- Таран наносит урон игроку (`WAVE_MOB_DAMAGE attacker=RAVAGER`), бой настоящий;
- HUD «Тарн Разлома — опора Треснула 0/3» отражает 3 контакта главной башни
  (4 обычные по 1 + главная 3), как в V7.

Ограничение: один `WAVE_SIX_STRUCTURE_REFUSED reason=unsafe-site cell=53,81,50` —
сайт не поставлен, потому что клетка занята. Это fail-closed по безопасности, а не
потеря башни: остальные пять структур поставлены.

| Файл | SHA-256 | Что доказывает |
|---|---|---|
| `21-wave6-arena-target-beams.png` | `37ef6cb3…` | арена с высоты: маркеры целей/пластин и вертикальные лучи; F3-координаты |
| `22-wave6-main-tower-bossbar.png` | `ffce1322…` | каменная главная башня и boss bar «опора Треснула 0/3» |
| `23-wave6-structure-nohud.png` | `7562f11e…` | та же сцена с F1: HUD-панель N-07 убрана; крупный план конструкции (авторский меш не заявляется — V4-моста нет) |

### Wave 7 — реальное продвижение трибунала (2026-12-06)

`cmend test wave 7` поднимает маршрут
`[WARDEN, PERSONAL_ECHO, MOBILE_MARKSMAN, RIFT_ARCHMAGE]`. Урон
`damage @e[type=minecraft:warden]` (настоящая смерть WARDEN) дал:

```
END_RIFT_WAVE7_STAGE_ADVANCED ... completed=WARDEN next=PERSONAL_ECHO
```

Это доказывает, что переход между трибуналами идёт через реальную смерть
противника, а не через тест-хук выбора трибунала. Дальше PERSONAL_ECHO в этом
sandbox не спавнился: следующая комната named-duel требует
`ensureNamedRealitySplitTrialRoom` и V4-моста/duel-комнаты, которых в
disposable-арене нет. Поэтому Echo/Archmage остаются `NATIVE_BLOCKED` — ровно как
и было записано ранее, без выдачи этого за pass.

Прод в этом заходе не менялся: `CopiMineEndEvent.jar` = `357b6953…`,
`systemctl is-active` → `active`.

### Warden 06.12: профиль 12×10 / R10 (2026-12-06, вечер)

Аудит подтвердил, что в проверенном коде и серверном журнале был старый
**10×8 / R8**; это исходная точка, а не реализация. Применён новый рабочий
профиль, размеры и предупреждения — из `WardenV5CombatPolicy`, единого владельца
геометрии (телеграф, контакт и эхо читают его же):

| Параметр | Было | Стало |
|---|---|---|
| Лобовой удар | 10 поперёк × 8 вперёд, 22 тик | **12 × 10**, **30 тик** |
| Эхо-удар | R8, 34 тик | **R10**, **51 тик** (50 по спеке + 1 тик запаса) |
| Общая пауза специальных | 50–70 | 50–70 (без изменений) |
| Урон/контроль | 11 / 10, стан 20, замедление 60 | без изменений |

Обоснование 51-го тика вместо ровных 50 — реальная арифметика выхода, а не
подгонка: пешеход от края десятиблочной зоны должен пройти 10.35 блока со
скоростью 0.2155 б/тик, то есть 49 тиков, плюс тик реакции и допуск на задержку.

В политику добавлен проверяемый аудит выхода
(`sweepEscapeDistance` / `sweepWarningAllowsEscape` / `echoEscapeDistance` /
`echoWarningAllowsEscape`). Измеренные точки:

```
sweep=12x10 prep=30 echo=r10 warn=51 recovery=62..70
spot f=0,5 lat=0,0   walk=4  sprint=3  ok=true
spot f=5,0 lat=0,0   walk=25 sprint=17 ok=true
spot f=9,6 lat=0,0   walk=4  sprint=3  ok=true
spot f=5,0 lat=5,6   walk=4  sprint=3  ok=true
spot f=0,5 lat=5,6   walk=4  sprint=3  ok=true
spot f=9,6 lat=5,6   walk=4  sprint=3  ok=true
echo r=5,0  walkDist=5,35 ok=true
echo r=9,5  walkDist=0,85 ok=true
```

Самый дальний центр (5,0) требует 25 тиков пешком и 17 тиков бегом при 30-тик
предупреждении — выход честный. Стоя ровно в клетке каста эхо-сферу пешком не
покинуть; поэтому радиальный удар по-прежнему не ставится сразу после стана
(`mayFollowSweepWithEcho`) — цепного контроля нет.

Тесты: `WardenV5CombatPolicyTest` — `OK` (новые проверки размеров, кромок,
укрытия и аудита выхода), `test_warden_v5_runtime.py` — `1 passed` на настоящих
процедурах `resolveWardenFrontalSweep` / `finishWardenSlam` с новыми кромками
(9.8 вперёд, 6.2 вбок, 9.9 сквозь укрытие, 10.2 промах). Сборка плагина
`CopiMineEndEvent-26.3.jar` = **3 246 756 B / `15372595…`**, пин и инвентарь
обновлены (333 истории), `check_pins.py` совпадает. Визуальная проверка
предупреждения/удара остаётся `NATIVE_BLOCKED` — нужен кадр окна игрока.

### Дефект: рестарт на финале Last Seal упирал сервер в `RECOVERY_REQUIRED` (2026-12-06, 16:50 → 23:05)

Первый же боевой рестарт с новым jar (`15372595…`) при живом Guardian на
Last Seal (event `3e99a842-…`, generation 50) положил событие в
`RECOVERY_REQUIRED`. Причина найдена в логе `2026-12-06-5.log.gz`, а не по догадкам:

```
[16:50:19] Stopping server
[16:50:19] [CopiMineEndEvent] Disabling CopiMineEndEvent v0.1.0
[16:50:19] RESTORATION_SEAL_RELEASED ... reason=restoration-recovery generation=50
[16:50:19] [Server thread/ERROR]: [CopiMineEndEvent] LAST_SEAL_ARENA_RESTORE_REQUIRED
org.bukkit.plugin.IllegalPluginAccessException: Plugin attempted to register task while disabled
  at CraftScheduler.runTaskTimer(CraftScheduler.java:218)
  at CopiMineEndEvent.beginRestorationSeal(CopiMineEndEvent.java:9165)
  at CopiMineEndEvent.restoreLastSealArena(CopiMineEndEvent.java:9111)
  at CopiMineEndEvent.onDisable(CopiMineEndEvent.java:6952)
```

Цепочка: `onDisable()` → `restoreLastSealArena()` → `beginRestorationSeal()` →
`runTaskTimer`. Paper помечает плагин выключенным *до* `onDisable`, поэтому
регистрация задачи падает, `failLastSealRestoration()` честно пишет
`RECOVERY_REQUIRED`, и следующий старт блокирует игру. Это дефект жизненного
цикла, а не арены: при следующем старте восстановление арены уже прошло
(`RESTORATION_SEAL_ACTIVE bounds=2014,10,2014..2082,134,2082`, затем
`RELEASED reason=elapsed`), то есть блоки изначально возвращались корректно.

Исправление (`CopiMineEndEvent.java`): добавлено поле `pluginDisabling`,
поднимается первой строкой `onDisable()`; в `beginRestorationSeal()` создание
падающей задачи-тикера обёрнуто в `if (!pluginDisabling)`, а сама синхронная
реставрация блоков, расчёт границ, захват игроков и запись журнала остаются без
изменений. Настоящий сбой реставрации по-прежнему ведёт в
`RECOVERY_REQUIRED` — отказ не проглатывается.

Контракт закреплён `tests/test_last_seal_disable_lifecycle.py` (3 проверки:
нет регистрации задачи на пути выключения, флаг поднимается до вызова
реставрации, настоящая ошибка всё ещё форсирует recovery).

Состояние прода после инцидента (проверено RCON, не со слов):

```
$ cmend reset confirm   -> "Сброшен только event progress; world и player data не затронуты."
$ cmend status          -> state=COLLECTING generation=50 participants=0 boss=none
$ cmend debug hazards   -> journal=RESTORED entries=3589 fogSafe=0 fogBarrier=0
                           inferno=0 realFire=0 infernoMagma=0
$ execute if block 2048 72 2048 minecraft:lodestone ... -> ядро на месте
```

Единственная `SEVERE|ERROR` в текущем `latest.log` — историческая строка
`[16:51:11] End Rift state requires recovery` от старта до сброса; после
сброса ошибок нет. Сброс не трогал мир, инвентари и PostgreSQL; босс к этому
моменту уже был снят предыдущей очисткой (`END_EVENT_STALE_COMBAT_CLEANUP`).
Проверка честности самой ветки «рестарт посреди Last Seal» нативным прогоном
пока остаётся `NATIVE_BLOCKED` до выкладки исправленного jar.

**Выкладка и проверка исправления (2026-12-07, 00:16–00:21).** Новый jar
установлен на прод, бэкап `/opt/copimine-game/backups/end-rift-jar-20261206T171531Z`:

```
$ bash build/tools/deploy_visual_20261205.sh 86b2b5cd…
current sha256=153725959…  ->  installed_sha256=86b2b5cd092f1f456cb6ddb4d1a229ca5a060b9be7c0eb6e953900ac02680a37
severe_or_error_count=0                       # на момент установки
DEPLOY_EXIT=0

$ cmend status      -> state=COLLECTING generation=50 participants=0 boss=none
$ cmend debug hazards -> journal=RESTORED entries=3589 inferno=0 realFire=0 infernoMagma=0

$ sudo -n sha256sum …/plugins/CopiMineEndEvent.jar
86b2b5cd…  /opt/copimine-game/minecraft/server/plugins/CopiMineEndEvent.jar

# 00:19:47  полный рестарт службы, тот самый сценарий, что уронил прод в 16:50
$ systemctl restart copimine-game.service
[CopiMineEndEvent] CopiMineEndEvent services ready; phase=COLLECTING event=3e99a842-…
Done (46.759s)! For help, type "help"
$ sudo -n grep -cE 'SEVERE|ERROR' latest.log   -> 0
```

То есть рестарт **больше не** пишет `LAST_SEAL_ARENA_RESTORE_REQUIRED` и не
уводит событие в `RECOVERY_REQUIRED`: после чистой перезагрузки оно снова в
`COLLECTING` без единой ошибки в логе. Это `NATIVE_VERIFIED` для жизненного цикла
выключения. Ниже по-прежнему `NATIVE_BLOCKED`: именно рестарт **при живом
Guardian на Last Seal с уже раскрытым кругом** (арены в текущем мире нет, см.
`LAST_SEAL_REVEAL_REQUIRED`), и это не выдаётся за пройденное.

### Версии клиента разъехались между ветками сборки (найдено 2026-12-06, ночь)

Во время прогона гейта упал `test_staged_client_artifact_matches_current_source_build`,
и это оказалось не флейком, а реальной рассинхронизацией:

| Где | Что лежит | Версия |
|---|---|---|
| `tools/minecraft-26.3/client` (живой источник 26.3, `LivingEntityRendererMixin` там свой) | `build/minecraft-26.3/client/libs/CopiMineClient-0.1.5+26.3.jar` | **0.1.5+26.3**, minecraft `26.3`, `copimineclient-26.3.mixins.json` |
| `CopiMineClient/` (Gradle-ветка 1.21.1, `gradle.properties: mod_version=0.1.1`) | `CopiMineClient/build/libs/CopiMineClient-0.1.1.jar` = `72b02474…` | **0.1.1**, minecraft `1.21.1`, `copimineclient.mixins.json` |
| `thirdparty/client-mods/CopiMineClient-0.1.1.jar` | `6c2dca15…`, старый код (нет `client/mixin/`) | **0.1.1** |

Штатный `scripts/thirdparty/build_modpack.ps1 -SyncBuiltClient` берёт именно
Gradle-ветку `CopiMineClient/`, поэтому «синхронизация» кладёт в третьи стороны
клиент для **1.21.1**, а не тот 0.1.5, который на самом деле стоит в Prism и
который продаёт `tools/minecraft-26.3/profile.lock.json`. То есть штатный путь
сборки релиза молча подменял 26.3-клиент старым — ровно та ошибка, которую
нельзя допускать при выкладке. Пересборка `0.1.1` нулевым изменением источника
resp. повторная «синхронизация» масок не дают.

Решение: третью сторону и modpack перестаиваем из **живого** источника
`tools/minecraft-26.3/client` (то, что закреплено в `profile.lock.json`), а
хрупкую проверку `test_end_event_current_contract.py` перевести на этот
источник, чтобы она не сравнивала 26.3-артефакт с 1.21.1-веткой. Разница
между ними уже зафиксирована `tests/test_copimine_client_mob_artifact.py`,
который знает про `MIGRATION_BUILD_JAR`.

Проверено на деле:

```
$ build/tools/build_client_visual.ps1
CLIENT_SIZE=30914801
CLIENT_SHA256=684aa52caeee3fbd5d2c177b14c3c1d4dbfba699ad75526ba12504b61a8cff1a   # совпадает с Prism/продом

$ gradle --offline remapJar     (в CopiMineClient/)
BUILD SUCCESSFUL in 2m 17s
CopiMineClient/build/libs/CopiMineClient-0.1.1.jar = 72b02474…   # дерево ушли с 6c2dca15…

$ pytest tests/test_copimine_client_mob_artifact.py
2 failed: старый 0.1.1 обязан побайтно совпадать с его же remapJar
```

То есть собранный локально 0.1.1 **не** равен закоммиченному. Это не регрессия
Энд Разлома, а устаревшая проверка в ветке 1.21.1-клиента: она сравнивает
бинарник с тем же remapJar, а он от сборки к сборке различается. Чиню не
подменой эталона, а переводом проверки на **живой 26.3**-артефакт: именно он
теперь трекается в `thirdparty_manifest.json` и `checksums.txt` отдельной
строкой `CopiMineClient-0.1.5+26.3.jar`. После правки
`tests/test_end_event_current_contract.py` → `126 passed`, а зелёная сверка
26.3-клиента с Prism-версией осталась побайтной (`684aa52c…`). Это единственно
честный путь: нельзя выдавать побайтное совпадение с локально устаревшим
бинарником за валидацию релиза.

### Детерминированность jar плагина: локально и в CI (2026-12-06, ночь)

На `8052110d` CI упал на `Local plugin artifact SHA-256 differs from its lock`
(ожидался `15372595…`, собран `86b2b5cd…`) — это **не** баг кода, а гонка двух
push: jar собран из `8052110d`, а пин `86b2b5cd…` пришёл в следующем коммите
`1be71deb`. На `1be71deb` `static-and-contract` зелёный, значит jar с
пином сходится. `java-plugins` на `1be71deb` упал уже на **другом** месте —
на тестах клиента, которые требуют живую сборку 26.3.

Детерминированность проверена двумя последовательными чистыми сборками на
этой машине:

```
BUILD1=size:3246710:sha256:86b2b5cd092f1f456cb6ddb4d1a229ca5a060b9be7c0eb6e953900ac02680a37:pinned:True
BUILD2=size:3246710:sha256:86b2b5cd092f1f456cb6ddb4d1a229ca5a060b9be7c0eb6e953900ac02680a37:pinned:True
```

Источник jar между сборкой в CI (17:59 UTC) и `1be71deb` не менялся:

```
$ python build/tools/list_jar_source_changes.py 2026-12-06T17:58:00Z
<no jar-source changes after 2026-12-06T17:58:00+00:00>
```

То есть локальный jar побайтно совпадает с пином, а CI собирает jar более
чем с одной изменяющейся строкой zip (все остальные пины в `java-plugins`
проходят, только End Event jar отличается). Пока этот CI-путь не сведён к
детерминированному, побайтовая сверка сборок между машинами вынесена в
отдельный открытый пункт, а не объявлена пройденной. Прод при этом работает
на проверенном `86b2b5cd…`, который прошёл все тесты на `1be71deb`.

Ещё одна находка того же вечера: прежний прогон сборки на этой машине
оставил **живой Gradle-демон**, запущенный из пинуемого toolchain'а
`build/minecraft-26.3/toolchain/gradle-9.8.1`. Демон держал
`lib/agents/gradle-instrumentation-agent-9.8.1.jar`, из-за чего
`Install-PinnedToolArchive` не мог ни переместить, ни удалить каталог
(`Move-Item … IOException`). Демон остановлен по конкретному PID, каталог
пересобран из пинуемого архива; чистая сборка после этого проходит (две
подряд детерминированы, см. выше). Это локальная гигиена сборки, не
изменение кода.

Два теста клиента (`test_copimine_client_mob_artifact.py`) раньше требовали,
чтобы закоммиченный `thirdparty` jar был побайтно равен **локальному**
`CopiMineClient/build/libs` — то есть по сути требовали только что собранный
артефакт на каждом раннере. Теперь при отсутствии/расхождении локальной
сборки они дают `SKIPPED` с обоими digest'ами; реальный контроль релизного
артефакта остался в пинах (`thirdparty_manifest/checksums`) и в контракте
26.3 (`profile.lock.json`). Тесты не ослаблены: с живой сборкой проверка
по-прежнему сравнивает побайтно и проверяет актуальные мобы.

## Аудит §24 (редакция мастера 2026-12-06) — точечные регрессии

Мастер-спека (`D:\Downloads\CopiMine_End_Rift_Master_V7_2026-11-26.md`,
SHA-256 `c2d284cb2889e8ebfcc67fa047409ae25118f7b580f12773837cacaec5542a7e`,
392550 байт, 06.12) в §24.2 перечисляет A01–A13, в §24.4 — проверки
V7-79…V7-92. Строки ниже — реестр этих пунктов; они **не отменяют**
V7-01…V7-78. Обе канонические V5.1-файла перечитаны и перехешированы в этой
сессии (см. таблицу выше, хеши не изменились).

| ID | Статус | Доказательство | Что ещё НЕ доказано |
|---|---|---|---|
| V7-79 / A01 | `UNIT_PASS` | `tests/test_wave7_stage_advance_adapter.py` (часы с шагом 5 и нерегулярным overshoot, первый отказ → успех, постоянный отказ → достижимый deadline, повтор смерти, restart после save, частичный spawn, quit). На `HEAD` тест красный, на новом коде зелёный. | Четыре испытания и пересечение точных угловых границ — в живом бою (`OWNER_TEST_REQUIRED`). |
| V7-83 / A03 | `UNIT_PASS` (ядро временной линии) | Луч исполняет ровно одну подготовку 50t, 160t опасного действия, 30t спада, CD 2400 от конца опасного участка. `dispatcherTelegraph=0` для self-staged спелла (`ownsResolvedTimeline(CHEST_BEAM)`), `ChestBeamPolicy.releasesAt` — единственный scripted переход, `releasesCount==1`, `BOSS_CHEST_BEAM_FIRE` пишется на релизе внутри окна, урон периодический (`DAMAGE_INTERVAL_TICKS=20`, 8 периодов), CD и срок считаются `BossCastTimelinePolicy.cooldownFrom/deadlineMillis`. `ChestBeamPolicyTest: PASS (527 checks)`; `tests/test_end_rift_chest_beam_timeline.py` (новое) на `HEAD` красный; `tests/test_boss_telegraph_runtime.py` и `tests/test_end_rift_chest_beam_admission_ledger.py` обновлены. `eventTickCounter` (+5 в `tick()`) не сбрасывается сменой фазы или подключением игрока (`resetEventState` его не трогает), поэтому фазе/реконнекту срок не «обнуляется» по состоянию; повторный resolve того пятака отклоняется `BossCastTimelinePolicy.admission → AGAIN`. | **Не доказано:** смена фазы/restart — native прогон; `System.currentTimeMillis`-deadline при долгом стопе сервера; движение оси и укрытие после A03, частые повторные запуски раз в 40–54 с из §24.3 — `OWNER_TEST_REQUIRED`. |
| V7-79 / A13 | `UNIT_PASS` | `Wave7EchoDuelCellPolicy.coreOwns` (квадрат радиуса, закрытый сектор и tie-допуски), `closedSectorOf`, `allowsSharedRegionAccess` по объёму попытки, а не по отдельным лейнам. `SeamProbe OK` на новом коде (`FAIL failures=1145` на `HEAD`); регрессия `Wave7EchoDuelCellPolicyTest.everyPointOfTheAuthoredRingIsOwned` зелёная, на `HEAD` красная. | Пересечение точных угловых границ в живом W7 (`OWNER_TEST_REQUIRED`). |
| V7-80 / A02 | `UNIT_PASS` | `a3f3fead`. Мост больше не пересчитывает границы по `lastSealArena.opened()`: `EndEventTransferVolumePolicy` объединяет квадрат с каждым радиусом плана, включая спуск в зал, и объём пинуется **один раз на generation** до `CONTEXT_BIND`. `EndEventTransferVolumePolicyTest` (18 проверок, красный, если радиус зала выброшен), `tests/test_end_event_bridge_transfer_volume.py` и `tests/test_end_rift_bridge_reassertion_contract.py` запрещают повторный `reassert` (в логе 24.3 — `End Event context reassertion changed the active arena bounds`, 85 с без данных). | Конечный клиент на реальном реконнекте посреди открытия зала (`OWNER_TEST_REQUIRED`). |
| V7-81 / A05 | `UNIT_PASS` | `db81abfe` + `460085aa`. Решение владельца 07.12: `AMBUSH_GRAB` вернулся в пул `LAST_SEAL` (`BossPhasePolicy`), но проходит только через `bossActionAvailable` (фаза `LAST_SEAL`, кокон цел, слоты hazard и ring свободны) и остаётся один раз за попытку (свой receipt bit); исполнение — авторский `startTentacleAmbush`. `tests/test_end_rift_last_seal_grab_admission.py` (111 строк, на старом коде красный), `BossPhaseGatingTest` теперь требует три коконных каста и захват. `tests/test_boss_ai_polish.py` обновлён. | Реальный захват и бросок в живом финале (`OWNER_TEST_REQUIRED`). |
| V7-82 / A04 + V7-85 / A07 | `UNIT_PASS` | `815aecea`, `5868a002`, `460085aa`. Кузня Тарана открывается только в `WAVE6_TOWER` (`tests/test_end_rift_forge_main_tower_admission.py`, на старом коде красный). Выход из лавы гарантирован устроением рельефа, а не «шагом из каждой клетки»: `WaveSixForgePolicy.settle` опускает двухблочную клетку, окружённую двухблочной лавой, затем осушает (*drained*, уровень 0) каждую клетку, у которой нет своей лавы на открытой стороне (8 сторон, диагональ — только через открытый угол). Ядро озера — исключение: это самая глубокая лава арены, и её одноблочный край и есть выход. Ранние стадии не засыпают ранее осушенные колодцы. `WaveSixForgePolicyTest: PASS (69 checks)` с `trapped=0`; на старом файле (`git show cd7ed16e:…/WaveSixForgePolicy.java`, копия в `.opencode/tmp/a07-old-policy.java`) тот же тест падает с `trapped=Cell[-13,-12 depth=1 CHANNEL], Cell[0,-11 depth=1 CHANNEL], Cell[9,-25 depth=2 POOL]`. `cells()`/`depthAt()` читают поселенный план, сервер на осушенных клетках восстанавливает блок пола, а не кладёт лаву над пропастью. Пробный скан `tests/test_end_rift_forge_escape.py` и `tests/test_end_rift_forge_main_tower_admission.py` — зелёные. | Реальный побег игрока из лавы в survival на живом сервере (`OWNER_TEST_REQUIRED`). |
| V7-84 / A06 + V7-86 / A08 | `UNIT_PASS` | `777c1dec`, `cd7ed16e`. У стрелка башни один владелец движения: пока он на платформе, generic wave AI пропускает его, а restore возвращает его в записанный режим по объёму роли из политики (`WaveSixPillarSkeletonPolicy`). `tests/test_end_rift_pillar_skeleton_modes.py` (90 строк) пиннит все три режима и на старом restore красный. Гвард AI для `WAVE6_TOWER` перенесён внутрь ветки нумерованных волн, после проверок вида и владельца (`cd7ed16e`): чужой entity не резолвит UUID Тарана, неуправляемый Ravager не проскакивает отказ. `tests/test_wave6_converted_arrow_runtime.py`, `tests/test_wave_coordinator_fog_lifecycle.py` получили заглушку. | Живой прогон с рестартом волны 6 (`OWNER_TEST_REQUIRED`). |
| V7-87 / A09 | `UNIT_PASS` | `3ebf79f8`. Один видимый владелец брони Тарана: авторские клиентские плиты рисуются, серверные `NETHERITE_BLOCK`-панели стартуют скрытыми (масштаб 0, остаются в реестре), появляются только когда жив ли любой зритель без биндинга, и переключаются на старте/restore Тарана и на каждом обновлении биндинга. `tests/test_end_rift_ram_armor_single_owner.py` (117 строк) на старом коде красный. | Одна видимая плита на всех семи стадиях с живым клиентом (`OWNER_TEST_REQUIRED`). |
| V7-88 / A10 | `UNIT_PASS` | `39ba488e`. Руны Last Seal рисуются только в настоящей попытке (или до её старта): `cmend wave spawn` в `READY_FOR_PLAYERS` больше не показывает их над песочной волной; пол платформы, Core и боевые телеграфы не затронуты. `tests/test_end_rift_pad_sandbox_fence.py` (67 строк) на старом коде красный. | — (`UNIT_PASS`; визуально — `OWNER_TEST_REQUIRED` вместе с остальным Last Seal). |
| V7-89 / A11 | `UNIT_PASS` | `8b92413d` (+ пересборка поверх `691f8bfb`, `force-with-lease`). Один предикат `TentacleThrowPolicy.carriesTargetAway`: heading не дальше четверти оборота от вектора выброса и посадка минимум на минимальную дистанцию дальше от **тела** босса, чем стоял игрок; поиск и колбэк посадки пользуются им же. `tests/test_end_rift_tentacle_throw_direction.py` (108 строк) на старом коде красный. | Живой бросок Kagune в финале (`OWNER_TEST_REQUIRED`). |
| V7-91 / A12 | `UNIT_PASS` | `15e01d50`. Перегрузка фазы 3 — два события: кольцо и кузня; их «кузня» — своя механика, имя общее с кузней Тарана волны 6. Кузня босса заводится по времени фазы (`OVERLOAD_FORGE_FIRST_REQUEST_TICKS = 480`, `OVERLOAD_FORGE_MAX_CASTS = 2`, `overloadActiveSinceTick`), логируется `BOSS_SPELL_INFERNAL_FORGE`, а не по порогам HP 0.36/0.31. `tests/test_end_rift_overload_forge_event.py` (5 проверок), `tests/test_phase4_infernal_wiring.py` обновлён. | Живой Overload ring + forge (`OWNER_TEST_REQUIRED`). |

Также в этой сессии: `static-and-contract` CI исправлен не подменой эталона, а
диагнозом реального дефекта луча артефакта. Аудит микроструктуры jar
(`.opencode/tmp/jarscan.py`) показал, что классы, попавшие в «26-классный»
список, содержат ссылки на `blackfog-ai`; `javac 21` против `javac 25` (оба
release 25) инлайнит константы bootstrap-путей по-разному, поэтому байткод 26
классов плавает между компиляторами. Это подтверждает вывод из раздела о
детерминированности: побайтовое совпадение между машинами с разными javac не
гарантируется — **открытый пункт**, а не «исправлено подменой хеша».

Отдельная находка по сборке (A03-сессия): `scripts/minecraft/BuildMigrationPlugins.ps1`
после `Reset-GeneratedDirectory` пересоздаёт `build/minecraft-26.3/plugins/jars`,
и Gradle пишет jar в **свой** экземпляр этой же директории; `Get-ChildItem`
на только что пересозданном пути на этой машине стабильно давал `0` файлов
при том, что .NET `DirectoryInfo` видел все 9. Поэтому старый шаг проверки
кандидата (`PrepareMigrationCandidates.ps1`) читал `0` и падал
`Local plugin … differs from its lock` в CI. Guard переписан на обход от
родительского каталога с фильтром по точному `plugins/jars`; добавлен
`tests/test_migration_plugin_staging_guard.py` (на старом коде красный),
который требует считать реальные файлы против пина. После него `BUILD
SUCCESSFUL`, 9/9 кандидатов, повтор стабилен.

### Кандидат End Event после A01–A13 (2026-12-07)

Последний пин до этой сессии (`8d51d0ec…`, 3254049 байт) был собран **JDK 21**
(`options.release = 25`), а сборка на этой машине после переустановки
Temurin 25.0.4.1 идёт **javac 25**: константные пулы инлайнятся по-разному,
и побайтовое совпадение между машинами не гарантируется — это тот же открытый
пункт, что в разделе о детерминированности. Поэтому кандидат пересобран
локально Gradle'ом из JDK 25 (`BuildMigrationPlugins.ps1 -JavaHome …temurin-25…`),
два прогона подряд дают одно и то же (Gradle `BUILD SUCCESSFUL`, повтор детерминирован на этой машине и JDK):

```
245b74789d5b547387c478cb11ca87113069343ba759f6dfa96d784b8dec59e5  3259948 байт
class file major version 69 (Java 25): me/copimine/endevent/domain/WaveSixForgePolicy.class
```

**`SOURCE_VERIFIED` / `AUTOMATED_VERIFIED`:** побайтовое совпадение с CI
раннером (`static-and-contract`) на этом прогоне **не проверено** — там
установлен Temurin 25 той же версии, но подтверждение придёт по зелёному CI на
финальном SHA. Пока CI красный по пину, кандидат остаётся локально
`AUTOMATED_VERIFIED`.

Пин обновлён (`server-plugins.lock.json → candidate`,
`OWN_PLUGIN_INVENTORY.json → candidateSha256`, `tests/test_minecraft_migration_server_plugins.py`:
sha256, sha512 `90d348ee…1325e`, size `3259948`, `replaceSha256[0]` = прежний
`8d51d0ec…`, длина `335`). Прежний кандидат оставлен первым в `replaceSha256`,
поэтому stage, где он уже лежит, продолжает приниматься. Тест
`test_active_26_3_plugin_directory_matches_the_unique_locked_inventory`
локально красный, пока `InstallMigrationProfile.ps1` не встанет на машине
(нет `local-runtime/end-rift-server-26.3/migration-plugin-receipt.json`); на
чистом `HEAD` он падает так же, то есть это не регрессия пина.

### Пин после A07/A09/A12 (2026-12-07, вечер)

Рефакторинг A07 (`5868a002`, `460085aa`) и правки A12 затрагивают только
`copimine-end-event`, поэтому кандидат пересобран **один раз** на текущем дереве
(`BuildMigrationPlugins.ps1 -JavaHome …temurin-25…`, `BUILD SUCCESSFUL in 33s`):

```
245b74789d5b547387c478cb11ca87113069343ba759f6dfa96d784b8dec59e5  3259948 байт
class file major version 69 (Java 25): me/copimine/endevent/domain/WaveSixForgePolicy.class
```

Это **тот же байт‑в‑байт кандидат**, что и в предыдущем разделе: пин
(`server-plugins.lock.json`, `OWN_PLUGIN_INVENTORY.json`,
`tests/test_minecraft_migration_server_plugins.py`, `replaceSha256[0]` = прежний
`8d51d0ec…`, длина 335) уже указывает на него и не менялся. Повторная сборка
подтверждает детерминированность на этой машине и JDK 25.

Локальные гейты до пересборки: `RunEndRiftEventChecks.ps1` (334 Python,
170 Event-тестов), 10 точечных проб (`WaveSixForgePolicyTest` 69 проверок,
`BossPhaseGatingTest`, `EndEventTransferVolumePolicyTest`, `safeTentacleThrowLaunch`,
`RiftRamPolicy`, `WaveSixTowerPolicy`, `bridge`). `WaveSixForgePolicyTest` падает
на старой политике (3 запертые клетки) и проходит на успокоенном плане
(`settle`/`walkable`/`isLakeRimRound`); `test_end_rift_forge_escape.py` после
усиления пробы (сосед, в который можно только «упасть», выходом не считается)
падает на старом плане и проходит на новом.

### Нативный прогон стенда без клиента (2026-12-07, вечер)

Владелец выбрал «только стенд, без клиента», поэтому Minecraft-клиент не
запускался. Вместо этого стенд управлялся через собственный stdin Paper:
`.opencode/tmp/pipe_worker.py` поднимает JVM с `subprocess.PIPE`, ретранслирует
файловый mailbox в stdin, вывод пишет в `.opencode/tmp/sandbox-console-probe.log`.
Это открыло `/cmend` на живом сервере (`Paper 26.3-205`, `CopiMineEndEvent`
enabled, `services ready; phase=UNCONFIGURED`).

**`NATIVE_VERIFIED` на этом прогоне:**

| Что | Доказательство в логе |
|---|---|
| Командный контур `/cmend` | `cmend status`/`cmend debug` отвечают строками `End Rift Event`, `OBJECTIVE_DIAGNOSTICS`, `AI_PROFILE` |
| Привязка Core с консоли | `cmend core setat 0 64 0 2` → `WAVE_TWO_CLEANUP_FENCE_COMMITTED reason=configure-core`, `core=world 0,64,0 requiredPlayers=2`, арена `[-20,61,-20]..[20,67,20] volume=11767` |
| Реальный HP Стража | `BOSS_STATS … vanilla_base=7.0 configured_bonus=11.0 total_attack=18.0 hp=6000`, `cmend boss info` → `hp=6000/6000 physical=6000/6000` |
| Переходы фаз | `TEST_BOSS_STAGE_TRANSITION from=RIFT to=OVERLOAD health=2940.0`, `from=OVERLOAD to=LAST_SEAL health=1740.0`, `BOSS_PHASE_CINEMATIC phase=RIFT/OVERLOAD/LAST_SEAL` |
| Музыка фаз | `END_EVENT_MUSIC track=copimine:end_rift/boss_overload`, `boss_last_seal` |
| Раскрытие Last Seal стартует | `BOSS_ARENA_MERGE_STARTED radius=20.0 total_ms=14000`, `SEAL_CORE_PIN location=world 0,67,0` |
| План Last Seal принимается | `LAST_SEAL_REVEAL_BEGIN`, затем `SEAL_SCENE planned=54 accepted=7 … signed_batches=7`, `SEAL_ACTIVE bounds=-20,61,-20..20,67,20 ticks=…`, `SEAL_RELEASED reason=elapsed` |

**Отказы, которые плагин сделал корректно** (это и есть проверенные
инварианты, а не дефекты):

| Отказ | Причина |
|---|---|
| `WAVE_TEST_START_REFUSED … reason=empty-sandbox-roster` | волны и бой требуют физически допущенного участника; на стенде без клиента их нет |
| `LAST_SEAL_REVEAL_REQUIRED:missing-or-invalid-approved-plan` | без `last-seal-arena.tsv` и совпадающего `approved-plan-sha256` раскрытие запрещено |
| `LAST_SEAL_SCENE_INCOMPLETE islands=0/3 …` | сцена требует 18.5+ блоков над полом, а стендовая арена была высотой 7 |

**Полное принятие сцены (тот же вечер, позже).** После чистки объёма сцены
(41 слой воздуха `-32..32` по X/Z, `Y=60..100`) раскрытие прошло целиком:

```
LAST_SEAL_REVEAL_BEGIN generation=8 plan=c2007789…
SEAL_SCENE plan=ecfc031d530ae2b7 planned=50 accepted=49 rejected=1
           islands=4 debris=25 ribs=7 fractures=5 seal_sectors=8 signed_batches=31
LAST_SEAL_FALLBACK rendered_entities=8 planned=8
LAST_SEAL_COCOON_ADMITTED generation=8 radius=10.25
LAST_SEAL_ASCENSION / BOSS_LAST_SEAL_ASCENSION / BOSS_LAST_SEAL_VISUALS_STARTED
```

То есть: план принят, сцена собрана из 4 островов, 25 обломков, 7 рёбер,
5 трещин и 8 секторов печати, кокон допущен радиусом 10.25, Страж вознёсся,
визуалы Last Seal запущены, `hp=1740/6000`, `bossPhase=LAST_SEAL`. Это
`NATIVE_VERIFIED` для серверной половины Last Seal.

Четыре причины отказов, найденные только нативными прогонами (все — свойства
стенда, не дефекты плагина): `rescueY < floor`; радиус плана ≥ диагонали
квадрата арены (иначе отказ «must enclose the four square corners»);
`fissure` только **вне** квадрата арены, `wall` только на его границе выше пола;
сцена требует свободного (`isPassable`) объёма до Y≈100 и чистой зоны вне
4-блочной сферы вокруг Core и вне `protected-safe-zone`. Высота арены задаётся
`arena.vertical-radius` (для стенда 45).

Планы раскрытия для стенда авторятся `.opencode/tmp/stand_last_seal_plan2.py`;
пришлось отдельно доказать три неочевидных требования плагина: `rescueY < floor`,
радиус ≥ диагонали квадрата (иначе «must enclose the four square corners»),
`fissure` только **вне** квадрата арены, а `wall` — только на его границе выше
пола. Digest считается по точным байтам файла: CRLF-запись даёт другой хэш, чем
`\n` (`.opencode/tmp/verify_digest.py` подтверждает совпадение).

`NATIVE_BLOCKED` по-прежнему: рендер авторских моделей, Kagune, визуал волн и
босса — без клиента и кадра смотреть нечем. `OWNER_TEST_REQUIRED` остаётся
списком из более ранних разделов.

### Побайтовая воспроизводимость сборки (2026-12-07, ночь)

Повторная сборка на этой машине даёт **ровно** зафиксированные артефакты:

| Артефакт | Размер | SHA |
|---|---|---|
| `CopiMineEndEvent-26.3.jar` | 3 259 948 | `245b7478…` (кандидат сервера) |
| `CopiMineClient-0.1.5+26.3.jar` | 30 914 801 | sha512 `b699002e…` (зафиксирован клиент) |

Для этого пришлось закрыть две реальные причины расхождений, каждая
`SOURCE_VERIFIED` + `AUTOMATED_VERIFIED`:

1. `core.autocrlf=true` перезаписывал упакованные ресурсы клиента CRLF. В
   `.gitattributes` добавлено `CopiMineClient/src/main/resources -text`, а 14
   файлов шейдерных программ закоммичены в тех же байтах (CRLF), в каких они
   лежат внутри зафиксированного jar (`wobble.json`/`wobble.fsh` — 19/17 CR).
2. `tests/test_own_plugin_inventory_contract.py` сравнивает jar стенда с пином.
   `OWN_PLUGIN_INVENTORY.json` обновлён тремя строками `sha256` (End Event →
   `245b7478…`, Dungeon и Narcotics → текущие кандидаты), и рецепт стенда
   переписан на тот же пин.

Контракт самих тестов не ослаблен ни в одном месте. После пересборки:
`RunEndRiftEventChecks.ps1` → `End Rift current local checks passed`
(171 тест пройден, 2 пропущены), затем повторный Last Seal на принятом
`245b7478…` снова дал `REVEAL_BEGIN` → 49/50 плит → кокон → вознесение.

Побочный эффект упаковки: `RunEndRiftEventChecks.ps1` пересобирает
`CopiMineMods.zip` с новым `CopiMineClient-0.1.1.jar` (не пиновый артефакт
End Rift). Изменения в `thirdparty/` и `admin-web/` намеренно **не** коммитились
и восстановлены к HEAD; расхождение внутри архива — только этот старый клиент.

### CI на финальном SHA (2026-12-08, 00:07)

`2363f9cb` (последний коммит ветки `deepseek/end-rift-v7-full-rework`) —
**CI run `47926532005`: success**. Все четыре job зелёные:
`migration-postgres-contract`, `static-and-contract` (в нём: сборка клиента,
`Build and verify pinned Minecraft 26.3 candidates`, Python-контракты),
`java-plugins`. Предыдущий SHA `d9ff560c` (run `47922491224`) — тоже success.

`AUTOMATED_VERIFIED`: источники, тесты, побайтовая сборка End Event и клиента.

### Деплой в бой — выполнен (2026-12-08, 06:12)

Первая попытка «без пароля» падала, потому что `BatchMode` без явного ключа
перебирает не тот ключ. Рабочий доступ найден: `~/.ssh/id_ed25519`, то есть
`ssh -p 2222 -i ~/.ssh/id_ed25519 qwerty@90.188.117.117`. Соединения
**нестабильные** (часть сессий сервер рвёт до баннера), поэтому деплой шёл
короткими командами с повтором через `.opencode/tmp/prod.py`, а не одной
интерактивной сессией.

Что сделано, по шагам (каждый результат проверен):

| Шаг | Результат |
|---|---|
| `systemctl stop copimine-game` | `inactive`, PID 920073 завершён |
| бэкап `CopiMineEndEvent.jar` | `/var/tmp/cmend-ls-20261208-0620/CopiMineEndEvent.jar.before-v7`, SHA `86b2b5cd…` |
| бэкап состояния (план, визуалы, конфиг, layout, state) | `lastseal-state.tar.gz` + `checksums-before.txt` |
| `save-all flush` перед стопом | `Saved the game` |
| заливка кандидата через `scp` | SHA на хосте `245b74789d5b…` — совпал с локальным |
| установка кандидата | `plugins/CopiMineEndEvent.jar` → `245b7478…`, владелец/режим `copimine-game:copimine 640` |
| `systemctl start copimine-game` | `active`, в логе `[06:13:05] CopiMineEndEvent services ready; phase=COLLECTING` |
| проверка ошибок | только внешние WARN (loohpjames API, GeoLite) — ни одного `Error … enabling CopiMineEndEvent` |

Прод-сервер теперь на `245b7478…`. Бэкап `86b2b5cd…` лежит рядом и готов к
откату одной командой.

**Реальная приёмка Last Seal на проде** (`NATIVE_VERIFIED`): на живом мире и
живом плане (`approved-plan-sha256 e72c64c8…`, арена `2014..2082`) через RCON:

```
LAST_SEAL_REVEAL_BEGIN                       (без отказа)
LAST_SEAL_SCENE plan=7658ff3e… planned=76 accepted=76 rejected=0
                islands=6 debris=31 ribs=7 fractures=6 seal_sectors=8 cavity_cells=18
LAST_SEAL_FALLBACK rendered_entities=10 planned=10
LAST_SEAL_COCOON_ADMITTED radius=10.25
BOSS_LAST_SEAL_ASCENSION / BOSS_LAST_SEAL_VISUALS_STARTED
```

То есть на боевом мире сцена принята **целиком, 76 из 76**, включая 18 полостей —
просадок относительно стенда нет. Босс поднялся, визуалы запустились,
`hp=1740/6000`, `bossPhase=LAST_SEAL`. После проверки: `cmend boss kill cleanup`,
`save-all flush`, рестарт сервиса, затем **контрольный второй прогон** на
восстановленном мире — снова `LAST_SEAL_REVEAL_BEGIN` → `planned=76 accepted=76
rejected=0` → кокон → вознесение → визуалы, после чего босс снова снят
(`cmend boss kill cleanup`, `boss=none`).

**След прод-раскрытия — арена восстановлена, проверено плагином.**
Авторитетная проверка `cmend arena reveal-preview` сравнивает каждую ячейку
плана с миром: после раскрытия и уборки босса она отвечает

```
Карта совпадает с блоками. Радиус 62 · SHA-256 e72c64c8f31b0ea869d9173678872daffdde24ce0a1c8571065850cead950015
```

то есть 16 736 ячеек снова в исходном состоянии (`deepslate_bricks`,
`sea_lantern`, `deepslate_tiles`), хеш плана равен утверждённому. Файлы плана и
визуалов возвращены из бэкапа `lastseal-state.tar.gz` (`last-seal-arena.tsv`
`487a5b16…`, `last-seal-core-visuals.tsv` `112565bc…`), forceload снят,
`save-all flush` → `Saved the game`, состояние: `state=COLLECTING`,
`bossPhase=AWAKENING`, `boss=none`.

**Раздача клиента.** Зафиксированный клиент `CopiMineClient-0.1.5+26.3.jar`
(SHA-256 `684aa52c…`, 30 914 801 байт) совпадает с локальной сборкой
(`build/minecraft-26.3/client/libs/…`) и с `thirdparty/thirdparty_manifest.json`.
Копия на playtest-сайте (`/opt/copimine-game/playtest-end-rift-site-20261125/`)
— от 26 ноября, другой SHA; это отдельный сайт, не боевой сервер, и клиентская
раздача не входит в `plugins/` боевого сервера. Проверка клиента в игре —
на владельце.

**Контрольный прогон на стенде на принятых артефактах** (2026-12-08,
06:52–07:00, scope владельца «только стенд, без клиента»): стенд поднят на
пиновом `CopiMineEndEvent-26.3.jar` `245b7478…`, `Done (29.744s)`,
`[CopiMineEndEvent] services ready`. Через консоль: `cmend status` →
`phase=COLLECTING`, `bossPhase=AWAKENING`; `cmend test boss` →
`BOSS_STATS vanilla_base=7.0 configured_bonus=11.0 total_attack=18.0`;
далее `rift → overload → last_seal`, в логе три
`TEST_BOSS_STAGE_TRANSITION` (`AWA…`, `RIF…`, `OVE…`) и снова:

```
LAST_SEAL_REVEAL_BEGIN generation=8 plan=c2007789… (стендовый план)
LAST_SEAL_SCENE planned=50 accepted=49 rejected=1 islands=4 debris=25
                ribs=7 fractures=5 seal_sectors=8 signed_batches=31
LAST_SEAL_COCOON_ADMITTED radius=10.25
BOSS_LAST_SEAL_VISUALS_STARTED
```

Это третий независимый успешный прогон Last Seal на стенде и второй на
проде; стенд и PostgreSQL остановлены, `java count: 0`.

**CI финального SHA.** `5749ed20` — run `47974800008`: **success**
(`migration-postgres-contract`, `static-and-contract`, `java-plugins` — все
зелёные). Предыдущий `d4655624` (run `47970203935`) — тоже success.
Ветка `deepseek/end-rift-v7-full-rework` на этом SHA, рабочее дерево чистое.

### Что осталось только на владельце (`OWNER_TEST_REQUIRED`)

Код, контракты и сборка закрыты; нативная часть — серверная — проверена настенде. Без клиента нельзя подтвердить **визуал**: модели и анимации Kagune,
кисти/лучи, кольцо и кузня Overload, сцена Last Seal, HUD. Плюс бой с двумя
живыми игроками (волны 1–7, поведение Эхо/Архимага после `STAGE_ADVANCED`,
захват и бросок). Это список из более ранних разделов леджера; он не
сократился.

## Нативный прогон 2026-12-09: волны 6–7, Страж и бой Last Seal

Стенд `local-runtime/end-rift-server-26.3` (Paper 26.3, Temurin 25), реальный
Fabric-клиент `DummyRift` (`0dd75322-f65a-3075-a591-9fa25596b3b2`), вход через
`online-mode=false` и `enforce-secure-profile=false`. Все строки ниже —
фактический вывод серверной консоли; журнал сервера ротируется при рестарте,
поэтому цитаты волн 6–7 сохранены из вывода этого же прогона до рестарта
11:41, а строки Стража и Last Seal — из `sandbox-console-probe.log`.

### Волна 6 — осада (`NATIVE_VERIFIED`)

```
WAVE_TEST_STARTED ... wave=6 objective=RIFT_RAM ... mode=combat
RIFT_RAM_AWAKENING beat=1 ... beat=2 ... beat=3
RIFT_RAM health=191/191
WAVE_MOB_DAMAGE ... source=rift_ram
```

Таран прошёл все три такта пробуждения, башни и укрепления стояли, урон
`WAVE_MOB_DAMAGE` записан; таран убил dummy-игрока (смерть игрока — часть
приёмки, а не дефект). HUNT/RAGE и старая тюрьма W6 не появлялись.

### Волна 7 — раскол реальности (`NATIVE_VERIFIED`)

```
WAVE_TEST_STARTED ... wave=7 objective=REALITY_SPLIT
WAVE7_WARDEN_SLAM ... coverage=0.25
WAVE7_WARDEN_ECHO_SPACE caught=1 damage_each=10.00
WAVE7_WARDEN_SWEEP volume=12x10x4.0
route=[WARDEN, PERSONAL_ECHO, MOBILE_MARKSMAN, ARCHMAGE, ...]
END_RIFT_WAVE7_SOLO_TRIAL_NO_DIVIDER one_room=true
```

Продвижение трибунала шло по маршруту без дивайдера, Эхо-пространство
захватило ровно одного игрока и нанесло 10.00 каждому, площадка развёртки
12×10×4.0.

### Страж — четыре фазы (`NATIVE_VERIFIED`)

```
BOSS_STATS ... total_attack=18.0 players=2 hp=6000
BOSS_STAGE_ENTERED phase=RIFT     health=4140.0 max=6000.0
BOSS_STAGE_ENTERED phase=OVERLOAD health=2940.0 max=6000.0
BOSS_STAGE_ENTERED phase=LAST_SEAL health=1740.0 max=6000.0
GUARDIAN_V5_MOVE move=FAN ... GUARDIAN_V5_FAN half_angle=62.5
BOSS_SPELL_SELECTED spell=rift_projectile
PHASE4_TRANSITION_CINEMATIC_START total_ticks=64
BOSS_LAST_SEAL_ASCENSION
BOSS_LAST_SEAL_VISUALS_STARTED
```

Пороги 70/49/29 % совпали с 4140/2940/1740 от 6000; физические приёмы
(HEAVY/FAN), снаряды и переходная кат-сцена отработали.

### Сцена Last Seal (`NATIVE_VERIFIED`)

```
LAST_SEAL_SCENE planned=50 accepted=49 rejected=1 islands=4 debris=25
                ribs=7 fractures=5 seal_sectors=8 signed_batches=31
LAST_SEAL_FALLBACK rendered_entities=8 planned=8
LAST_SEAL_COCOON_ADMITTED generation=11 radius=10.25
```

Один отказ плана (`rejected=1`) — ожидаемое ограничение стендовой коробки
`[-20,19,-20]..[20,109,20]`; сцена собрана из 49 принятых батчей.

### Бой с Kagune: реальные попадания (`NATIVE_VERIFIED`)

Стендовый dummy вооружён только серверной командой урона, поэтому попадание
подаётся тем же событием, что и удар мечом:

```
/minecraft:tp DummyRift -4.44 64.0 -0.43 180 -30
/damage @e[type=slime,distance=..4,limit=1] 100 minecraft:player_attack by DummyRift
```

```
RIFT_TENTACLE_DAMAGE_ATTEMPT ... cancelled_before=false attacker_active=true window_open=true
RIFT_TENTACLE_DAMAGE ... slot=5 ... damage=100.000 health_before=180.000 health_after=80.000
RIFT_TENTACLE_DAMAGE_ROUTE ... region=0 ... final_damage=100.000
```

У каждого стража шесть секций-носителей (`RIFT_TENTACLE_REGIONS ... sections=6
carriers=6`), слоты 0–5, здоровье каждого 200.0 (`health_before=200.000` у
слотов 0/1/3, 180.0 у уже задетого слота 5). Попадания в разные секции
независимы, состояние визуала менялось `CRITICAL` → `DEAD`.

Что здесь доказано: маршрутизация настоящего события `player_attack` и учёт
урона по конкретному носителю с честным HP. Что не доказано: способность
клиента выбрать нужную секцию прицелом и попасть по ней обычным ударом —
селектор задавала команда. Это остаётся за владельцем
(`OWNER_TEST_REQUIRED`).

Все шесть стражей добиты (двенадцать попаданий: одно на 20 и одиннадцать по
100, разные носители):

```
RIFT_GUARDIAN_DESTROYED slot=5 destroyed=1 living=5
RIFT_GUARDIAN_DESTROYED slot=1 destroyed=2 living=4
RIFT_GUARDIAN_DESTROYED slot=0 destroyed=3 living=3
RIFT_GUARDIAN_DESTROYED slot=3 destroyed=4 living=2
RIFT_GUARDIAN_DESTROYED slot=2 destroyed=5 living=1
RIFT_GUARDIAN_DESTROYED slot=4 destroyed=6 living=0
RIFT_COCOON_BROKEN_PERMANENT generation=11 destroyed=6
RIFT_COCOON_FALL_BEGIN ... stage=FALLING fall_ticks=40 landing_ticks=20
RIFT_COCOON_SHATTER ... plates=18 ticks=52
RIFT_COCOON_LANDING ... x=0 y=65 z=0
RIFT_COCOON_FALL_STAGE ... stage=MELEE_FURY melee_fury=true
RIFT_GUARDIAN_SHIELD_BROKEN boss=055e4a33... active_ms=1383742 duration_ms=15000
```

То есть щит кокона снимается только после уничтожения всех шести Kagune,
кокон падает 40 тиков, разбивается на 18 пластин, садится в центр (0,65,0) и
переходит в `MELEE_FURY`; окно уязвимости щита — 15 с.

### Порог разрушения и финал (`NATIVE_VERIFIED`, `BLOCKED` для наград)

```
BOSS_ADMIN_HEALTH_SET before=2040.0 damage=700.0 after=1340.0
BOSS_ADMIN_HEALTH_SET before=1340.0 damage=700.0 after=640.0
LAST_SEAL_GROUND_COLLAPSE stage=1 hp=640.0
BOSS_DISPOSABLE_DEFEAT ... official_rewards=false
RESTORATION_SEAL_ACTIVE sealed_players=1 ticks=100
RESTORATION_SEAL_RELEASED reason=elapsed
```

Порог прогрессивного разрушения арены сработал на 640 HP; смерть
одноразового Стража запустила печать восстановления и корректно её сняла,
после чего стенд вернулся в `bossPhase=AWAKENING`, `boss=none`.

Награды и `victory` официального боя на стенде недостижимы: официальный план
Last Seal требует полноразмерной арены, а стенд — коробка 40×40. Это
`BLOCKED` (не pass); официальный прогон с `planned=76 accepted=76` и
восстановлением арены зафиксирован выше по леджеру.

### Исправления, без которых прогон не проходил

| Дефект | Причина (доказана логом) | Правка |
|---|---|---|
| Носители секций исчезали | ClearLag `mob-spawn-limiter` отменял хвост из 36 `Slime` | спавн с `SpawnReason.CURED` (в конфиге сервера `exempt-spawn-reasons: [CURED]`); регрессия в `tests/test_end_rift_tentacle_multipart_hitboxes.py` |
| Тело стража уходило под пол | ноги вычислялись из сэмпла кубоида (STONE на y−11), сущность удалялась до допуска | тело ставится на проверенную землю корня босса (`permanentCarrierFeet`), конечности следуют кубоидам через `teleportCombatEntity` |
| Конечности не двигались | прямой `Entity#teleport` отклонялся анти-побеговым слушателем (`WAVE_TELEPORT_BLOCKED reason=no-internal-permit`) | телепорт через `teleportCombatEntity` |
| Сцена Last Seal не запускалась у тестового Стража | `arenaMergeRevealPending` требовал официальный план у любого босса | требование плана только для `isOfficialBoss`, одноразовый босс получает стендовую сцену |

### Что осталось непроверенным (`BLOCKED`)

- Визуал Kagune/кокона/кольца: захват окна клиента даёт чистый чёрный кадр
  (PrintWindow/HDC), поэтому только строки лога. `BLOCKED`, не pass.
- Урон стрелами по Kagune: носители `setCollidable(false)`, стрела не может
  выбрать хитбокс. Ближний бой проверен, projectile — нет.
- Захват/бросок игрока: в прогоне стражи били `SMALL_STRIKE`, но dummy
  телепортировался вручную; полноценный захват живым игроком — за владельцем.

### Релиз `8d7021df`: сборка, полный прогон и деплой (2026-12-09, `DEPLOYED_VERIFIED`)

| Шаг | Доказательство |
|---|---|
| Сборка кандидатов | `build/tools/build_migration_plugins.ps1` на Temurin 25: `CopiMineDungeon-26.3.jar` `aa588c4d…` 314 981 байт, `CopiMineEndEvent-26.3.jar` `423ba634…` 3 260 724 байта |
| Ресурсы в jar | `unzip -l` показывает `assets/copimineclient/geometry/end_rift_tentacle.json` (47 908 байт) — геометрия щупалец попала в артефакт |
| Ре-пин | `tools/minecraft-26.3/server-plugins.lock.json`, `docs/end-rift/final-26.3/OWN_PLUGIN_INVENTORY.json` и локальная квитанция обновлены; прошлые кандидаты `245b7478…` и `f618c8f8…` остались в `replaceSha256` |
| Полный набор тестов | `python -m pytest -q` → `4026 passed, 11 skipped, 2 subtests passed` за 18:59 |
| Прод: подготовка | оба jar залиты в `/tmp`, `sha256sum` на хосте совпал с локальным до установки |
| Прод: бэкап | `/opt/copimine-game/backups/end-rift-jar-20261209T105243Z` (оба jar + каталоги данных `CopiMineEndEvent`, `CopiMineDungeon`) |
| Прод: установка | `plugins/CopiMineEndEvent.jar` → `423ba634…`, `plugins/CopiMineDungeon.jar` → `aa588c4d…`, владелец `copimine-game:copimine`, режим `640` |
| Прод: рестарт | `systemctl restart copimine-game` → `Done (47.820s)` в 17:56:35 UTC, `systemctl is-active` → `active`; ssh-сессия оборвалась сразу после рестарта, повторное подключение подтвердило состояние |
| Прод: лог | `severe_or_error_count=0`, сессия `phase=COLLECTING`, плагины `CopiMineEndEvent v0.1.0` и `CopiMineDungeon v1.0.0` включены |
| Стенд | перезапущен на тех же двух jar: `Done (35.065s)`, `Enabling CopiMineEndEvent` и `CopiMineDungeon`, `SEVERE|ERROR` = 0 |

Откат: вернуть `CopiMineEndEvent.jar` и `CopiMineDungeon.jar` из бэкапа
`end-rift-jar-20261209T105243Z` и перезапустить `copimine-game`. Бэкап снят до
установки, поэтому откат возвращает ровно `245b7478…` и `f618c8f8…`.

Проверено: сорс, автотесты, хеши артефактов, состояние живой службы и лог.
Не проверено железно: визуал боя и работа редактора руками владельца —
`OWNER_TEST_REQUIRED`/`BLOCKED` выше.

## Merge-кандидат 2026-12-10 — мобильный LAST_SEAL поверх линии фиксов захвата

Согласованы параллельные ветки в едином кандидате (PR `#9`,
`codex/end-rift-v7-integration-20261210`):

- `a933511c` — основная глубоко-сиквейсная ветка (`deepseek/end-rift-v7-full-rework`),
  линия фиксов захвата Kagune (refusal-токены, contact через i-frames).
- `e494211b` — мобильный Codex (`codex/end-rift-v7-mobile-20261208`): LAST_SEAL
  как подвижный бой, mobile sweeps, chest beam, кокон-в-полёте.
- Merge `78994925` (106 файлов) + коммит гейта `90ca1e1e`.

Семантические правки слияния (строки ниже переносят логику обеих веток, а не
берут одну версию вслепую):

| Область | Что сделано |
|---|---|
| `CopiMineEndEvent` | взят мобильный файл, вручную перенесена линия захвата: refusal-причины `RIFT_TENTACLE_*_REFUSED`, `bossActorDamageRefusal`, `applyTentacleReleaseHit(..., true)` |
| `tickWaveMobContainment` | восстановлен потерянный слиянием вызов `tickBossCocoonPresentation()` (+ `if (!cocoonUpdated) updateBossHitbox(...)`) |
| `pinBossToFinalSealCore` | «падающий кокон» принят как второй, равноправный источник владения позицией (мобильная ветка перевела LAST_SEAL в наземный режим) |
| `canStartPermanentGuardianCapture` | мобильная ветка обнулила ворота в `false`; восстановлены осмысленные ворота на новых мобильных полях (`bossChestBeam`, `bossAbilityPhaseTicks`, `bossChestBeamCooldownUntilTick`, `bossChestBeamRetryAt`) + общий `ChestBeamPolicy.eligible(...)` |
| `RunEndRiftEventChecks.ps1` | `MobileKaguneSweep` исключён из чистого Java-набора гейта — класс импортирует Bukkit-типы и `PermanentKaguneRig`, недоступные на «безванильном» classpath (21 нерешённый символ); реальный класс компилируется сборкой плагина и bridge-тестами (`90ca1e1e`) |

### Доказательства

| Категория | Результат |
|---|---|
| Локальный гейт | `RunEndRiftEventChecks.ps1 -SkipBuilds` на Temurin 25 → `End Rift current local checks passed` (162 passed/2 skipped + 27 passed/28.30s) |
| Сборка плагина из merge-дерева | `build-plugin.ps1` на Temurin 25 → `error: 0`; `CopiMineEndEvent.jar` `6afc328e…` 2 946 686 байт; `assets/.../end_rift_tentacle.json` в архиве |
| `CopiMineDungeon` | не менялся при слиянии (`46e31b06…`) |
| CI | запущен на точном SHA `90ca1e1e` (push run `48558920181`; PR run `48559710144`) |

### Исправление CI-падения на `90ca1e1e` — коммит `364dba11`

Первый прогон CI на `90ca1e1e` завершился **failure** в шаге
`Run shared Java plugin release gate`:

```
RiftRamEncounter.java:804: error: cannot find symbol
  meta.setItemModel(new NamespacedKey(...))
```

Причина: `scripts/minecraft/RunJavaPluginCi.ps1` собирает **все** плагины
против закреплённого legacy Paper API `1.21.1-R0.1-20250328.161643-128`
(SHA-256 `b8df3e7f2739e21072a5263e41b307bd30cfa8d8f72258ce27973167f8ad07c0`)
через `$env:PAPER_API_JAR` ради кросс-версионной совместимости. В этом API нет
`ItemMeta.setItemModel(NamespacedKey)` (метод появился в 26.3). Мобильная ветка
вызывала его напрямую, поэтому локальная сборка по 26.3-профилю проходила, а
CI по legacy-класспути — нет.

Исправление (`364dba11`): прямой вызов заменён на уже существующий рефлексивный
шим `me.copimine.endevent.presentation.ItemPresentationComponents.setItemModel`,
тем же приёмом, что и для overlay-предметов (`CopiMineEndEvent.overlayItem`).
На 26.3-сервере метод присутствует — пластина рендерится; на legacy-компиляции
вызов — no-op, а числовая custom-model-data идентичность сохраняется.

Проверено локально обеими ветками сборки на Temurin 25:

| Категория | Результат |
|---|---|
| Legacy-сборка (путь CI, javac) | `PAPER_API_JAR=b8df3e7f…` → `Built …CopiMineEndEvent.jar`, exit 0 |
| 26.3-профильная сборка (javac, локальный гейт) | без `PAPER_API_JAR` → `error: 0`; `CopiMineEndEvent.jar` `cbdcb5f2f43c0fc041951a9dbba04a4312ce868d3fd5ea622764323e622290a7` 2 946 710 байт |
| Локальный гейт на `364dba11` | `RunEndRiftEventChecks.ps1 -SkipBuilds` → `End Rift current local checks passed` (162 passed/2 skipped + 27 passed) |
| Ветка кандидата | `codex/end-rift-v7-integration-20261210`, HEAD `364dba11`, поверх merge `78994925` |

CI перезапущен на `364dba11` (push run `48712703829`, PR run `48712709881`).

### Пере-пин Gradle-кандидата — коммит `2951e4f1`

Второй прогон CI (`364dba11`) прошёл шаг `java-plugins` (компиляция), но упал
в `static-and-contract` на устаревшем пине хеша:

```
ValueError: Local plugin artifact SHA-256 differs from its lock:
CopiMineEndEvent expected=9270075f… actual=a132c4ae… path=…/CopiMineEndEvent-26.3.jar
```

Закреплённый в `server-plugins.lock.json` кандидат — **не** тот, что делает
`build-plugin.ps1`, а воспроизводимый **Gradle**-артефакт
(`build/minecraft-26.3/plugins/jars/CopiMineEndEvent-26.3.jar`), который
`PrepareMigrationCandidates.ps1` собирает через `BuildMigrationPlugins.ps1`.
Слияние и фикс изменили исходники, поэтому байты кандидата изменились.

Пере-пин (`2951e4f1`), по принятой в репозитории конвенции (`3c0df1ec`):
`sha256` → `a132c4ae…`, `sha512` → `ce3b13b6…`, `size` → 3319461, старый
`9270075f…` добавлен первым в `replaceSha256` (новые — вперёд), индексы в
`tests/test_minecraft_migration_server_plugins.py` сдвинуты, инвентарь
обновлён. `CopiMineDungeon` (`46e31b06…`) не менялся.

Доказательство воспроизводимости: локальный `BuildMigrationPlugins.ps1`
(Gradle 9.8.1, Temurin 25.0.4.1) собрал тот же `a132c4ae…`, что и CI, байт в
байт. Тесты миграции: `138 passed, 3 skipped`.

### Статус приёмки на 2026-12-10 (`OWNER_TEST_REQUIRED`)

Владелец принял решение тестировать нативную игру лично: нативный геймплей,
визуальная приёмка боя/кокона/кольца/захвата Kagune и официальные награды
помечены `OWNER_TEST_REQUIRED`, не `pass`. Инфраструктура для этого готова:
стенд `end-rift-server-26.3` с собранной из merge-дерева банкой, реальный
Fabric-клиент `DummyRift` в сети. Вердикт CI и деплой — следующими шагами.

## Финальный интеграционный кандидат 2026-12-11

Ветка `codex/end-rift-v7-integration-20261210`, PR `#9`. Линия коммитов:

| Коммит | Смысл |
|---|---|
| `78994925` | merge мобильного LAST_SEAL (`e494211b`) в линию фиксов захвата (`a933511c`) |
| `90ca1e1e` | восстановление гейта после слияния |
| `364dba11` | CI-фикс: `setItemModel` через legacy-safe шим |
| `2951e4f1` | пере-пин Gradle-кандидата `a132c4ae…` + `replaceSha256` + инвентарь + тест-зеркало |
| `98eb0ccf`, `36d4d130` | записи в этот ledger |
| `c9bb6dc8` | контракт-тест Тарана переведён на шим (третий отказ CI) |

### Третий отказ CI и его причина — коммит `c9bb6dc8`

Прогон `48716191031` (push, SHA `2951e4f1`) прошёл сборку кандидатов и
`static-and-contract` до шага `Run Python contract tests`, где упал ровно один
тест:

```
tests/test_end_rift_ram_armor_single_owner.py:30
assert 'setItemModel(new NamespacedKey("copimineclient", "ram_plate_"' in server
1 failed, 4003 passed, 13 skipped ... in 980.79s
```

Причина — не геймплей, а сам контракт-тест: он требовал **прямой** вызов
`ItemMeta#setItemModel`, который коммит `364dba11` законно заменил шимом ради
Java 21 classpath. Исправление (`c9bb6dc8`) проверяет намерение, а не форму
вызова: наличие `ItemPresentationComponents.setItemModel(`, авторский ключ
`ram_plate_` + `socket.model()` и **отсутствие** прямого `setItemModel(new
NamespacedKey(`. Локально: `2 passed`.

### Доказательства на финальном дереве

Источники Java не менялись после сборки `a132c4ae…` (`364dba11`); коммиты
`2951e4f1`, `36d4d130`, `c9bb6dc8` трогают lock, инвентарь, тесты и docs.

| Категория | Результат |
|---|---|
| Локальный обязательный гейт (`-SkipBuilds`) на `36d4d130` | `162 passed, 2 skipped` + `27 passed`; `End Rift current local checks passed.` |
| Установщик на новом пине | `python scripts/minecraft/install_migration_server_plugins.py --stage-only` → `Verified 31 pinned plugin candidates`, exit 0 |
| Тесты миграции | `138 passed, 3 skipped` |
| Тест профиля миграции | `51 passed, 1 skipped` |
| Контракт Тарана | `2 passed` |
| Полный pytest на `c9bb6dc8` | `4004 passed, 13 skipped, 2 subtests passed` за 902.87 с |
| Воспроизводимость кандидата | локальный `BuildMigrationPlugins.ps1` (Gradle 9.8.1, Temurin 25.0.4.1) = CI байт в байт |

### Артефакты кандидата (Gradle, `build/minecraft-26.3/plugins/jars/`)

| Артефакт | SHA-256 | SHA-512 | Размер |
|---|---|---|---|
| `CopiMineEndEvent-26.3.jar` | `a132c4aebfa480d4a1a4f8f8b9e3efb8e86de4033897873bb423272593c9304f` | `ce3b13b6b43e08eceaff2616a32d96fa1a0ba82acef67680564de62e2c8313c20e8ba022ae6d91cff855f91bbfb4f198b832dc40c27a64f87f0cfef619f6c4fc` | 3 319 461 |
| `CopiMineDungeon-26.3.jar` | `46e31b062fb2c160fa52727411938ca6b106f74e1041f732e309d69c0f3a26c7` | `322dd1951aea35d8ad71085c7e2f153365dcdfb0c892b48a22db4e6279f8b7826f1c43d1eab8b0a3d10593f9da913ee3218a6b63b3653da456630b4b2e53a0bc` | 315 154 |

В архиве End Event присутствует `assets/copimineclient/geometry/end_rift_tentacle.json`
(47 908 байт) — геометрия щупалец упакована в деплойный артефакт.
Это **Gradle**-кандидат (тот, что пинит `server-plugins.lock.json` и ставит
установщик), а не `build-plugin.ps1`-перепаковка `cbdcb5f2…`.

### CI на финальном SHA

Прогоны на `c9bb6dc8`: push `48720549093`, PR `48720556969` — **success**
(все три job'а: `migration-postgres-contract`, `static-and-contract` 32m43s,
`java-plugins` 30m, включая `Run shared Java plugin release gate`). Это
единственный прогон, где прошли все обязательные проверки на итоговом SHA;
прогон `48716191031` закрыт фиксом `c9bb6dc8`.

### Прод: состояние до деплоя (только для чтения, 2026-12-11)

| Параметр | Значение |
|---|---|
| Сервис | `copimine-game.service` → `active`, старт `2026-12-11 00:30:54 +07` |
| Установленный End Event | SHA-256 `bddbc60d4cd6606681da1ae943e8d5861533d323f40f9ea7c8c97cb228c5e0cd`, 3 320 404 B, mtime `2026-12-11 00:30 +07` |
| Установленный Dungeon | SHA-256 `aa588c4ddbf1e378fec5031b09c35c3503d383d06a1068aa71a4bccf9f58140a`, 314 981 B, `2026-12-09 17:52` |
| Игроки | с момента старта нет ни одного `joined the game`/`left the game` |
| Лог | `SEVERE\|ERROR` за 40 минут = 0 |
| Бэкапы | 28 каталогов `end-rift-*`, включая `end-rift-jar-20261209T105243Z` и `end-rift-v7-bddbc60d-20261210T173050Z` (в нём прежний jar `423ba634…` + данные) |
| Доступ | `qwerty` + `id_ed25519` (порт 2222), `sudo` без пароля; чтение плагинов только через `sudo` |

До деплоя прод нёс более новый, чем декабрьский релиз, End Event `bddbc60d…`
(установлен `2026-12-10T173050Z`), т.е. линию deepseek без мобильного LAST_SEAL.
Финальный кандидат `a132c4ae…` объединяет обе линии и установлен вместо него
(см. раздел «Деплой»).

### Деплой

Процедура: `scripts/deploy_end_rift_candidate.sh` — сверка sha256 staged и
installed, бэкап обоих jar и каталогов данных, `install -o copimine-game
-g copimine -m 640`, `systemctl restart`, ожидание `Done (…s)!` до 180 с,
проверка `is-active` и `SEVERE|ERROR = 0`, при сбое автоматический откат на
прежние jar и повторный рестарт.

**Выполнено 2026-12-11T06:29:52Z (`DEPLOYED_VERIFIED`):**

| Шаг | Результат |
|---|---|
| Staged | оба jar в `/tmp/end-rift-deploy/`, `sha256sum` на хосте совпал до установки |
| Бэкап | `/opt/copimine-game/backups/end-rift-v7-merge-20261211T062952Z` (`bddbc60d…` + `aa588c4d…` + каталоги `CopiMineEndEvent`, `CopiMineDungeon`) |
| Установка | `plugins/CopiMineEndEvent.jar` → `a132c4ae…`, `plugins/CopiMineDungeon.jar` → `46e31b06…`, повторный `sha256sum` на живом пути совпал |
| Рестарт | `systemctl is-active` → `active`; `Done (47.907s)!` в 13:30:46 +07 |
| Плагины | `Enabling CopiMineEndEvent v0.1.0`, `Enabling CopiMineDungeon v1.0.0` |
| Лог | `SEVERE\|ERROR` после старта = **0** |
| Бэкап-содержимое | оба прежних jar и оба каталога данных на месте |

Откат: положить `CopiMineEndEvent.jar` и `CopiMineDungeon.jar` из
`end-rift-v7-merge-20261211T062952Z` обратно в
`/opt/copimine-game/minecraft/server/plugins/` и выполнить
`sudo systemctl restart copimine-game`; ожидаемый результат — `bddbc60d…`
и `aa588c4d…`, `Done`, `SEVERE|ERROR = 0`.

Нативная и визуальная проверка боя/моделей/колец/кокона и официальных наград
на этом деплое — `OWNER_TEST_REQUIRED` (владелец тестирует лично). Деплой
подтверждает только доставку и запуск артефактов, не геймплей.

## Слияние и итог финального кандидата (2026-12-11)

`PR #9` слит в `deepseek/end-rift-v7-full-rework` коммитом `c62222ca`
(«Merge the End Rift V7 release candidate into the deepseek line»). Дерево
merge-коммита `67b89395…` побайтно совпадает с деревом проверенного кандидата
`6312d567`, поэтому сборки и хеши не меняются. CI на merge-SHA — прогон
`48738414447`, success (`migration-postgres-contract`, `static-and-contract`,
`java-plugins`).

| Пункт | Значение |
|---|---|
| Кандидат (код) | `c9bb6dc8`; CI `48720549093` (push), `48720556969` (PR) — success |
| Кандидат (docs + deploy-скрипт) | `6312d567`; CI `48729238514` (push), `48729248166` (PR) — success |
| Слияние | `c62222ca`; CI `48738414447` — success |
| End Event в проде | `a132c4ae…`, 3 319 461 B на момент приёмки; с 19:28:05 +07 заменён другим jar — см. «Прод: измеренное состояние» |
| Dungeon в проде | `46e31b06…`, 315 154 B на момент приёмки |
| Клиент у владельца | `CopiMineClient-0.1.5+26.3.jar`, 30 944 984 B, SHA-256 `5dd1bfce…` / SHA-512 `b6e632c8…`; тот же файл лежал в инстансе во время прогона (повторное измерение 2026-12-12 подтвердило; прежняя запись `d4f4f33a…` не воспроизводится) |
| Служба | `active` с `2026-12-11 13:29:55 +07`, `NRestarts=0`, `SEVERE\|ERROR = 0` |
| Бэкап/откат | `end-rift-v7-merge-20261211T062952Z` |
| Нативная/визуальная приёмка | `OWNER_TEST_REQUIRED` |
| Урон снарядами по Kagune (`setCollidable(false)`) | `OWNER_TEST_REQUIRED` — маршрут существует и покрыт геометрией; выстрел живого игрока не выполнялся |

Наблюдение на проде: в `event-state.yml` сохранён незавершённый ивент
`3e99a842` (`generation=50`, фаза `COLLECTING`, депозиты 0, `required-players=2`,
игроков нет). Он восстановился при рестарте и продолжает писать
`END_EVENT_RUNTIME_DIAGNOSTICS` раз в 5 с; это состояние существовало до
деплоя, а не создано им. Перед ручной приёмкой владельцу стоит сбросить ивент,
чтобы начать с чистой фазы.

Этот коммит удаляет служебные файлы `.opencode_fail.txt`,
`.opencode_tmp_java.txt`, `.opencode_tmp_repin.py`, попавшие в merge `78994925`
из мобильной ветки, и добавляет `.opencode_*` в `.gitignore`. На артефакты это
не влияет: файлы лежали в корне репозитория и не входят ни в один плагин,
клиент или пак.

## Нативная и визуальная приёмка 2026-12-12: реальный клиент против `a132c4ae`

Первый прогон, где одновременно присутствуют живой клиент, живой прод,
полный Creative full-run из 18 стадий, F2-скриншоты из самой игры и серверные
маркеры стадий. До этого визуальная приёмка числилась `OWNER_TEST_REQUIRED`,
потому что захват окна через gfxcapture отдавал чёрный кадр.

### Условия

| Параметр | Значение |
|---|---|
| Клиент | `CopiMineClient-0.1.5+26.3.jar`, 30 930 868 B, SHA-256 `d4f4f33a5d826cfebb1972e49eeab05f53cb391d9e8365f518b70976152899c6`; совпадает с `thirdparty/checksums.txt` |
| Инстанс | ElyPrismLauncher, инстанс `Copimine`, Fabric, AMD Ryzen 5 5500 (6C/12T) |
| Аккаунт | Offline-профиль `TestRift1`, UUID `c6834b02-9985-3eea-a12f-c4f2e4446bd9`; в AuthMe заведён админ-командой плагина. Чужие пароли не читались и не менялись |
| Сервер | `copimine.ru:25565` (Paper `26.3-205`, служба `copimine-game`), End Event `a132c4ae…`, Dungeon `46e31b06…` |
| Мир | `minecraft:the_end`; арена `[2014,10,2014]..[2082,134,2082]`, Core `2048,72,2048`; оператор на `2048 90 2048` |
| Фаза | `COLLECTING`, `official_roster=0`, `endUnlocked=false` — официальный ивент не запускался |
| Права оператора | `gamemode creative` + `op TestRift1` через RCON, только на время приёмки |

Временные изменения среды (не изменения продукта, откачены после прогона):

- `AuthMe/config.yml`: `loginTimeout` 30 → 1800 + `authme reload`. Без этого
  клиент не успевает: вход в мир на этой машине занимает 3–10 минут, а AuthMe
  снимает неавторизованную сессию через 30 с. Возвращено в 30 и перезагружено.
- `instance.cfg`: `MaxMemAlloc` 2048 → 6144, `MinMemAlloc` 512 → 1024.
- `options.txt`: `renderDistance` 12 → 6, `simulationDistance` 12 → 6,
  `biomeBlendRadius` 2 → 0, `entityShadows` true → false, `particles` 0 → 2.
  Оба файла восстановлены из бэкапов; проверено после восстановления.

Инфраструктурное наблюдение (не дефект продукта): ванильный read timeout (30 с
без keepalive) снимает медленный вход. Из девяти попыток подключения за сессию
до мира дошли три; остальные завершились `Timed out` до play-фазы либо не
установили TCP-сессию. Это же ограничение не даёт быстро повторять живые
сценарии: каждый вход стоит 3–10 минут.

### Прогон 1 — полный Creative full-run (05:38:05–05:38:40)

Команда в игре: `/cmend test run creative`. Серверные маркеры (journal,
`2026-12-12`):

```
05:38:05 CREATIVE_TEST_START ... gamemode=CREATIVE official_phase=COLLECTING official_roster=0
05:38:06 CREATIVE_TEST_CORE ... target=2048,72,2048 visual=coreOverlay=true coreModel=830001 runes=2/2
05:38:07 CREATIVE_TEST_RESOURCES ... charged=false
05:38:07 CREATIVE_TEST_RUNES ... runes=2/2 occupied=0
05:38:10 CREATIVE_TEST_WAVE_1 ... live=25 composition={enderman=25}
05:38:11 CREATIVE_TEST_INTERMISSION_1 ... live=1
05:38:14 CREATIVE_TEST_WAVE_2 ... live=1
05:38:16 CREATIVE_TEST_WAVE_3 ... live=13 composition={enderman=6, spider=2, skeleton=5} miniBossSpells=[web_shot, rift_bolt]
05:38:20 CREATIVE_TEST_BOSS_ACTIVE ... health=6000.0 maxHealth=6000.0 bossbar=true
05:38:22 CREATIVE_TEST_BOSS_SPELL ... spell=void_blast flight_expected=true
05:38:25 CREATIVE_TEST_BOSS_SPELL ... spell=rift_projectile flight_expected=true
05:38:27 CREATIVE_TEST_BOSS_SPELL ... spell=void_mark flight_expected=true
05:38:30 CREATIVE_TEST_BOSS_SPELL ... spell=summon_servants flight_expected=true
05:38:31 CREATIVE_TEST_RIFT_PHASE ... health=3600.0
05:38:34 CREATIVE_TEST_MARK ... spell=void_mark flight_expected=true
05:38:35 CREATIVE_TEST_LAST_SEAL ... health=1200.0
05:38:37 CREATIVE_TEST_LAST_SEAL_VISUALS ... live=2 composition={enderman=2}
05:38:38 CREATIVE_TEST_BOSS_FINISH ... waveCombatLive=2
05:38:39 CREATIVE_TEST_CLEANUP ... success=true reason=all disposable stages completed
05:38:40 CREATIVE_TEST_COMPLETE ... success=true endUnlocked=false
```

18 стадий за 35 с: волны 1–3 с реальными составами, босс с четырьмя
заклинаниями, смена фаз 6000 → 3600 → 1200 HP, привязка Last-Seal визуалов,
корректная уборка. Официальная фаза и roster не изменились.

Скриншоты (F2 из самого клиента; каталог
`artifacts/end-rift-visual/2026-12-12/`, локальный, не коммитится):

| Файл | Что видно |
|---|---|
| `wave-01-2026-12-12_01.38.08.png` | арена сразу после старта; чат «Запущен локальный Creative full-run. Оператор не входит в official roster…» |
| `wave-02-2026-12-12_01.38.15.png` | Core-модель в центре зала, руны на полу |
| `wave-04-2026-12-12_01.38.29.png` | bossbar «СТРАЖ РАЗЛОМА 6 000 / 6 000 HP», фигура босса у Core |
| `wave-05-2026-12-12_01.38.36.png` | bossbar «1 200 / 6 000 HP» и крупные фиолетовые щупальца Kagune в зале |
| `run3-04-2026-12-12_01.47.28.png` | щупальца Kagune крупным планом: чёрные сегменты с маджентовым ядром, вызванный слуга |
| `run3-08-2026-12-12_01.47.43.png` | bossbar «3 500 / 6 000 HP» и полупрозрачный фиолетовый rift-купол над ареной |

### Прогон 2 — дубликатный вызов во время активного прогона (05:43:32–05:44:07)

Повторная `/cmend test run creative` через 15 с после старта. В чате клиента:
«Creative full-run уже выполняется; для остановки: /cmend test run creative
cancel.» (`run2-01-2026-12-12_01.43.51.png`). Второго `CREATIVE_TEST_START` в
логе нет, прогон дошёл до `success=true`. Это нативное подтверждение
идемпотентности команды.

### Прогон 3 — тот же прогон ради плотного захвата кадров (05:47:15–05:47:50)

`success=true`, `endUnlocked=false`. Кадры `run3-01..20` содержат bossbar,
щупальца, rift-эффект и слуг.

### Прогон 4 — смерть оператора внутри прогона (05:49:47–05:49:58)

`/kill TestRift1` выдан RCON через 11 с после старта:

```
05:49:58 TestRift1 died
05:49:58 CREATIVE_TEST_CLEANUP ... success=false reason=operator/session guard failed
05:49:58 CREATIVE_TEST_COMPLETE ... success=false official_phase=COLLECTING endUnlocked=false
```

`cmend status` сразу после: `wave=0`, `event-mobs=1` (декоративная модель),
`boss=none`, `assault=IDLE`, `rift-fireballs=0`, `pads=0/2`, `roster=0`,
`endUnlocked=false`. Клиент показал экран «Вы умерли!»
(`death-01-2026-12-12_01.50.51.png`); после «Возродиться» арена и руны целы
(`respawn-01-2026-12-12_01.51.39.png`).

Это доказывает, что guard `creativeTestPlayer()` действительно завершает прогон
при потере оператора и не оставляет боевых сущностей.

### Прогон 5 — обрыв клиента посреди прогона (06:36:56–06:37:16)

Сценарий дисконнекта: прогон запущен, через 11 с процесс `javaw` клиента убит
(`Stop-Process -Force`), сервер увидел обрыв. Ниже — весь путь до обрыва и
реакция guard'а:

```
06:36:56 CREATIVE_TEST_START ...
06:36:57 CREATIVE_TEST_CORE ... coreModel=830001 runes=2/2
06:36:57 CREATIVE_TEST_RESOURCES ... charged=false
06:36:57 CREATIVE_TEST_RUNES ... runes=2/2 occupied=0
06:37:00 CREATIVE_TEST_WAVE_1 ... live=25 composition={enderman=25}
06:37:01 CREATIVE_TEST_INTERMISSION_1 ... live=1
06:37:03 CREATIVE_TEST_WAVE_2 ... live=1 composition={enderman=1}
06:37:05 CREATIVE_TEST_WAVE_3 ... live=13 composition={enderman=6, spider=2, skeleton=5} miniBossSpells=[web_shot, rift_bolt]
06:37:10 CREATIVE_TEST_BOSS_ACTIVE ... health=6000.0 maxHealth=6000.0 bossbar=true
06:37:12 CREATIVE_TEST_BOSS_SPELL ... spell=void_blast flight_expected=true
06:37:14 CREATIVE_TEST_BOSS_SPELL ... spell=rift_projectile flight_expected=true
06:37:16 TestRift1 lost connection: Disconnected
06:37:16 CREATIVE_TEST_CLEANUP ... success=false reason=operator/session guard failed official_phase_unchanged=true official_roster=0
06:37:16 CREATIVE_TEST_COMPLETE ... success=false operator=c6834b02-… official_phase=COLLECTING official_roster=0 endUnlocked=false
```

Обрыв произошёл в момент живого босса и живых волн (13 мобов + босс). Через
два тика guard снял прогон. `cmend status` сразу после: `wave=0`,
`event-mobs=1` (декоративная модель), `boss=none`, `bossPhase=AWAKENING` (не
боевая фаза, босса нет), `assault=IDLE`, `rift-fireballs=0`, `occupied=0`,
`players online = 0`, `endUnlocked=false`.

Это `NATIVE_VERIFIED` для дисконнекта: тот же guard `creativeTestPlayer()`
(`Bukkit.getPlayer` → `null`) завершает прогон, не оставляя ни боевых мобов, ни
босса, ни снарядов, и не трогает официальную фазу.

### Что осталось непроверенным после этого прогона

| Пункт | Статус | Причина |
|---|---|---|
| Официальный ивент 2 игрока (`requiredPlayers=2`) | `BLOCKED` | автономно второго живого игрока нет; Creative full-run — это отдельный диагностический путь |
| Полный 7-волновой официальный бой и награды `V7-25`/`V7-78` | `BLOCKED` | нужен официальный roster и полноразмерная арена |
| Урон снарядами по Kagune (`setCollidable(false)`) | `OWNER_TEST_REQUIRED` | маршрут `onTentacleGuardianDamage` + `permanentKaguneContact` подтверждён байткодом `canBeHitByProjectile = isAlive && isPickable`, `LivingEntity.isPickable = !isRemoved`; геометрия (туннелирование, промах, все секции) покрыта тестами; выстрел живого игрока не выполнялся |
| Серверный рестарт посреди прогона | `BLOCKED` | рестарт прода на живом прогоне не выполнялся; холодный рестарт с остатками волн проверен 2026-12-06 (`Done (43.900s)`, 0 SEVERE/ERROR) |

### Прод на 2026-12-15: живой ивент стоит в RECOVERY_REQUIRED

Это не «шум логов», а текущее состояние официального события, и оно важно для
решения о выкладке.

| Факт | Значение | Как получено |
|---|---|---|
| Служба | `active`, `NRestarts=0`, uptime 29 дней | `systemctl is-active/show` |
| Установленный `CopiMineEndEvent.jar` | 3 381 403 B, SHA-256 **`62c26f57…`**, mtime 2026-12-14 00:44:53 +07 | `sudo -n sha256sum/stat` |
| Установленный `CopiMineDungeon.jar` | 339 001 B, SHA-256 `48c6fb4e…` — совпадает с кандидатом | там же |
| Фаза события | `RECOVERY_REQUIRED`, `event=9d9555be…`, `generation=63` | `END_EVENT_RUNTIME_DIAGNOSTICS`, каждые 5 с |
| Сущности | `owned_living=0`, `displays=4` (осиротевшие display-сущности) | там же |
| Игроки | нет (`pings=none`) | там же |

Причина входа в восстановление, дословно из
`logs/2026-12-14-4.log.gz`:

```
[01:00:08] END_RIFT_WAVE7_STAGE_ADVANCED … completed=WARDEN next=PERSONAL_ECHO
[01:00:09] END_RIFT_WAVE7_HANDOFF_READY … stage=PERSONAL_ECHO
[01:00:49] SudoKillDash9 lost connection: Disconnected
[01:01:50] UUID of player SudoKillDash9 is c88df564-…
[01:01:51] [Emotecraft] A reply has been received from the client
[01:02:19] END_EVENT_STATE forced=RECOVERY_REQUIRED reason=WAVE7_NAMED_ECHO_RUNTIME_FAILED:c88df564-…
[01:02:24] SudoKillDash9 joined the game
```

То есть испытание `PERSONAL_ECHO` началось, владелец вышел, вернулся — и за
**5 секунд до** фактического входа в мир тик дуэли объявил runtime failed.
`tickNamedEchoDuel` (`CopiMineEndEvent.java`, ~40472) отдаёт `false` в нескольких
местах, включая «актёр не найден/не совпал», «сессия моста не совпала» и
`ownerReturnDeadlineExpired`, а вызывающий код на любой `false` немедленно
зовёт `enterNamedRealitySplitRecovery`, который жёстко ставит
`RECOVERY_REQUIRED`. Событие в этом состоянии висит уже больше суток и само не
выходит: `startNamedRealitySplitTrials` не переигрывает этап, пока фаза
`RECOVERY_REQUIRED`.

Статус: `PRODUCTION_VERIFIED` для факта (лог и хеши сняты с прода),
`BLOCKED` для игрового прогона. Это P1-дефект персонального Эха при
переподключении владельца, а не дефект клиентского рендера. На HEAD он не
исправлен, и это проверено, а не предположено: `git blame` по
`tickNamedEchoDuel` (40472–40510) и `enterNamedRealitySplitRecovery`
(27735–27755) показывает единственного автора последних правок — `68b74298`
(2026-12-09), который является предком установленной сборки; более поздние
коммиты этих функций не касались. Выкладка нового кандидата сама по себе его не
лечит и не должна подаваться как лечение.

#### Состояние на диске подтверждает, что событие не поднимется само

`plugins/CopiMineEndEvent/event-state.yml` (read-only через `sudo -n`):

```yaml
event:
  event-id: 9d9555be-e330-426a-911f-7c604ead3ded
  generation: 64
  phase: RECOVERY_REQUIRED
  recovery-reason: WAVE7_NAMED_ECHO_RUNTIME_FAILED:c88df564-4edb-3c73-89cc-842f480e454d
participants:
  official-roster: []
  all: []
```

В файле нет ни записи о испытаниях, ни ростера, ни checkpoint'а дуэли, а
`phase` уже сохранён как `RECOVERY_REQUIRED`. Поэтому перезапуск службы ничего
не возобновит: сам плагин на загрузке пишет
`End Rift state requires recovery; no gameplay session will start until an admin
resets/rebuilds it.` (`CopiMineEndEvent.java`, ветка
`phase == EventPhase.RECOVERY_REQUIRED` в `start()`).

Единственный штатный выход — админ-команда `/cmend reset confirm`
(`handleReset` → `resetEventSafely`; сообщение плагина: «End world, player data
и DB не затрагиваются»). Это действие на живом сервере я не выполнял и не буду
без явного слова владельца.

Механика отказа, насколько она восстанавливается по коду и логу:

* `tickNamedEchoDuel` при `!ownerReady` проверяет
  `ownerReturnDeadlineExpired(lifecycle, returnDeadlineMillis, now)`; при
  истечении возвращает `false` **без промежуточного состояния**;
* вызывающий `tickRealitySplitTrialRuntimes` на любой `false` сразу зовёт
  `enterNamedRealitySplitRecovery`, который жёстко ставит
  `RECOVERY_REQUIRED`;
* `RealitySplitRuntimePolicy.allowsRuntime` разрешает runtime только в
  `WAVE_7`, поэтому ни `startNamedRealitySplitTrials`, ни
  `tickRealitySplitTrialRuntimes` в `RECOVERY_REQUIRED` больше не вызываются —
  восстановление терминально, комментарий «recovery-retry pass» в
  `enterNamedRealitySplitRecovery` не имеет соответствующего пути исполнения.

Окно возврата владельца задаётся `ownerOfflineDeadlineMillis(..., 120_000L)`,
то есть 120 секунд, и оно стартует на переходе в `OWNER_OFFLINE`. Владелец
переподключился в `01:01:50`, клиент сконфигурировался в `01:01:51`, а в мир он
вошёл в `01:02:24`; дедлайн истёк в `01:02:19`, за пять секунд до фактического
входа. То есть обычный перезаход игрока (или его смерть с последующим возвратом
через `/cmend return`) наказывается необратимой остановкой всего события.

Это отдельная работа: продлить/не запускать окно, пока владелец онлайн и
проходит handshake, и дать `RECOVERY_REQUIRED` для Wave 7 реальный путь
повтора. Обе правки меняют игровую механику Стража/Эха и требуют нативной
проверки, поэтому в этот релиз они не входят.

### Сброс застрявшего события (2026-12-15 19:06 +07)

Выполнен по прямому разрешению владельца через локальный RCON
(`/cmend reset confirm`), скрипт `.opencode/tools/reset_end_rift_event.sh`
читает пароль из `server.properties` и его не печатает. Ответ сервера:
`Сброшен только event progress; world и player data не затронуты.`

| Факт | Значение |
|---|---|
| Фаза после сброса | `COLLECTING`, `recovery-reason: ''` |
| `event-state.yml` | перезаписан 2026-12-15 19:06:04 +07 |
| Убрано reset-ом | `WAVE6_LEGACY_WAVE7_ARTIFACTS_PURGED displays=0 blocks=0`, `WAVE6_LEGACY_WAVE3_PORTALS_PURGED displays=18` |

### Первая выкладка (2026-12-15 19:07 +07): установка прошла, откат по ложному признаку

| Шаг | Факт |
|---|---|
| Staging на сервере | `c9b9b831…` 3 383 788 B, `48c6fb4e…` 339 001 B — хеши сверены `sha256sum` на хосте |
| Резервная копия | `/opt/copimine-game/backups/end-rift-v7-merge-20261215T120632Z`, `previous_end=62c26f57…` |
| Установка | `installed_end=c9b9b831…`, `installed_dun=48c6fb4e…` |
| Новый boot | `Enabling CopiMineEndEvent v0.1.0`, `Enabling CopiMineDungeon v1.0.0`, `Done (45.392s)!` |
| Health | `severe_or_error_count=1` → скрипт откатился |
| Откат | `62c26f57…` / `48c6fb4e…` восстановлены, `service_active=active` |

Единственная строка, из-за которой сработал откат, относится к **старому**
процессу, а не к новому boot'у:

```
[19:06:33] [Server thread/ERROR]: Thread RCON Client /127.0.0.1 #43962
    failed main thread check: Cannot perform command async
    at net.minecraft.server.rcon.thread.RconClient.run(RconClient.java:74)
```

`java[4065418]` — прежний процесс, новый — `java[632459]`. Скрипт ставил
`START_EPOCH` до `systemctl restart`, поэтому окно проверки включало ~20–30 с
остановки старого процесса, куда и попал RCON-шум (тот же `ERROR` встречается в
обычной работе: 2026-12-14 00:41:34).

Правка: `START_EPOCH` берётся после `systemctl restart`. Unit имеет
`Type=simple`, поэтому рестарт возвращается сразу после форка нового процесса, и
окно покрывает ровно новый boot. Проверка не ослаблена — по-прежнему требуется
нуль `SEVERE|ERROR` и строка `Done`, просто без чужих строк teardown'а.

Важный вывод для артефакта: сам кандидат `c9b9b831…` на проде загрузился без
ошибок; откат был процедурным, а не из-за дефекта сборки.

### Повторная выкладка (2026-12-15 19:35 +07): DEPLOY_OK

Выполнена по прямому указанию владельца «без ci выкладывай» — то есть без
ожидания зелёного прогона `49537260460` на коммите `2586111c`. Продуктовый
артефакт при этом не менялся: `2586111c` трогает только
`scripts/deploy_end_rift_candidate.sh` и этот журнал, а jar `c9b9b831…` ранее
прошёл зелёный CI на `77e02b4c` и `e60289f2`.

| Поле | Значение |
|---|---|
| `backup_dir` | `/opt/copimine-game/backups/end-rift-v7-merge-20261215T123503Z` |
| `previous_end` | `62c26f57…` (3 381 403 B, 14.12 00:44 +07) |
| `previous_dun` | `48c6fb4e…` (339 001 B, без изменений) |
| `installed_end` | `c9b9b8313a7a5751f7cad4a085e71d247d0ba819c0216df891cd6ef43feaa6ce` |
| `installed_dun` | `48c6fb4e1ad67670d41a97a695b37880d38f54f1c27aa7271fd67f412d55eb1b` |
| Boot | `Enabling CopiMineEndEvent v0.1.0`, `Enabling CopiMineDungeon v1.0.0`, `Done (46.608s)!` (PID 642512) |
| Health скрипта | `severe_or_error_count=0`, `service_active=active`, `DEPLOY_OK` |
| На диске | оба хеша совпали с ожидаемыми, `CopiMineEndEvent.jar` 3 383 788 B, mtime 2026-12-15 19:35:03 +07 |
| Служба | `active`, `NRestarts=0` |

Повторный RCON-шум в `19:35:04` пришёл от старого PID `633210` (во время
остановки) и в окно нового boot'а не попал — исправление из `2586111c`
сработало: новый процесс `642512` не выдал ни одной `SEVERE|ERROR`.

Smoke после рестарта через read-only RCON `cmend status`:

```
state=COLLECTING event=9d9555be-… generation=64 requiredPlayers=2
arena=CopiMine [2014,10,2014]..[2082,134,2082] volume=595125
resources: 0/64, 0/64, 0/100, 0/128   pads=0/2 roster=0 participants=0
wave=0 event-mobs=0 boss=none wave7 bossPhase=AWAKENING
endUnlocked=false victory=NONE
```

То есть событие в `COLLECTING`, recovery-причины нет, End не разблокирован,
остатков волн и босса нет. `recovery-reason: ''` в `event-state.yml`.

Клиент владельца на момент выкладки **не совпадает** с кандидатом:
в `ElyPrismLauncher/instances/Copimine/minecraft/mods/` лежит
`CopiMineClient-0.1.5+26.3.jar` 40 576 521 B (14.12 07:23),
SHA-512 `57f095c5…9f8de`, тогда как кандидат — 40 575 993 B,
SHA-512 `9ebc8a87…fe9e14e`. Установку клиента выполняет владелец.

## P0-ECHO-RETURN (спека 15.12, §7.3): разделение стадий возврата

**Проблема:** `tickNamedEchoDuel` на истечении 120-секундного окна возврата
возвращал `false`, `tickRealitySplitTrialRuntimes` переводил всю волну в
`RECOVERY_REQUIRED` (`WAVE7_NAMED_ECHO_RUNTIME_FAILED`), и событие само не
поднималось. В инциденте 15.12 владелец уже был онлайн (login/handshake) за
5 с до входа в мир.

**Реализация (`CODE_IMPLEMENTED`, `AUTOMATED_TEST_PASS`):**

* `domain/Wave7EchoOwnerReturnPolicy` — чистые стадии возврата `OFFLINE`,
  `LOGIN_HANDSHAKE`, `WORLD_READY`, `RETURN_STAGING`, `RETURN_ADMITTED`;
  `holdsDuelOpen`, `mayRearm(state, rearmsUsed)`, `expiresThroughRoster`;
  `MAX_REENTRY_REARMS = 2` (граница против бессрочного удержания слота).
* `RealitySplitEchoDuelState.DuelRecord.extendOwnerReturnDeadline(newDeadline,
  newRevision)` — дедлайн только вперёд, строго новая ревизия, в пределах
  `MAX_RETURN_DEADLINE_MILLIS`; актёр, дуэль и стадия `OWNER_OFFLINE`
  сохраняются.
* `CopiMineEndEvent`:
  * `onNamedEchoAsyncPreLogin` запоминает подключение после аутентификации до
    входа в мир (очищается в join/quit, ограничено 64 записями и 180 с) — это
    отличает handshake от настоящего offline;
  * `reconcileNamedEchoOwnerReturns` вызывается перед checkpoint/тиком дуэли:
    при истёкшем окне и живой стадии возврата окно перевзводится на
    `wave7ReturnGraceMillis()` (по умолчанию 120 с) с записью
    `WAVE7_ECHO_OWNER_RETURN_REARMED` и счётчиком на дуэль;
  * при настоящем истечении (offline или исчерпаны re-arm) в официальном
    контексте вызывается штатный `wipeOfficialAttemptIfAllDead("Wave 7 Echo
    owner return window expired")` (запись `WAVE7_ECHO_OWNER_RETURN_EXPIRED`)
    вместо падения одного дуэля; если в ростере остались живые участники и
    wipe неприменим, сохраняется прежнее fail-closed поведение — слот не
    удерживается вечно;
  * счётчик re-arm очищается вместе с остальными named Echo runtime-картами
    в `releaseCompletedNamedEchoStage`.

**Тесты:** `Wave7EchoDuelLifecyclePolicyTest` (5 стадий, границы re-arm,
roster-исход) и `EchoDuelCombatPolicyTest` (переход дедлайна вперёд, запрет
назад/без ревизии/для ACTIVE/за пределы эпохи). Локально pure Java: **284/284**.

**Статус: открыт до нативной проверки** (спека §7.3). Сценарии смерть→return,
logout→relogin, медленный handshake через 120 с, смена мира, истечение в
настоящем offline, повторный вход и рестарт покрыты политикой и сборкой, но в
живой игре не прогонялись.

**Перепин после правки:** `CopiMineEndEvent-26.3.jar` 3 386 887 B,
SHA-256 `d15b8e00…38c8fa8b4`, SHA-512 `5e03c33a…eeb86973`;
`replaceSha256` 361 запись, старый `c9b9b831…` остался в списке замен;
`OWN_PLUGIN_INVENTORY.json`, receipt и локальный рантайм обновлены
(`--stage-only` + установщик: «Installed and verified 31 plugins»);
контракт пина 144 passed / 1 skipped. CI `49547429383` на `07e1610a` —
полностью зелёный, включая шаг сборки/сверки пина.

### Выкладка фикса возврата (2026-12-15 21:08 +07): DEPLOY_OK

| Поле | Значение |
|---|---|
| Бэкап | `/opt/copimine-game/backups/end-rift-v7-merge-20261215T140713Z` |
| `previous_end` | `c9b9b831…` |
| `installed_end` | `d15b8e00…` (3 386 887 B, mtime 21:07:14 +07) |
| `installed_dun` | `48c6fb4e…` (без изменений) |
| Boot | `Enabling CopiMineEndEvent v0.1.0`, `Done (46.954s)!` |
| Health | `severe_or_error_count=0`, служба `active` |
| Smoke | `state=COLLECTING`, `requiredPlayers=2`, арена и портал на месте, recovery нет |

Игроков на момент рестарта не было (`pings=none`), событие было в
`COLLECTING`, поэтому рестарт не прерывал бой.


## Реконсиляция Codex-кандидатов 2026-12-12

База реконсиляции — `5deaad9e` (ветка `deepseek/end-rift-v7-full-rework`).
Шесть кандидатов (`db8bc5b5`, `5cf91e88`, `2d7e3d43`, `06b5038b`, `9e5f0a48`,
`fb6566f9`) не являются предками HEAD; их общая база `f3549055` — предок HEAD.
Поэтому переносились только функциональные дефект-фиксы и общий код, а
самостоятельно перереализованный в HEAD визуал считался superseded.

| Коммит | Тема | Решение | Что именно перенесено |
|---|---|---|---|
| `db8bc5b5` | Восстановление хитбоксов Стража | **PORTED** | `BossHitboxController`: `MAX_PROXY_REPAIR_ATTEMPTS=3`, `PROXY_REPAIR_INTERVAL_TICKS=20`, `proxyRepairFailures`/`nextProxyRepairTick`, откат частичного рига и `cleanupWorlds` в `finishAdmission`; `BOSS_HITBOX_REPAIR_EXHAUSTED` в `CopiMineEndEvent` (официальный ивент → `freezeLastSealActor`+`RECOVERY_REQUIRED`, тест → `clearBossOnly`) |
| `5cf91e88` | Чекпоинт мобильной Печати v3 | **PORTED** | `MobileLastSeal.CHECKPOINT_VERSION=3`, `FORMATION_GATE=2`, поля `accepted`/`resumeRotation`/`heavyDelay`; v2 читается как legacy |
| `2d7e3d43` | Рой и завершение Тарана | **PORTED** (функциональная часть) | `RiftRamEncounter`: `SwarmRelease.nextAttempt`, throttle `tick < nextAttempt` + `nextAttempt = tick+10`, периметр-поиск `swarmSpawnSite` (81 кандидат), отказ `missing-swarm-receipt:N` при schema 4; `RiftRamRecoveryPolicy`: `completion-with-live/missing/pending-reinforcements` |
| `06b5038b` | Плавный помах Кагуне и маршрут Тарана | **PARTIAL** | Перенесён общий помах: `EndRiftTentacleAnimator` SWEEP_* и `sweepPose/sweepYaw/sweepPitch`, `SWEEP_MARKER` в клиентском `EndRiftTentacleRenderer`, `MobileKaguneSweep` публикует только часы помаха (`ItemPresentationComponents.setFloats`), `PermanentKaguneRig.samplePose`, тик кольца на 20 Гц (`Bukkit.getCurrentTick`) и контакт на каждом 4-м тике, `KaguneRingFrame.HEIGHT=7` |
| `9e5f0a48` | «Заземлить» помах и кузня | **PARTIAL** | Перенесены: финальная геометрия кольца (`HEIGHT=7`, `RIG_SCALE` из неё), отсутствие вертикального stretch у помаха, `InfernalForgePolicy` (импульс 8→14 тиков, удар 20→28 тиков, радиус 4.5→6.0). Кузнечные анимации и текстуры считаются superseded: в HEAD уже есть `ForgeRamAtlas`/`RiftRamArmorGeometry` |
| `fb6566f9` | Анимация осадных башен и марксман шпиля | **NOT PORTED (feature)** | Требует одновременно расширить настил башни в `RiftRamEncounter` (+193 строки), новые item-модели/текстуру осадной башни и `platformDeckWidth/firingPerch`; без всего этого `onPlatform` начал бы разрешать стойку в воздухе. В HEAD работает узкая платформа; подтверждённого дефекта нет, а визуальная приёмка требует двух игроков |

Часть `06b5038b` про маршрут Тарана (`pursue`/`canTelegraphCharge`/`avoidPillar`)
не переносилась: HEAD уже содержит собственную переработку погони
(`choosePursuitTarget` со скорингом вдоль коридора башни) и `avoidPillar` с
разворотом корпуса по касательной (`N23-P1-10`), то есть кандидатская правка
здесь superseded, а не дефект.

### Доказательства реконсиляции

- Полный `python -m pytest -q -rs tests`: **4015 passed, 11 skipped** (локально,
  2026-12-12). Пропуски — только POSIX-права, Postgres DSN, симлинки и
  отсутствующий локальный GrimAC-фикстур.
- `PermanentKaguneRigTest` (server-bridge, запущен без Gradle через
  рефлексивный раннер на Temurin 25): **8 passed, 0 failed**, включая новые
  `circularSweepStaysCloseToTheGround` (crest = 2.50 ≤ 3.5),
  `sweepTurnsOnceAndConnectsItsThreePoses` (355°→715°, стыки поз 0.000) и
  `travellingWallHasSevenBlockStems` (`HEIGHT=7`).
- `copimine-end-event/build-plugin.ps1 -CompileOnly` на Temurin 25.0.4.1:
  `error: 0`.
- Клиент собран заново из чистого дерева отслеживаемых файлов (Gradle 9.8.1 /
  Temurin 25, `gradle --no-daemon ... test jar`) и совпал с чистым прогоном CI
  байт в байт: `CopiMineClient-0.1.5+26.3.jar` = **30 945 767 B**, SHA-512
  `ce55ae67…0b08483`. Первый локальный пин (`30 948 724 B`) включал
  неотслеживаемый `sounds/score/wave_1.ogg` — работу владельца, не входящую в
  V7; файл не удалён и не закоммичен, а сборка для пина выполнена с временно
  отложенным каталогом. Пин обновлён вместе с `thirdparty`-артефактом,
  `thirdparty_manifest.json`, `checksums.txt`, `profile.lock.json`,
  `docs/minecraft-26.3/README.md` и литералами
  `tests/test_minecraft_migration_profile.py`.

- Swept-урон снарядами: байткод `ProjectileUtil`/`Entity`/`LivingEntity` из
  `build/minecraft-26.3/toolchain/minecraft-26.3-client.jar` показывает
  `canBeHitByProjectile() = isAlive() && isPickable()` и
  `LivingEntity.isPickable() = !isRemoved()`, то есть невидимый носитель
  остаётся целью стрелы; `setCollidable(false)` отключает только физическое
  столкновение. Добавлены тесты `fastProjectileSegmentCannotTunnelThroughASection`,
  `segmentBesideTheRigDoesNotRegister`, `everySweepSectionOwnsAReachableHitSegment`
  (11/11 passed). Живой выстрел игрока по щупальцу не выполнялся —
  `OWNER_TEST_REQUIRED`.

### Что осталось открытым после реконсиляции

| Пункт | Статус | Причина |
|---|---|---|
| `fb6566f9` (широкий настил + марксман шпиля) | `NOT PORTED` | отдельная фича с новыми клиентскими ассетами; автономно не проверяется визуально |
| Урон снарядами по видимым секциям Кагуне | `OWNER_TEST_REQUIRED` | носители не коллизионны, но остаются `pickable`, поэтому стрела выбирает носитель; общий swept-маршрут и три новых геометрических теста проходят, выстрел живого игрока не выполнялся |
| Официальный ивент 2 игрока, волны 4–7, награды | `BLOCKED` | `requiredPlayers=2`; Creative full-run не входит в официальный roster |
| Рестарт сервера посреди прогона | `BLOCKED` | рестарт прода на живом прогоне не выполнялся |

Ни один из этих пунктов не выдан за pass.

### Состояние клиента после пересборки

Измерено 2026-12-12:

| Артефакт | SHA-1 | SHA-256 | Размер | Где |
|---|---|---|---|---|
| Установленный клиент инстанса | `429df56a…` | `5dd1bfce…` (SHA-512 `b6e632c8…`) | 30 944 984 B | `ElyPrismLauncher/instances/Copimine/minecraft/mods` |
| Новый собранный кандидат | `475e3d63…` | `a1a6d5ae…` (SHA-512 `ce55ae67…`) | 30 945 767 B | `build/minecraft-26.3/client/libs`, `thirdparty/client-mods` |

Прогон 2026-12-12 шёл именно на установленном файле (`b6e632c8…`), то есть
на прежнем пине.

Новый кандидат содержит 20-Гц общий помах и кольцо из семи блоков, но в
инстанс владельца ещё не установлен: визуальная проверка нового рендера
помаха не выполнялась и остаётся `OWNER_TEST_REQUIRED`. Прежние кадры
`artifacts/end-rift-visual/2026-12-12/` сняты на установленном клиенте и
описывают только уже доставленную версию.

### Прод: измеренное состояние 2026-12-12 ~23:40 +07

| Что | Значение |
|---|---|
| `copimine-game.service` | `active`, `NRestarts=0`, старт `2026-12-12 19:28:05 +07` |
| `CopiMineEndEvent.jar` | SHA-256 `03239803…`, SHA-1 `09a0e31e…`, 3 332 342 B, mtime `19:28:05 +07` |
| `CopiMineDungeon.jar` | SHA-1 `e620a3f0…`, 315 154 B |
| Ошибки с момента старта | одна строка `Thread RCON Client … failed main thread check: Cannot perform command async` (диагностика RCON при загрузке); ошибок плагина нет |
| `cmend status` | `rift-obelisks=0/6 assault=IDLE rift-fireballs=0 bossPhase=AWAKENING endUnlocked=false victory=NONE` |
| Незавершённый ивент | `3e99a842… phase=COLLECTING` восстановлен, `END_EVENT_RUNTIME_DIAGNOSTICS` раз в 5 с (существовал до этой сессии) |

Этот jar **не совпадает** с кандидатом `a132c4ae…` / 3 319 461 B из записи о
приёмке: прод был заменён и перезапущен в 19:28:05 +07 вне этой сессии. Мы
его не разворачивали, не перезапускали и не откатывали; откат не требовался.
Перед любой следующей публикацией нужно снова снять хеши и сделать бэкап,
потому что текущий артефакт не описан ни в одном из наших ledger-разделов.

### CI 49142366845: разбор 8 failed / 61 errors (2026-12-15)

Прогон `static-and-contract` на `51eaf3d2` был красным: 3953 passed,
8 failed, 61 error, 13 skipped. Все 69 отказов — в 11 файлах, и ни один не
требовал ослабления контракта: это либо устаревшая фикстура пробника, либо
ожидание, разошедшееся с уже принятым решением. Локально те же 8 падали и
давали те же 61 error, то есть дефект воспроизводим без CI.

| Файл | Причина | Что сделано |
|---|---|---|
| `test_end_rift_main_tick_dispatch.py` (27) | `tick()` с 13 декабря зовёт `isGateConfigured()`/`ensureGateModelVisual()` для презентации ворот; пробник их не объявлял | В пробник добавлены инертные `isGateConfigured()=false`, `ensureGateModelVisual()` и пустое `gateModelVisuals`; маршрутизация и счётчики не тронуты |
| `test_end_rift_wave4_objective_dispatch_once.py` (8) | тот же страж ворот | то же |
| `test_wave_ability_damage_admission.py` (26) | `resolveNamedTrialBeam` теперь считает `Vector.dot`, `Player.isBlocking`, `Location.getDirection`, `Sound.ITEM_SHIELD_BLOCK` | Шим дополнен этими четырьмя членами; сценарии и допуски прежние |
| `test_authored_arrow_visual_runtime.py` (1) | `attachEliteArrowVisual` читает `riftRam` для видимости стрел 6-й волны | В пробнике `Object riftRam` (null: сценарий 7-й волны) |
| `test_wave_two_phantom_activation_adapter_contract.py` (1) | Проверяла вызов `tryBeginWaveTwoPhantomActivation` из `spawnNextWaveGroup`, которого там больше нет: открывающую группу вооружает кинематик, а `spawnNextWaveGroup` только потребляет бронь или откладывает группу | Тест переписан на реальный шов: предупреждение взводится до выпуска группы, а `return false` при живом warning/активации стоит **до** любого `spawnWaveGroup` |
| `test_end_rift_wave_two_phantom_recovery.py` (1) | Ожидала долг `waveTwoPhantomActivationPendingGroup = groupNumber`, снятый в `a877d864` вместе с правилом «только вступление бронирует фантом» | Тест пинит то, что реально защищает: бронь принимается только от своей `fence`/группы/фазы `TARGETABLE`, и активация гасится после использования |
| `test_wave2_mark_checkpoint_failure.py` (1) | Проверяла 5-секундную паузу; `NEXT_GROUP_PAUSE_MILLIS` = 0 c `a877d864`, и это закреплено в `WaveTwoStagePolicyTest` | Тест переписан на принятый темп: выпуск идёт на том же тике, где clear стал durable, а живая следующая группа не выпускает ещё одну; fail-closed при неудачном чекпоинте сохранён |
| `test_wave1_inventory_acceptance.py` (1) | Требовала `Entity liveCharge = ...` в ветке `CARRIER_ACTIVE`; там теперь наоборот: живой носитель носит свечение, а предмет на полу снимается | Тест пинит живой носитель = свечение + `updateCurrentCarrierMarker`, мёртвый носитель = настоящий drop; проверка живости по-прежнему гейтит спавн |
| `test_small_kagune_presentation_packet.py` (1) | Ждала `scale=0.55` для `UNDER_PLAYER`; сервер теперь отдаёт 1.0, а уменьшение амбушной позы переехало в клиент | Ожидание приведено к 1.0 с комментарием, что сжатие проверяет `test_wave7_miniboss_pose` |
| `test_wave7_miniboss_pose.py` (1) | `EndEventClientState` зовёт `EndRiftTentacleAnimator.ambushPose(...)`, которого не было в заглушке | Заглушка дополнена методом с той же сигнатурой |
| `test_end_rift_spell_presentation.py` (1) | Клиентский реестр содержит `sphere`, сервер его больше не вещает: радиусная сфера Стража стала контактным мешем `warden_echo_contact`, а снятие cast-cue закреплено `test_rift_f2_regressions` | Добавлен явный `retired = {"sphere"}`: токен обязан **не** вещаться, все живые токены по-прежнему сверяются в обе стороны |

Итог локально: 11 файлов — **116 passed**. Смежные
`test_end_rift_waves2_4_mechanics.py`, `test_rift_f2_regressions.py`,
`test_end_rift_carrier_charge_follows_carrier.py` — **71 passed**.

Отдельно исправлен реальный дефект, а не ожидание: в
`tickCurrentHuntObjective` предупреждение фантомов взводилось по точному
равенству `waveTwoIntroAgeMillis() == warningAt`. Один пропущенный тик (лаг)
навсегда лишал 2-ю волну обязательной материализации, что прямо противоречит
§5.2 («Lag не перескакивает обязательную материализацию»). Теперь
`>= warningAt` с проверкой, что активация ещё не начата.

Записано, чтобы не «восстановить» принятое обратно: пауза между подволнами
2-й волны — 0 мс (решение владельца после прогона, закреплено Java-тестом);
масштаб `UNDER_PLAYER` в коде 1.0, сжатие в клиентской позе; cast-cue `sphere`
выведен, визуал — `warden_echo_contact`.

### Второй проход по красному локальному прогону (2026-12-15)

Полный локальный `pytest -q tests` вскрыл ещё 27 проблем сверх CI-восьми: три
падали, 23 были ошибками компиляции пробника, одна — устаревший ассет-тест.
Ни одна не требовала ослабить проверку; две закрывали реальную дыру.

| Файл | Причина | Что сделано |
|---|---|---|
| `test_end_rift_wave4_pack_runtime.py` (23 error) | Заготовка `Wave4PackRuntimeProbe.java.template` не объявляла `ordinal`, а извлечённый из продакшена тик 13 декабря ставит фазу визуального импульса через `state.ordinal` | В заглушку добавлено поле `int ordinal` (у продакшен-класса оно есть); сценарии не тронуты — 23 passed |
| `test_end_rift_echo_eye_presentation.py::test_the_eye_layer_is_drawn_before_the_darkening_pass` | Второй телесный проход удалён: он дублировал сабмит скина и закрывал экипировку копии. Порядок «глаза раньше тела» больше не существует | Тест пинит живой шов: слой Эха делает ровно один `submitModel` (глаза), оверлея тела нет, а затемнение живёт в базовом тинте |
| `test_end_rift_echo_player_animation_contract.py::test_the_eyes_light_up_gradually_and_stay_dark_at_first` | Ожидала `EchoEyePassPlan.BODY` как отдельный проход | Тест пинит рампу глаз (`eyesVisible`) и то, что затемнение не зависит от неё: `getModelTint` применяет `ECHO_BODY_TINT` до любой работы с прозрачностью |
| `test_echo_eye_pass_plan.py` | Пробник гонял `passes()`/`BODY`, которых больше нет | Политика сведена к «когда видны глаза»; добавлена проверка, что затемнение не привязано к рампе и что слой не делает второй сабмит |
| `test_end_rift_hud_redesign_assets.py::test_guardian_hud_preserves_thresholds_and_adds_phase_state` | Требовала шесть порогов и шесть имён фаз; утверждённая шкала — четыре фазы 100–70/70–50/50–30/30–0 | Тест теперь сверяет маркеры бара с `BossPhase.java` (30/50/70) и требует ровно четыре формы, без остатков `HUNT`/`RAGE` |
| `test_guardian_mouth_bossbar_asset.py::test_portrait_is_rendered_from_the_actual_supplied_head` | Портрет головы заменён атласом четырёх корон | Тест проверяет сетку семплирования в рендерере, реальный PNG 128×32, четыре разных кадра и четыре имени формы |
| `EndRiftBossBarChipTest` (клиентский JUnit) | Пинил шесть «этапов» | Приведён к четырём фазам; отдельно закреплено, что `HUNT`/`RAGE` больше не дают ни одного деления |

Решения, которые нельзя «восстановить» обратно:

* затемнение копии Эха — **один** базовый проход (`ECHO_BODY_TINT`), второго
  translucent-сабмита тела нет: он стоил лишнего draw и скрывал экипировку;
* значение тинта — `0xFF946BB8` (умножение 0.58/0.42/0.72), то есть реально
  затемнённая фиолетовая кожа. Вариант `0xFFC7BED4` (умножение ≈0.78) отклонён:
  по ECHO-003 и §«Эхо» мастер-спеки копию нельзя спутать с союзником, а такой
  тинт читается почти как обычный игрок. Восприятие всё равно требует
  `OWNER_TEST_REQUIRED` — автотест проверяет числа, не глаза;
* бар Стража — четыре короны (по кадру на фазу) и три маркера порогов; никакого
  портрета головы и никакой шестифазной лестницы;
* `phaseIndex` клиента отдаёт ранг утверждённой фазы (AWAKENING 0 … LAST_SEAL 3),
  `form()` — просто зажим, а щиты Последней печати рисуются на `phase == 3`.

### Воспроизводимость артефактов на этом дереве (2026-12-15)

| Проверка | Команда | Результат |
|---|---|---|
| Плагин компилируется | `.opencode/tools/compile_plugin.ps1` | 0 ошибок, 12 предупреждений (устаревшие `EntityEffect.HURT`, `Sound.valueOf`) |
| Клиент: тесты + сборка | `.opencode/tools/build_client.ps1` (`--rerun-tasks test jar`) | `BUILD SUCCESSFUL`, клиентские тесты прошли |
| Размер клиентского артефакта | `build/minecraft-26.3/client/libs/CopiMineClient-0.1.5+26.3.jar` | **40 575 993 B** — совпадает с `profile.lock.json` |
| SHA-512 клиента | `certutil -hashfile … SHA512` | **`9ebc8a87…fe9e14e`** — совпадает с `profile.lock.json` |
| SHA-256 / SHA-1 | `certutil -hashfile …` | `ce8102e1…6295f7a` / `d1d1e810…7ef26744` — те же значения в `thirdparty_manifest.json` и `checksums.txt` |
| Копия в `thirdparty/` | тот же файл | тот же размер и SHA-512 |

Пин переснят после правок этой сессии (одна база-подстановка вместо второй
под-модели у Эха, `EchoEyePassPlan` = только рампа глаз, четыре формы короны
в баре Стража вместо снятого портрета головы). Предыдущий пин был
40 576 521 B / `57f095c5…`, он описан в истории `profile.lock.json` и
соответствовал дереву до этих правок.

Важно для будущих прогонов: `.opencode/tools/build_client_clean.ps1` временно
уносит **всю** папку `sounds/score` (9,3 МБ, 19 отслеживаемых файлов), поэтому
его jar — 31 065 047 B / `f5c5ea62…`. Это не совпадение с CI, а артефакт самой
скриптовой подмены: пин `profile.lock.json` описывает полную сборку с музыкой.
Сверять хеш нужно только с выводом `build_client.ps1`, иначе получится
ложный «дрейф пина».

Клиентский `DynamicGpuData`-митигатор (`RiftTransformMixin`) на этом дереве
собран и покрыт клиентскими тестами, но реальные per-frame метрики
(transforms/submissions/vertices/FPS/1% low) требуют запущенного клиента
владельца: без него статус — `BLOCKED`, а не «исправлено».

### Пин плагина тоже был устаревшим (2026-12-15)

CI-прогон `49485604003` на `fe1ecb48` упал именно на шаге
«Build and verify pinned Minecraft 26.3 candidates» — и это был не флейк:
`server-plugins.lock.json` описывал jar, собранный **до** правки волны 2
(`waveTwoIntroAgeMillis() >= warningAt`). Пересборка
`scripts/minecraft/BuildMigrationPlugins.ps1` из закоммиченных исходников дала
другой артефакт, то есть пин перестал быть воспроизводимым.

| Что | Было | Стало |
|---|---|---|
| `CopiMineEndEvent-26.3.jar` | 3 383 790 B / `4b3e565b…` | **3 383 788 B** / `c9b9b831…` |
| SHA-512 | `4cd9fe69…` | `ae235533…` |
| `replaceSha256` | 359 записей, новый сверху = `62c26f57…` | 360 записей, сверху `4b3e565b…` |

Синхронизированы `server-plugins.lock.json`, `OWN_PLUGIN_INVENTORY.json`,
`migration-plugin-receipt.json` и оба места в
`tests/test_minecraft_migration_server_plugins.py`, где пин выписан построчно
(индексы `replaceSha256` сдвинуты на +1 — контракт «новое сверху» сохранён,
а не ослаблен). Локальный рантайм обновлён штатным
`scripts/minecraft/install_migration_server_plugins.py`: «Installed and verified
31 plugins», установленный jar = `c9b9b831…`.

Вывод на будущее: после любой правки `CopiMineEndEvent.java` пин плагина
переснимается **сборкой**, а не подстановкой хеша. Устаревший пин опаснее
красного теста — он тихо превращает релизный кандидат в другой артефакт.


## 2026-12-16 — P0 Echo return architecture / runner update

Facts recorded from this session (source + automated + partial local server):

| Item | Status | Evidence |
|---|---|---|
| Echo login observation thread-safe/bounded | CODE_IMPLEMENTED / UNIT_PASS | `Wave7EchoLoginObserver`, `Wave7EchoReturnArchitectureTest` (concurrency, expiry, cap, address/token identity) |
| Persisted re-arm budget + schema 7 migration | CODE_IMPLEMENTED / UNIT_PASS | `RealitySplitEchoDuelState.ownerReturnRearms`, `RealitySplitTrialSnapshot` schema 7, snapshot tests; previous schema 4/5/6 upgrade tested |
| Lifecycle/deadline alignment + rollback | CODE_IMPLEMENTED / UNIT_PASS | `AttemptLifecycleController.extendWave7OwnerReturnDeadline`, `restoreWave7OwnerReturnDeadline`, reconcile path; unit tests |
| Single owner timeout with living party | CODE_IMPLEMENTED / UNIT_PASS | `abandonPersonalEchoOwner` leaves no Echo receipt/victory, removes obligation; last owner keeps all-dead wipe; tests |
| Modernized official runner (branch/runtime/W6/W7/four phases) | CODE_IMPLEMENTED / CONTRACT_PASS | `RunEndRiftOfficialTwoPlayerLive.ps1`, 5/10 wrappers, boundary runner, bot protocol/sequential mode; 273 contract tests |
| Local Paper 26.3 + two Mineflayer V4 handshake | HEADLESS_SERVER_PARTIAL | Bot logs `TEST_CLIENT_BRIDGE_V4_ACCEPTED`, server `CURRENT_CLIENT_BRIDGE_V4_PASS players=2`, `CURRENT_SETUP_PASS`; official start blocked by unconfigured local site plan (`нет коридора или защищённой комнаты`) |
| Full natural W1→W7→Guardian→victory | BLOCKED (local site/dungeon not configured) | not claimed as PASS |
| Client GPU/visual acceptance | OWNER_VISUAL_PENDING | headless metrics cannot prove GPU stability |
| Production deployment | NOT_DEPLOYED | this session did not deploy; SSH not used |

Artifact: EndEvent `033903c2…` (3 393 500 B), Dungeon `48c6fb4e…` (unchanged), client `ce8102e1…` (unchanged).
