# End Rift V7 traceability matrix

## Кандидат `aeca9338` от 2026-12-02

| Проверка | Реализация на сервере и клиенте | Фактическое подтверждение |
|---|---|---|
| V7-10, V7-11 — облик Тарана и лучника, осадные позы | `RiftRamEncounter`, `RiftRamArmorGeometry`, `RiftEventSkeletonModel`, `EndEventBridgeBodyCodec` | Fabric 26.3 показал Таран с бронёй, опору и лавовые траншеи. Прорыв, поведение лучника и полный цикл стадий ещё требуют нативного прогона. |
| V7-22 — раскрытие и обрушение арены | `LastSealArenaReveal`, `LastSealWorldMesh`, `SignedSpellVisuals` | Сервер и клиент собраны. Раскрытие по утверждённому плану и материал трещин требуют визуальной приёмки. |
| V7-23 — четыре атаки, части тела и броски | `LastSealMajorCastSchedule` + `BossBrain` ranking, `LastSealConstructRuntime`, `LastSealRingRuntime`, `PermanentKaguneRig`, `TentacleThrowPolicy` (arc 2.54, apex ~30) | 2026-12-04: готовые тяжёлые касты ранжирует мозг (кучность→eruption, изоляция→stab, анти-повтор), бросок поднят до 30-блочной дуги (окно проверки полёта 80 тиков), контакты кольца/копий/стволов дают импакт. Целевые тесты зелёные; нативное прохождение фазы ещё не подтверждено. |
| V7-24 — повреждённый Страж и наземный финал | `CopiMineEndEvent`, `ChameleonGuardianGeometry`, две текстуры финальной формы | Серверная и клиентская сборка подтверждены. Наземный бой, победа и восстановление арены ещё требуют прогона на кандидате. |
| V7-28 — поставка | `aeca9338`, отдельный запуск Paper 26.3-205 с PostgreSQL | End Rift загрузился с `invariants=0`. Статус прода и результат CI этого SHA не подтверждены. |

Date: 2026-12-02 (docs `0d289004`, deployed EndEvent jar `2a576fa9…`). The
2026-11-29 header below is kept for history; the current release line and the
first native run are in §K.

Purpose: map every requirement group of the master V7 directive and of both
canonical specifications to the real owner code, the behavioural test that
proves it, and the runtime/deployment evidence. This document is a trace, not a
native visual pass: on-screen model, VFX, animation, HUD and audio acceptance
still requires the owner's playtest through `D:\Desktop\connect_server.bat`.

## 0. Sources, pins and authority

| Source | Revision / size | SHA-256 |
|---|---|---|
| `D:\Downloads\CopiMine_End_Rift_Master_V7_2026-11-26.md` | V7 + §20 (27.11) + §21 (29.11); 348 154 B measured 2026-11-30 | `3ef172bda0e310752aed3b1e8cbf8dbf8673747bfb1a5d3efe8b6e5c645d3657` |
| `D:\Downloads\COPIMINE_END_RIFT_WAVES_CANONICAL.md` | `2026-10-27.1`, 47 126 B | `6E1245B44A449A0EF1BAB9193606398660C68F6BB2DE7D7BB6082CC8CDE50CAF` |
| `D:\Downloads\COPIMINE_RIFT_GUARDIAN_KAGUNE_CANONICAL.md` | `2026-10-27.1`, 51 711 B | `0C781E42E274A3F27762E0B568CC1D8FFD7DFD8623E5A0F1DEB65EA73A94AE50` |

Authority applied top-down: latest explicit owner decision (master V7 §20, §21)
> the two canonical English specifications > the 2026-10-31 approved wave
contract > older per-wave documents. Where the 2026-10-31 contract conflicts
with master V7, master V7 wins; the conflicts are recorded in §E.

Status vocabulary (master V7 §18.5):

- `UNIT_PASS` — a deterministic behavioural test drove the production policy or
  adapter and passed in the pinned gate.
- `IMPLEMENTED_UNVERIFIED` — code and tests exist, but the requirement has a
  native/visual half that has not been observed in Minecraft 26.3.
- `PARTIAL` — the server-authoritative half exists; a named cosmetic or design
  parameter is still open or not staged.
- `NATIVE_BLOCKED` — cannot be accepted without the owner's graphical client and
  a real playtest. Never a pass.
- `BLOCKED-OWNER` / `BLOCKED-ASSET` — an owner input or asset is missing.

Gate of record: `tests/RunEndRiftEventChecks.ps1` (JDK 25.0.4.1 + legacy JDK
21.0.10.7), `GATE_EXIT=0`, recorded in
`docs/end-rift/V7_ACCEPTANCE_LEDGER.md` §"Release 2026-11-29c". The gate builds
the EndEvent/Dungeon/AuthEffects jars, the 26.3 client and the resource pack,
then runs the Python contract suites and the Java policy/runtime probes.

## A. Master V7 §18.5 — V7-01 … V7-28

| ID | Requirement | Owner code | Behavioural evidence | Status |
|---|---|---|---|---|
| V7-01 | Relocated/rotated underground site; published plan; ceiling intact | `LastSealArenaReveal`, `domain/LastSealStructuralGeometryPolicy` | `test_last_seal_structural_geometry.py`, `test_end_rift_last_seal_arena_reveal.py`; prod `reveal-preview` digest `e72c64c8…` matches the map | IMPLEMENTED_UNVERIFIED (native reveal BLOCKED) |
| V7-02 | Two floors, negative coords, chunk borders; no adjacent-floor/room hits | `LastSealStructuralGeometryPolicy.recoveryEvacuation`, `ArenaTransformationPolicy` | `test_last_seal_structural_geometry.py::test_recovery_never_teleports_a_surface_or_stacked_floor_body` | UNIT_PASS (native stacked-floor fixture BLOCKED) |
| V7-03 | Safe zone untouched by combat/fog/phase 6 | protected-cell predicate, `Plan.protectedSafeZone` | `test_end_rift_last_seal_arena_reveal.py`, `test_end_rift_last_seal_ring_runtime.py`, `test_wave5_black_fog_adapter.py` | UNIT_PASS (native BLOCKED) |
| V7-04 | `/dun`, GUI and wand really work; auth/revisions; import validated | `copimine-dungeon` commands/controllers | `test_dungeon_command.py`, `test_dungeon_domain.py`, `test_dungeon_controllers.py`, `test_dungeon_store.py` | UNIT_PASS (native editor BLOCKED) |
| V7-05 | Dungeon + six physical gates; collisions; start/clear/reward/reset; no trap framework | `copimine-dungeon` runtime | dungeon contract suites; prod `cmdungeon status` = 6 rooms / 1 airlock / 10 spawns / 0 problems | UNIT_PASS (native BLOCKED) |
| V7-06 | Wave 1: real charges, death/full-inventory survival, 3 deliveries, personal beam, 10 s runes | EndEvent W1 runtime | `test_end_rift_wave_one_elite_carrier.py`, `test_wave1_inventory_acceptance.py`, `test_wave1_carrier_slowness_lease.py`, `test_end_rift_carrier_charge_visual.py` | UNIT_PASS (native BLOCKED) |
| V7-07 | Wave 2: intro, 20 s mark, three finite groups, observers without Phantom; materialized "reborn" copy keeps the observer colour/model and ruptures after a 3 s rise | EndEvent W2 runtime; `clientVisualId` → `MATERIALIZED_OBSERVER`; `playMaterializedObserverDeath`; `WaveTwoObserverDeathRenderer` | `test_wave2_intro_server.py`, `test_official_wave2_combat_probe_contract.py`, `test_wave2_melee_attack_admission.py`, `test_wave2_cleanup_epoch_contract.py` | UNIT_PASS (native BLOCKED) |
| V7-08 | Waves 3→4: 3 portals, capture, Giant, honest close, 3-stage obelisks by reflection | EndEvent W3/W4 runtime | `test_wave3_active_sequence.py`, `test_wave3_capture_clock.py`, `test_end_rift_portal_layer_runtime.py`, `test_end_rift_wave4_objective_dispatch_once.py`, `test_wave4_obelisk_collapse.py` | UNIT_PASS (native BLOCKED) |
| V7-09 | Wave 5: 5–10 cycles, Wither II/III, early clear cannot skip, real shelters, no mob inside | `BlackFogTimingPolicy`, `BlackFogShelterMobPolicy`, EndEvent W5 runtime | `test_wave5_escalation_policy.py`, `test_wave5_black_fog_adapter.py`, `test_end_rift_shelter_mob_exclusion.py`, `test_wave5_wither_exposure.py` | UNIT_PASS (native BLOCKED) |
| V7-10 | Wave 6: one Rift Ram, 7 contacts, 5 swarms, moving quakes, tower fall; §2.4 staged awakening (bounded ≤100 t, three beats) | `RiftRamPolicy`, `RiftRamEncounter` (`Action.AWAKENING`, `tickAwakening`, `RIFT_RAM_AWAKENING` beat logs), `TrampleFront` | `RamMovingEarthquakePolicyTest`, `RiftRamArmorShedPolicyTest` (473 checks), `test_rift_ram_*_runtime.py`, `test_end_rift_wave6_progression_contract.py`, `test_end_rift_wave6_awakening_staging.py` (9 source contracts: dedicated state, absolute budget, gated attacks, checkpoint-safe restore replay, null-safe display tick, bar hidden, beat receipts) | UNIT_PASS (native BLOCKED) |
| V7-11 | Sky Hail: two readable charge stages, real arrow rain, ceiling bound, cancel on death/transition | `beginMarksmanSkyHail` / `releaseMarksmanHail` | `test_end_rift_sky_hail_and_guardian_permanence.py` | UNIT_PASS (native BLOCKED) |
| V7-12 | Wave 7 full pass: 4 sequential trials in one arena, 2/3 marksmen by roster, no extra elites, no old cameras | Wave 7 runtime, `RealitySplitChamberController.beginOpenArena` | `RealitySplitTrialControllerTest`, `RealitySplitChamberControllerTest`, `Wave7MarksmanSquadPolicyTest`, `test_end_rift_reality_split_trials_contract.py` | UNIT_PASS (native BLOCKED) |
| V7-13 | Warden: **12×10** sweep with a **30-tick** warning, 20-tick stun / 60-tick slow, **R10** Echo with a **51-tick** warning through cover, resonance counterplay, special recovery 50–70 ticks | `WardenV5CombatPolicy` is the single geometry owner; the Wave 7 runtime reads it for the telegraph, the contact rectangle and the echo sphere. Admission requires range and sight, contact uses the player body. Damage/control unchanged from the shipped profile. | `WardenV5CombatPolicyTest`, `WardenSlamTriggerPolicyTest`, `test_warden_v5_runtime.py` | Automated: geometry, edges, cover, the stun shove and the walking-escape audit from near/middle/edge spots all pass; native damage and the visual warning still BLOCKED |
| V7-14 | Archmage: bounded Vexes, 3-block fang line, crown gap, staff repulse | `ArchmageV5CombatPolicy` | `ArchmageV5CombatPolicyTest`, `Wave7ArchmageVexPolicyTest`, `Wave7ArchmageSwarmPolicyTest`, `Wave7ArchmagePunishPolicyTest` | UNIT_PASS (low-HP cadence is an open, explicitly unapproved parameter) |
| V7-15 | Distinct skeleton models/arrows, textured bars/icons, **no Echo bar**, no old UI | active 26.3 client, `EndRiftBossBarHud`, Wave 7 Warden/Archmage/Marksman rigs | `SpellVisualGeometryTest`, `GuardianSpellMeshTest`, `Wave7ModelAtlasCoverageTest` (every baked face on painted atlas texels), `test_guardian_mouth_bossbar_asset.py`, `test_end_rift_hud_redesign_assets.py` | PARTIAL — shipped 26.3 rigs, arrows and boss-bar assets are implemented and tested; the optional Wave 7 V4 source ZIP (`CopiMine_Wave7_V4.zip`) is BLOCKED-ASSET and native visual acceptance is NATIVE_BLOCKED |
| V7-16 | Echo AI: 4 distinct + hybrid profiles, independent tactics, shield/bow/crossbow/mace/heal, finite resources, no future input | `runtime/wave7/EchoDuelCombatRuntimeAdapter`, `EchoBehaviorStrategy`, `EchoDuelCombatPolicy`, `EventCombatProfileService` | `EchoDuelCombatRuntimeAdapterTest`, `EchoBehaviorPersonalisationTest` (115 assertions), `EchoBehaviorStrategyTest`, `EchoDuelCapabilityPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-17 | One Echo mode: the independent Wave 7 duel; the Phase 5 summon retired with RAGE | `EchoDuelCombatRuntimeAdapter`, shared Echo engine | `EchoDuelCombatRuntimeAdapterTest`, `EchoBehaviorPersonalisationTest` | UNIT_PASS (2026-11-30: RageEchoSession/RageEchoSummonPolicy deleted; native BLOCKED) |
| V7-18 | Guardian phases 1–5: legal HP/damage/hurt, grounded, four physical attacks, transitions, bounded ranged combos | EndEvent boss runtime, `BossPhasePolicy` | `BossPhaseGatingTest`, `BossRealHealthDamagePolicyTest`, `BossHitbox*`, `BossMovementPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-19 | Phases 3–4: geysers + temporary blocks, rare ring/forge, no spam/unavoidable combo | hazard runtime, `BossSignatureCastGatePolicy`, `ArenaInfernoPolicy.allowsConcurrent` | `test_phase4_infernal_wiring.py`, `test_phase4_infernal_expansion.py`, `ArenaInfernoPolicyTest`, `InfernoArenaLifecyclePolicyTest` | UNIT_PASS; native 2026-12-06 sandbox applied the real 3806-cell magma floor with steam vents and restored it (`journal=RESTORED`); geyser damage / fire ring / Forge remain native BLOCKED |
| V7-20 | Phase 5 copies/decoy summon retired with the four-phase model | — | gate green after the subsystem tests were deleted | UNIT_PASS (2026-11-30) |
| V7-21 | Cooperative copy techniques retired with the four-phase model | — | gate green after `BossCopyCooperationPolicyTest` was deleted | UNIT_PASS (2026-11-30) |
| V7-22 | Transition 5→6: corridor/exact panels collapse, safe zone/roof/portal intact, real circle, cocoon clips | `LastSealArenaReveal`, `ArenaMergeCinematicPolicy` | `test_end_rift_arena_merge_cinematic.py`, `test_last_seal_construct_*_runtime.py` | UNIT_PASS (native BLOCKED) |
| V7-23 | Last Seal: 6–8 defenders, shield per living, final death, ring gap, real grab/throw, grounded post-cocoon fight | Kagune runtime; `LastSealMajorCastSchedule` rank seam fed by `BossBrain`; `TentacleThrowPolicy.VERTICAL_SPEED = 2.54` (apex ~30 blocks) + height-aware safe-throw search over the full 80-tick envelope; contact accents on ring/lance/stem hits; HOLD uses the policy's 44-tick window | `test_tentacle_guardian_role_separation.py`, `test_end_rift_last_seal_ring_runtime.py`, `test_tentacle_hold_admission.py`, `test_cocoon_fall_adapter_runtime.py`, `test_end_rift_last_seal_cadence.py` (brain ranking, arc, impacts, hold), `LastSealMajorCastScheduleRankingTest`, `TentacleThrowPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-24 | Victory/defeat: real circle→square restore, no stuck damage/tasks; defeat grants nothing | `restoreLastSealArena`, `LastSealStructuralGeometryPolicy`, `BossFinalSealBarrierPolicy` | `ArenaTransformationPolicyTest`, `BossFinalSealBarrierPolicyTest`, `test_last_seal_structural_geometry.py` | UNIT_PASS (evacuation/seal native BLOCKED) |
| V7-25 | Post-boss: legal hit, permanent flag, all historical names, rewards, real End passage for non-OP | `prepare/commitOfficialBossDefeat`, `CoreMemorial*`, `WorldAccessService.setEndEnabled` | `CoreMemorialLedgerPolicyTest`, `CoreMemorialLayoutPolicyTest`, `VictorySagaRecoveryPolicyTest`, `test_victory_world_access_readback_runtime.py` | UNIT_PASS (real non-OP passage native BLOCKED) |
| V7-26 | Restart/races at phase/gate/reward/WorldCore boundaries; stale callbacks; full inventory/offline | journal + receipts, `VictorySagaRecoveryPolicy` | `test_end_rift_cold_restart_boundary_matrix.py` (15 boundaries), `EventRewardIdempotencyPolicyTest` | UNIT_PASS (native cold-restart timing BLOCKED) |
| V7-27 | Load: native 2/5/10/11/20, dungeon 32+, MSPT/client/packets, no post-repeat leaks | `EndRiftSyntheticLoadHarness.py`, `EndRiftSpellLoadReport.py` | `test_end_rift_synthetic_load_harness.py` (8 tests, full 2/5/10/11/20 ladder) | SYNTHETIC_MODEL (native profiling BLOCKED) |
| V7-28 | Assets/release: active sources, real hashes, CI at final SHA, native visual check, no old sphere/camera/Echo bar | build + validators | `RunEndRiftEventChecks.ps1` `GATE_EXIT=0`, artifact SHA-256 in the ledger | IMPLEMENTED_UNVERIFIED (native visual BLOCKED) |

## B. Master V7 §20.14 — V7-29 … V7-48

| ID | Requirement | Owner code | Behavioural evidence | Status |
|---|---|---|---|---|
| V7-29 | Direct physical route: safe zone kept, corridor to the square door, 4 real walls, outer circle closed until phase 6, multi-room dungeon, no old hills, readable light/decor | site plan, `LastSealStructuralGeometryPolicy`, dungeon rooms | `test_last_seal_structural_geometry.py`, `test_end_rift_last_seal_arena_reveal.py`; prod admission green, arena `[2014,71,2014]..[2082,111,2082]`, corridor+wall masks approved | UNIT_PASS (native walkthrough BLOCKED) |
| V7-30 | Independent 3D volumes + preflight: real floors/ceilings of square and circle, neighbour floor protected, empty roster/test grants no damage, gates/dungeon/portal/two masks checked | `ArenaTransformationPolicy.Mask` (square/circle), `officialSiteBlocker`, arena preflight | `ArenaTransformationPolicyTest`, `test_end_rift_wave7_preflight_diagnostics.py`, `test_end_rift_last_seal_ring_runtime.py` | UNIT_PASS (native BLOCKED) |
| V7-31 | Geyser strip: 3×3, short/long/diagonal, target may move after lock, adjacency, visible prep, sequential activation, side exit, no double damage, obstacle/edge/ceiling | `RiftGeyserWave` (sole active executor), `RiftFractureEruptionPolicy` | `RiftFractureEruptionPolicyTest` (`OK`), `test_phase4_infernal_expansion.py`, `test_wave4_warning_geometry.py` | UNIT_PASS (native BLOCKED) |
| V7-32 | Hazard ownership: parallel ordinary/square/super/directional geysers, independent journals, foreign edit, phase change, external cancel, crash/repeat, no residue | `HazardMutationJournal`, `HazardPlanner`, `RiftFractureEruptionPolicy` | `HazardMutationJournalTest`, `HazardPlannerTest`, `test_wave4_journal_emergence_ownership.py` | UNIT_PASS (native BLOCKED) |
| V7-33 | Charge/Hunt under lag: real hold/release RMB, item loss, full inventory, two players, crash; intro ticks without skipping materialisation/sound | Wave 1 item-use state, Wave 2 intro | `test_wave1_inventory_acceptance.py`, `test_wave1_interaction_harness_contract.py`, `test_wave2_intro_server.py`, `test_wave2_unlaunchable_start_contract.py` | UNIT_PASS (native BLOCKED) |
| V7-34 | Fog recovery: stop at each stage, remaining time, 10/11 players, shelters reachable, no early win/infinite debt, remove own effects | `BlackFogRecoverySnapshot`, `BlackFogSafeZone*Policy` | `test_wave5_black_fog_adapter.py`, `test_end_rift_fog_effect_cleanup.py`, `test_wave5_fog_chambers.py`, `BlackFogSafeZoneCapacityPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-35 | Ram stable swarms: 7 hits/5 debts, cap full, invalid spawn, chunk unload, old UUID, restart before/after spawn+death; exactly five releases | `RiftRamPolicy`, `SwarmRelease` | `test_rift_ram_*` suites, `RamMovingEarthquakePolicyTest`, `RiftRamPillarRosterPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-36 | Two Sky Hail kinds + Marksmen: tower and Wave 7 separate; two stages, low/high ceiling, real trajectory, all three marksmen, pair redistribution after death | `beginMarksmanSkyHail`, `Wave7MarksmanSquadPolicy` | `test_end_rift_sky_hail_and_guardian_permanence.py`, `Wave7MarksmanSquadPolicyTest`, `Wave7MarksmanDefenderPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-37 | Echo weapons/profile: 4 profiles + neutral, bow/crossbow separate, keep draw on target loss, shield/axe/totem/durability, potions by content, finite resources | `EchoBehaviorStrategy` (schema 3), `EchoLoadoutState`, adapter | `EchoBehaviorPersonalisationTest`, `EchoDuelCombatRuntimeAdapterTest`, `EchoPotionPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-38 | Echo mace/transactions: both modes, lift/ceiling/fall/smash/miss/land, moving target, no charge, native/commit refusal, synchronous lethal, no free action/dupe, real inventory untouched | `EchoDuelCombatPolicy` MACE_LIFT/MACE_SMASH, adapter commit fencing | `EchoDuelCombatPolicyTest`, `EchoDuelCombatRuntimeAdapterTest`, `EchoBehaviorPersonalisationTest` | UNIT_PASS (native BLOCKED) |
| V7-39 | Echo recovery: missing frame/listener, empty/bad decision, bounded recovery, client retirement; the Wave 7 duel is the only Echo system now | `EchoCombatDiagnosticThrottle` | `EchoCombatDiagnosticThrottleTest` | UNIT_PASS (2026-11-30: cooperation/Phase-5 Echo removed; native BLOCKED) |
| V7-40 | Last Seal beam: prep separate, **exactly 400 active ticks**, **2400-tick cooldown after stop**, target loss/cocoon break, clipping, side dodge, safe damage/pull, no incompatible combo/residue | `CocoonBeamPolicy` (`FIRE_TICKS=400`, `COOLDOWN_TICKS=2400`) | `CocoonBeamPolicyTest`, `ChestBeamAdmissionPolicyTest`, `ChestBeamPolicyTest` | UNIT_PASS (native BLOCKED) |
| V7-41 | Epic Guardian death: legal lethal hit, multi-stage clips, flash/disintegration/energy to Core, no combat damage, two lethal/model removal/crash do not lose or double victory | `BossDefeatSequencePolicy`, authored `DEATH_STAGGER`/`DEATH_KNEEL`/`DEATH_SHATTER` clips, `startBossDefeatCinematic`, `startBossDefeatCoreStream`, durable victory | `BossDefeatSequencePolicyTest`, `EndRiftVictoryCoordinatorPolicyTest`, `VictorySagaRecoveryPolicyTest`, `test_end_rift_boss_animation_bones.py` | UNIT_PASS — 14 s staged sequence: stagger 60 t, kneel 80 t, shatter 60 t, health commit, then 80 t energy-to-Core; three authored clips are registered in both 26.3 client trees and packaged in the rebuilt `CopiMineClient-0.1.5+26.3.jar` (SHA-512 `d85fe606…`), resolved by the pose generator. Owned visual acceptance remains NATIVE_BLOCKED |
| V7-42 | Player return: 2/5/10/11/20 in the outer ring/on future walls/mid-jump → distinct safe inner spots; physical onlookers, other floors/world/safe-zone untouched, teleport result checked | `LastSealStructuralGeometryPolicy.recoveryEvacuation`, `ArenaEvacuationLadderPolicy`, `LastSealArenaReveal.evacuate` | `test_last_seal_structural_geometry.py::test_recovery_never_teleports_a_surface_or_stacked_floor_body`, `test_end_rift_last_seal_arena_reveal.py`, `ArenaEvacuationLadderPolicyTest` | UNIT_PASS — vertical/body evacuation and the distinct 2/5/10/11/20 landing ladder are tested against real floor/headroom and restored-cell rejection; native teleport observation is NATIVE_BLOCKED |
| V7-43 | Temporary seal: server boundary holds against walk/jump/pearl/teleport and late login, readable visuals, no damage/pinch, authorised rescue, cleanup | `RestorationSealPolicy`, `beginRestorationSeal`, `onRestorationSealMove`, `onRestorationSealTeleport`, `ArenaTransformationPolicy`, `BossFinalSealBarrierPolicy` | `RestorationSealPolicyTest`, `ArenaTransformationPolicyTest`, `BossFinalSealBarrierPolicyTest`, `RealitySplitBarrierPolicyTest`, `test_last_seal_disable_lifecycle.py` | UNIT_PASS — real barrier ownership/lifecycle plus a bounded 100-tick virtual seal that rejects walk/pearl/plugin teleport out of the restored square, seals late login only inside it, permits command/portal rescue, and produces a non-damaging violet perimeter visual. The plugin-disable path no longer registers a task (prod 16:50 defect, fixed 23:xx). Native packet/visual observation remains NATIVE_BLOCKED |
| V7-44 | Walls/restoration: real collapse and reverse animation with exact BlockData; stops before/after evacuation, mid-wall, before seal release; failure recovery, foreign edits, safe room intact, chunk tickets released | `LastSealArenaReveal` journal, `LastSealStructuralGeometryPolicy`, `ArenaMergeCinematicPolicy` | `test_end_rift_last_seal_arena_reveal.py`, `test_end_rift_arena_merge_cinematic.py`, `CombatSequenceRestoreTest` | UNIT_PASS (native BLOCKED) |
| V7-45 | Grand delivery: energy, Core, 3D items, rare vs normal distinction, legal delivery; show only what dropped; full inventory/offline/restart/service failure/animation; no double drop or reroll | `VictoryCeremonyPolicy`, `startVictoryCeremony`, `EventRewardIdempotencyPolicy`, `CoreMemorial*` | `VictoryCeremonyPolicyTest`, `EventRewardIdempotencyPolicyTest`, `ArtifactRewardServiceContractTest`, `test_event_reward_idempotency_contract.py` | UNIT_PASS — presentation-only 13 s ceremony: Core awakening, rings, one 3D model per actually issued shard, night cloak only when its durable roll was won, return stone only when accepted, distinct rare light/sound accent, recipient beams, bounded cleanup. Delivery/queue semantics untouched; native frames remain NATIVE_BLOCKED |
| V7-46 | Permanent finale: durable intent, memorial of all legal historical names, reward queue, portal + WorldCore, ordinary non-OP passes, rerun forbidden; later admin close not undone | `commitOfficialBossDefeat`, `CoreMemorialStore`, `worldAccessService.setEndEnabled`, `VICTORY_COMPLETE` | `CoreMemorialLayoutPolicyTest`, `test_victory_world_access_readback_runtime.py`, `test_end_rift_cold_restart_boundary_matrix.py` | UNIT_PASS (real non-OP portal passage NATIVE_BLOCKED) |
| V7-47 | Dungeon/labs: 32+ real load; 4+ connected halls, all 6 gates, ordinary route, concurrent groups, tests grant no rewards/milestones/End unlock | `copimine-dungeon` runtime + command surface | dungeon contract suites; prod `cmdungeon status` 6 rooms/1 airlock/10 spawns/0 problems | PARTIAL (native 32+ load BLOCKED) |
| V7-48 | Release/load: single SHA, stand/prod/public client/pack hashes, migrations, clean diff, CI, real logs; TPS/MSPT p50/p95/p99, CPU/RAM/GC, packets/entities/FPS under load, not a synthetic model | release pipeline, ledger, bundle | `GATE_EXIT=0`, prod probes, bundle `SHA256SUMS`; synthetic harness only for packets | PARTIAL (native load BLOCKED; synthetic model explicitly labelled) |

### B.1 Master V7 §22.7 — V7-49 … V7-52 (owner decision 29.11.2026)

| ID | Requirement | Owner code | Behavioural evidence | Status |
|---|---|---|---|---|
| V7-49 | Wave 2 one 360-t scene: six staged beats, no combat actors before tick 360, one first group + one first mark epoch, three finite groups with 5 s pauses, elites only in group 3 | `WaveTwoCinematicPolicy` (`INTRO_TICKS=360`), `tickWaveTwoIntroPresentation`, `WaveTwoHuntPolicy.markEpoch`, `waveTwoCombatStartedMillis` | `WaveTwoStagePolicyTest`, `WaveTwoHuntPolicyTest`, `test_wave2_intro_server.py`, `test_official_wave2_combat_probe_contract.py`, `test_wave2_cleanup_epoch_contract.py` | UNIT_PASS — 18 s staging and the separate first-mark 400 t interval are committed (`4181dc11`, `fc1a535a`); native 18 s video from marked/observer views is NATIVE_BLOCKED |
| V7-50 | Full Last Seal reveal + collision of worlds: deep branching fissures, shifted plates of both dimensions, broken seal, 20–35 floating debris, cocoon layers, full published plan and physical access | `LastSealArenaReveal`, new `domain/LastSealSceneCompositionPolicy`, new `LastSealSceneComposer`, `renderLastSealFissureRibbons`; 2026-12-05 monument scale: plates and fragments authored as site fractions (12–20 block plates on a 25–39 block ring, 12–17 block seal segments on the authored outward ring), 2.6× debris with higher lift, 9-course broken seal, 10-ring/4-membrane client cocoon, and the arena ritual widened to a 24-block breathing seal, 22-block spike anchors up to 14 blocks tall, a 14-block sigil 13 blocks above the boss and six cage pillars | `LastSealSceneCompositionPolicyTest` (5–7 fissures / 12–20 branches / 4–6 plates / 20–35 debris / 7 fragments, deterministic, inside site, budgeted), `LastSealArenaRitualPolicyTest` (arena-scale floors/ceilings), `test_last_seal_scene_composition.py`, `test_last_seal_arena_ritual_wiring.py`, `test_end_rift_last_seal_arena_reveal.py`, `test_last_seal_structural_geometry.py` | IMPLEMENTED_UNVERIFIED — server-authoritative seeded 3D scene (bounded `BlockDisplay` fallback, no per-tick viewer packets) plus arena-scale fissure ribbons and the monumental ritual; native top/four-side/close-up frames with and without Iris are NATIVE_BLOCKED |
| V7-51 | No portals of any kind in Last Seal: no decorative/active portal, frame, window, disc, funnel or teleport point; no new damage/status/collision/spawn/coordinate change; Wave 3, approved abilities and the genuine post-victory End portal unchanged — **superseded in part by master §13.1 (2026-11-26): the vanilla star-depth render surface on a fissure floor is allowed as visual material only** | `LastSealArenaReveal`, `LastSealSceneComposer`, `LastSealSceneCompositionPolicy`, `startCurrentLastSealVisuals`, `renderLastSealFissureRibbons`, client `SignedSpellVisuals` + `LastSealWorldMesh.drawCavityFloor` | `test_last_seal_scene_composition.py` (updated: functional portal tokens absent; the fissure floor must use `RenderTypes.endPortal()` and must not place blocks/damage/teleport; composer calls no damage/teleport/status/collision), `test_end_rift_last_seal_arena_reveal.py` | UNIT_PASS — functional portal blocks/frames/teleports stay banned server-side; the §13.1 star-depth surface exists as the client cavity-floor render type (vertex geometry, no blocks), verified at source level; Wave 3 portal layers and the post-victory End portal are untouched |
| V7-52 | Scene state and restore: one defender death changes only its shield/visual, last one triggers exactly one fall; ring to the rim, real throws, continuous paths and protected volumes; victory/defeat/cancel → safe evacuation, fissures close, plates vanish, all blocks restored, exact effect/task cleanup and no second-run residue | `LastSealSceneComposer.stop`, shared Last Seal teardown, `LastSealArenaReveal`, `RestorationSealPolicy`, guardian shield orbit | `test_last_seal_scene_composition.py` (stop on ticker guard + all three external teardown paths), `test_last_seal_construct_reentrancy_runtime.py`, `test_last_seal_arena_reveal.py`, `test_end_rift_last_seal_ring_runtime.py` | UNIT_PASS for ownership/cleanup/fencing; native before/during/after and repeat-run observation is NATIVE_BLOCKED |


## C. Canonical Waves specification — section trace

| Canonical section | Requirement | Owner code | Behavioural evidence | Status |
|---|---|---|---|---|
| §0 | Server authority, lifecycle, event/generation identity, no fake progression | signed bridge, event snapshot, `EndRiftDiagnostic*` | `test_end_rift_wave_adapter_contract.py`, `test_end_event_current_contract.py`, `EndRiftDiagnosticInvariantMonitorTest` | UNIT_PASS |
| §1 | 7-wave topology and win conditions | EndEvent wave machine | wave suites below; prod `cmend status` `READY_FOR_PLAYERS` | UNIT_PASS |
| §1.1 | 10 continuous seconds of rune occupancy; atomic next generation | rune transition runtime, `TransitionRune*Policy` | `TransitionRuneControllerTest`, `TransitionRunePolicyTest` | UNIT_PASS |
| §1.2 | Post-Wave-7 full heal, 30 % of each item's own max durability, one 40 s handoff, one Gateway | `WaveRewardPolicy`, boss handoff | `WaveRewardPolicyTest`, `test_end_rift_cold_restart_boundary_matrix.py` | UNIT_PASS |
| §1.3 | Preserve arena/Core/runes/user blocks; journaled temporary mutations; no invented centre | `HazardMutationJournal`, `LastSealArenaReveal`, site plan | `HazardMutationJournalTest`, `test_last_seal_structural_geometry.py` | UNIT_PASS (native BLOCKED) |
| §2.1–2.4 | Baseline pressure/scaling, ordinary roles, elites, audio/readability, bounded budgets | `WaveScalingPolicy`, `EliteCombatStatsPolicy`, `WavePressurePolicy`, `WaveVisualPolicy` | `WaveScalingPolicyTest`, `BossScalingPolicyTest`, `WavePressurePolicyTest`, `WaveVisualPolicyTest` | UNIT_PASS |
| §3 | Wave 1: three genuine charges, independent custody, owner-only beam/Slowness II, one delivery each | Wave 1 runtime, `CarrierChargePolicy` | `test_end_rift_wave_one_elite_carrier.py`, `test_wave1_*` suites, `test_end_rift_carrier_charge_follows_carrier.py` | UNIT_PASS |
| §4 | Wave 2: 45 s marks (canonical) / 20 s mark + 3 finite groups (master V7), private phantoms, real materialisation | `WaveTwoHuntPolicy`, `WaveTwoStagePolicy`, `WaveTwoPhantomLayoutPolicy` | `WaveTwoHuntPolicyTest`, `WaveTwoStagePolicyTest`, `WaveTwoPhantomMaterializationPolicyTest`, `test_wave2_*` suites | UNIT_PASS (master V7 20 s / 3 groups is the applied profile) |
| §5 | Wave 3: exactly 3 authored portals, ~5 s capture, atomic layer rollback, second-portal Giant once, restart mid-capture | `Wave3Portal*Policy`, portal runtime | `Wave3PortalPolicyTest`, `Wave3PortalSpawnPolicyTest`, `Wave3PortalElitePolicyTest`, `test_wave3_capture_clock.py`, `test_wave3_portal_fold_timeline.py` | UNIT_PASS |
| §6 | Wave 4: ≤6 obelisks, exactly 3 HP, same-origin reflected fireball, one receipt, bounded cadence | obelisk runtime, reflection policy | `test_wave4_obelisk_collapse.py`, `test_wave4_obelisk_live_target.py`, `test_end_rift_wave4_objective_dispatch_once.py` | UNIT_PASS |
| §7 | Wave 5: 5 cycles / 5–10 by roster, safe volumes, real hazard damage, AI hold release, journal restore | `BlackFogTimingPolicy`, `BlackFog*Policy`, fog runtime | `BlackFogTimingPolicyTest`, `BlackFogSafeZonePolicyTest`, `test_wave5_black_fog_adapter.py`, `test_wave5_ai_freeze_ownership.py` | UNIT_PASS |
| §8 | Wave 6: one prisoner, raised sphere, 5/10/15 guard slots, five unique mage deaths, four accumulating attacks, Q/W/E/R, signed control | ritual runtime, `RitualSealCapturePolicy`, sphere policy | `RitualSealCapturePolicyTest`, `test_wave6_channel_admission_runtime.py`, `test_wave6_anvil_*`, `test_end_event_ritual_*`, `test_end_rift_prisoner_*` | UNIT_PASS |
| §9 | Wave 7: allocation 2/3/4/5/20, one-block partitions, four named trials, Echo owner rules, 120 s deadline, restart | `RealitySplit*Policy`, `RealitySplitTrialController`, `EchoDuel*` | `RealitySplitRuntimePolicyTest`, `RealitySplitBarrierPolicyTest`, `RealitySplitTrialSnapshotTest`, `EchoDuelCombatRuntimeAdapterTest` | UNIT_PASS |
| §10 | Shared client presentation, recipient-restricted graphics, no cue spam, correct active 26.3 tree | 26.3 client, `EndRiftBossBarHud`, bridge V4 | `test_end_rift_echo_renders_as_guardian.py`, `test_end_rift_resource_visual_contract.py`, `BossBarMixinTargetTest`, `Wave7ModelAtlasCoverageTest` | UNIT_PASS (native visual BLOCKED) |
| §11 | Persistence/restart/idempotency/cleanup; participant safety | `EventSnapshot`, `EventStateStore`, recovery policies | `test_end_rift_cold_restart_boundary_matrix.py`, `CombatSequenceRestoreTest`, `TransitionRune*Test` | UNIT_PASS |
| §12 | Automated behavioural acceptance, not source strings | whole gate | `tests/RunEndRiftEventChecks.ps1` `GATE_EXIT=0` | UNIT_PASS |
| §13 | Superseded mechanics are not implemented | policy gates | `BossPhaseGatingTest`, `test_end_event_wave6_no_legacy_contract.py`, `test_end_rift_wave7_sandbox_start.py` | UNIT_PASS |
| §14 | Ambiguous numbers delegated to the existing approved config, not invented | config + policies | policy tests pin the approved bounds | UNIT_PASS |

## D. Canonical Guardian/Kagune specification — section trace

| Canonical section | Requirement | Owner code | Behavioural evidence | Status |
|---|---|---|---|---|
| §0 | Authority, one cast at a time, event/generation/boss/target identity | boss runtime, cast fencing | `BossPhaseGatingTest`, `BossCastMobilityPolicy`, `BossSpellVisualCompositionPolicyTest` | UNIT_PASS |
| §1 | Entry after Wave 7 only, real HP, correct spigot max, accepted damage exactly once, crossed thresholds | `BossStartGateway`, `BossHealthPolicy`, `BossRealHealthDamagePolicy` | `BossRealHealthDamagePolicyTest`, `test_end_rift_boss_phase_mutation_and_echoes.py` | UNIT_PASS |
| §2 | Six phases 100/80/60/45/30/20; grounded 1–5, hover above Core in 6; no Rush | `BossPhasePolicy`, `BossFinalSealAnchorPolicy` | `BossPhaseGatingTest`, `BossFinalSealAnchorPolicyTest`, `BossMovementPolicyTest` | UNIT_PASS |
| §3 | Stable pursuit 10–12 s, formation decisions, movement ownership, no random teleport | `BossMovementPolicy`, `BossCastMobilityPolicy`, formation policy | `BossMovementPolicyTest`, `BossGroupAggroPolicyTest`, `test_end_rift_boss_cast_mobility.py` | UNIT_PASS |
| §4 | Authored model and seven clips, real contact markers, commitment | client renderer, `BossAnimationPosePolicy`, generated poses | `BossAnimation*Test`, `CanonicalBossClipContractTest` (all seven clips, exact lengths, artist aliases, staged death clips), `test_kagune_rig_transform_contract.py` | UNIT_PASS (native animation BLOCKED) |
| §5.1 | Swipe with readable windup, one contact volume, no double hit | `BossCloseCombatPolicy` | `test_guardian_melee_runtime.py` (exercises the real close-combat cadence), boss hitbox probes | UNIT_PASS |
| §5.2 | Chest Strike: real chest-origin projectile, launch marker, wall collision, no homing | `ChestBeamPolicy`, `ChestBeamAdmissionPolicy` | `ChestBeamPolicyTest` (333 checks), `ChestBeamAdmissionPolicyTest` | UNIT_PASS |
| §5.3 | Ground Slam at the authored contact marker, full long clip, one bounded area hit | slam runtime | `WardenSlamTriggerPolicyTest`, boss slam probes | UNIT_PASS (native BLOCKED) |
| §5.4 | Edge Volley: exactly FIVE salvos, allowed phases RIFT/OVERLOAD/RAGE, safe teleport, 60–90 s | `BossEdgeVolleyPolicy` | `BossEdgeVolleyPolicyTest` | UNIT_PASS |
| §5.5–5.6 | Delayed fireballs, arrow ring/storm | boss spell runtime | `BossSpell*PolicyTest`, `SpellVfxLodPolicyTest` | UNIT_PASS |
| §5.7 | Skeleton pillars, blindness/slowness/small explosions, pillar dies with skeleton, never a boss shield | pillar runtime | `BossPillar*` / skeleton pillar probes | UNIT_PASS |
| §5.8 | Optional Wall Smash only if approved, never during Inferno | `ArenaInfernoPolicy.allowsConcurrent` | `test_phase4_infernal_wiring.py` | UNIT_PASS |
| §5.9 | Exactly-once 50 % repel, durable, 3 s darkness + 5 s slowness, no replay | repel runtime + durable receipt | `BossRepelPolicyTest`, cold-restart matrix | UNIT_PASS |
| §5.10 | Inferno: **temporary** 400-tick magma, journal, capped wear/ignition, warned vents, no sector puzzle | `InfernoArenaLifecyclePolicy` (`BASELINE_DURATION_TICKS=400`), `ArenaInfernoPolicy` | `InfernoArenaLifecyclePolicyTest`, `ArenaInfernoPolicyTest`, `InfernoSceneryPolicyTest`, `InfernoMobWindowPolicyTest` | UNIT_PASS; native 2026-12-06 sandbox: real 3806-cell magma/journal applied (`infernoMagma=2142`) with steam vents, then `journal=RESTORED entries=3806` on cleanup (frames 18–20). The 400-tick auto-expiry was not exercised because the sandbox boss runs in a non-BOSS_ACTIVE harness state — see §F |
| §6.1 | LAST_SEAL hover above Core, grounded hitbox, real combat responses | `BossFinalSealAnchorPolicy`, `BossFinalSealBarrierPolicy` | `BossFinalSealAnchorPolicyTest`, `test_cocoon_fall_adapter_runtime.py` | UNIT_PASS |
| §6.2–6.3 | Three distinct Kagune roles; one shield per living defender; individual 90 active-second respawn; 15 s vulnerability | Kagune runtime, `GuardianRespawnPolicy` | `test_tentacle_guardian_role_separation.py`, `test_guardian_respawn_recovery_adapter.py`, `test_guardian_warning_restart_runtime.py` | UNIT_PASS |
| §6.4 | Shield from living slots; no regen in zero-guardian window; permanent regen off after first total wipe | shield/regen policy | `test_guardian_live_shield_adapter.py`, `test_end_rift_sky_hail_and_guardian_permanence.py` | UNIT_PASS |
| §6.5 | Ambush Kagune: 100 % grab for a valid committed target, hold, safe throw, one damage-bearing hit, safe cancellations | `TentacleGuardianPolicy`, `TentacleThrowPolicy` | `TentacleThrowPolicyTest`, `TentacleGuardianPolicyTest`, `test_end_rift_tentacle_hold_release.py`, `test_tentacle_hold_admission.py` | UNIT_PASS |
| §6.6 | Small Kagune: melee only, no grab/throw/shield/slot/90 s clock, finite, removed on boss death | `SmallKagunePolicy` | `SmallKagunePolicyTest`, `test_end_rift_small_kagune_wiring.py`, `test_small_kagune_*` | UNIT_PASS |
| §7 | Source model, twelve clips, continuous rig, active 26.3 renderer, action markers | `EndRiftTentacleRig` (26.3 tree), importer | `KaguneModelImporterTest`, `EndRiftTentacleAnimatorContractTest` (all twelve clips and the grab/hold/throw mapping), `TentacleRigTransformPolicyTest`, `test_kagune_rig_transform_contract.py`, `test_end_rift_kagune_importer.py`, `test_kagune_family.py` | UNIT_PASS (native model BLOCKED) |
| §8.1 | Official victory path, exactly-once defeat, 2 s `Dying2`, no attackable boss during death | `commitOfficialBossDefeat`, `BossDefeatCinematicPolicy` | `EndRiftVictoryCoordinatorPolicyTest`, `VictorySagaRecoveryPolicyTest` | UNIT_PASS |
| §8.2 | Durable rewards: one shard each winner, independent 30 % cloak, return stone, XP/material policy, pending/offline/full inventory | `issueVictoryRewards`, `EventRewardIdempotencyPolicy` | `EventRewardIdempotencyPolicyTest`, `ArtifactRewardServiceContractTest` | UNIT_PASS |
| §8.3 | Mandatory global End unlock via WorldCore, durable, stale redirects rechecked | `worldAccessService.setEndEnabled` | `test_victory_world_access_readback_runtime.py`, `test_end_rift_cold_restart_boundary_matrix.py` | UNIT_PASS (real non-OP passage NATIVE_BLOCKED) |
| §8.4 | Physical gate only with real verified geometry; no invented coordinates | gate runtime | `test_end_rift_cold_restart_boundary_matrix.py` gate snapshot recovery | PARTIAL (portal room coordinates BLOCKED-OWNER) |
| §8.5 | Shard/return behavior and cooldowns preserved | artifacts integration | `ArtifactNewItemsPolicyTest`, reward suite | UNIT_PASS |
| §8.6 | Post-victory cleanup and memorial once | cleanup + `CoreMemorialStore` | `CoreMemorialLedgerPolicyTest`, `test_end_rift_objective_cleanup_barrier_contract.py` | UNIT_PASS |
| §9 | Recovery/security: cold restart, cancellation matrix, no bypass of signed V4 | signed bridge, recovery policies | `test_end_rift_cold_restart_boundary_matrix.py`, `ValidateCopiMineClientBridge*` suites | UNIT_PASS |
| §10 | Executable acceptance with real adapter paths, not string checks | gate | `GATE_EXIT=0` | UNIT_PASS |
| §11 | Supersessions: no Rush, no sector Inferno, no instant chest rectangle, no permanent Kagune death | gates | `BossPhaseGatingTest`, `InfernoArenaLifecyclePolicyTest`, `test_tentacle_guardian_role_separation.py` | UNIT_PASS |

## E. Recorded conflicts and how they were resolved

1. **Wave 2 profile.** The canonical §4 requires 45 s marks and at least two
   periods; the 2026-10-31 contract and master V7 §20.3 require a 20 s mark, all
   players marked, three finite groups, and no Phantom. Master V7 is the newest
   owner directive, so the shipped profile is the 20 s / three-group one
   (`WaveTwoHuntPolicy.MARK_ROTATION_MILLIS = 20_000`). The canonical 45 s
   test remains in the tree as documented reference.
2. **Wave 5 cycle count.** Canonical §7 says exactly 3 cycles; the 2026-10-31
   contract says 5; master V7 says 5–10 from the frozen roster. The shipped
   profile is `BlackFogTimingPolicy`: `MIN_CYCLES=5`, `CYCLE_COUNT=10`,
   `cycleCount(players)` interpolating the roster.
3. **Wave 7 topology.** Canonical §9 allows concurrent rooms for 4+; the
   2026-10-31 contract and master V7 require sequential trials on one arena.
   The shipped profile is sequential
   (`RealitySplitChamberController.beginOpenArena`, `beginWave7`).
4. **Inferno permanence.** An earlier compaction summary said "permanent
   inferno 45 %→30 %". The master V7 §10.3 and
   `docs/end-rift/2026-11-11/MASTER_REBUILD_CONTRACT.md` §14.4 explicitly
   define a temporary ~400-tick (20 s) inferno inside OVERLOAD 45–30 %, "not
   permanent map corruption". The 45→30 band is the phase ownership in
   `BossPhasePolicy` (`safeMax*0.45` … `safeMax*0.30`), not a literal permanent
   burn. The code matches the written spec; no permanent magma was added.
5. **Victory coordinator.** Master V7 §20.12/§21.3: the live machine is
   `victoryStep` (`prepareOfficialBossDefeat` → … → `setEndEnabled` →
   `VICTORY_COMPLETE`); `EndRiftVictoryCoordinatorPolicy` has no runtime call
   and is a pure reference model. No second source of truth was introduced.

## F. Blocked and open items (never reported as passes)

### F.1 Audit of every `PARTIAL` row — 2026-11-29

| Row | What was missing | Action taken | Remaining blocker |
|---|---|---|---|
| V7-15 | Optional Wave 7 V4 source-art ZIP not integrated | Re-verified the shipped 26.3 Warden/Archmage/Marksman rigs and atlases: `Wave7ModelAtlasCoverageTest` proves every baked face sits on painted atlas texels; bars/icons and the absent Echo bar are covered by the HUD asset suites. No code gap remained. | `BLOCKED-ASSET` `CopiMine_Wave7_V4.zip`; native visual check |
| V7-47 | Native 32+ dungeon load never measured | Dungeon contract suites and prod `cmdungeon status` (6 rooms / 1 airlock / 10 spawns / 0 problems) are green; no real 32-player session exists on this workstation. | Native load session |
| V7-48 | Native p50/p95/p99 load and FPS numbers | Release/artifact evidence is complete (`GATE_EXIT=0`, `SHA256SUMS`); the packet model is explicitly labelled `SYNTHETIC_MODEL`, not a substitute for real logs. | Native load session |
| Canon §10 | Presentation treated as server-authoritative-only | Added the active-26.3 `Wave7ModelAtlasCoverageTest` reference and reclassified as `UNIT_PASS`: recipient-restricted graphics, HUD and the correct client tree have behavioural tests. | Native visual check |
| Kagune §4 | Seven-clip durations and alias resolution were only indirectly covered | Added `CanonicalBossClipContractTest`: exact authored lengths (4.0 / 2.0417 / 3.0 / 1.0 / 2.0 / 4.0417 / 9.0417 s), `Idle`/`Running2`/`Swipe2`/`Hurt2`/`Dying2`/`udar_iz_grudi`/`udar_po_zemle2` aliases, and the staged 3/4/3 s death clips with proof they are not frozen. | Native animation check |
| Kagune §7 | Twelve-clip contract and grab/hold/throw mapping were only partly asserted | Added `EndRiftTentacleAnimatorContractTest`: all twelve authored lengths, every server gameplay state resolves, and THROW/HOLD/GRAB_SUCCESS are three distinct gestures with the authored `trow` duration. Existing `TentacleRigTransformPolicyTest` covers the continuous-rig transform order. | Native model check |
| Kagune §8.4 | Physical gate has no verified standable coordinates | Not implementable without inventing coordinates; global End unlock through WorldCore is implemented and tested. | `BLOCKED-OWNER` coordinates |

Full owner-facing list: `docs/end-rift/V7_OWNER_DECISIONS_AND_ASSETS_RU.md`.

- `NATIVE_BLOCKED`: on-screen VFX, model continuity, HUD, animation and audio
  acceptance. The owner playtest through `D:\Desktop\connect_server.bat` is the
  only acceptance path. Compilation and tests are not visual proof.
- `BLOCKED-OWNER`: portal-room coordinates. The configured point
  `CopiMine_the_end 0.5,80,0.5` is not standable and no real portal blocks were
  found near the arena. The spec forbids inventing coordinates.
- `BLOCKED-ASSET`: V7-15 Wave 7 V4 asset integration. `CopiMine_Wave7_V4.zip`
  is not present on this workstation; the owner must supply it.
- Owner-tunable parameters with a defensible implemented default (not silently
  promoted to final balance): exact epic-death markers inside the 12–20 s
  window (V7-41), ceremony staging details and 3D reward presentation (V7-45),
  energy-seal visual density/duration (V7-43), Archmage low-HP cadence, Rage
  Echo inbound-damage mode, and the cooperative-technique repertoire. The firm
  §20.12/§21 requirements (epic final, animated rewards, safe evacuation and
  boundary) are implemented, not rolled back.
- `BLOCKED`: native load profiling at 2/5/10/11/20 players and 32+ in the
  dungeon. Only the deterministic synthetic packet model exists and is labelled
  `SYNTHETIC_MODEL`.

## G. Deployment evidence of this release

- Branch `codex/end-rift-v7-phase6`, audit commit
  `50e8c723473049762ac1f2d0a19690ec35b1a072`. The EndEvent runtime source is
  unchanged since `62e7c2fa`; later commits are the client rebuild, the clip
  contract tests and documentation.
- Installed `CopiMineEndEvent.jar` SHA-256
  `57304128fa82ff5b910213d2ce7c0cda8ab3dabb01fc27fc001acf728b83dce6`
  (2,724,510 bytes), confirmed on production with `sha256sum`.
- Required client `CopiMineClient-0.1.5+26.3.jar` 30,709,949 bytes, SHA-512
  `d85fe60629bbb63aa96c531fe1b1e560093e6eb35c2104fc349be685cb28393e93e856d75066d268937d00dc6c51469bdbf1f0924746d168e9ab1cce8e4bd248`.
- Service `copimine-game.service` active; port 25565 listening; prod probes:
  `state=READY_FOR_PLAYERS`, arena `[2014,71,2014]..[2082,111,2082]` volume
  195201, gate `RESTORED`, wave 0, admission ready, `cmdungeon` 6 rooms /
  1 airlock / 10 spawns / 0 problems, `invariants failures=0`.
- Review bundle:
  `/opt/copimine-game/code-uploads/20261129-end-rift-v7-50e8c723/` with source
  archive, git log/stat, `MANIFEST`, `SHA256SUMS`, jars and the pinned client.

Playtest entry: run `D:\Desktop\connect_server.bat`, then follow
`docs/end-rift/V7_OWNER_ACCEPTANCE_GUIDE_RU.md` §12/§13.

## H.1 V7-79 … V7-92 (master §24.4 audit of 2026-12-06)

The master revision of 2026-12-06 (SHA-256 `c2d284cb…542a7e`, 392 550 B) adds
the audit A01–A13 and its checks V7-79…V7-92. They refine V7-01…V7-78, they do
not replace them. The evidence registry is in
`V7_ACCEPTANCE_LEDGER.md`, section “Аудит §24”; this table only maps each
identifier to its owner code and probe.

| ID | Audit | Owner code | Automated evidence | Status |
|---|---|---|---|---|
| V7-79 | A01 — W7 stage advance does not advance | `Wave7StageAdvance` adapter, `runtime/RealitySplitTrialController` | `tests/test_wave7_stage_advance_adapter.py` | `UNIT_PASS`; live corners `OWNER_TEST_REQUIRED` |
| V7-79 | A13 — W7 sector bounds are half-open | `Wave7EchoDuelCellPolicy.coreOwns` / `closedSectorOf` / `allowsSharedRegionAccess` | `Wave7EchoDuelCellPolicyTest`, `tests/test_wave7_stage_advance_adapter.py` | `UNIT_PASS`; live corner `OWNER_TEST_REQUIRED` |
| V7-80 | A02 — the bridge re-announces a bigger region after the hall opens | `domain/EndEventTransferVolumePolicy`, `LastSealArenaReveal` | `EndEventTransferVolumePolicyTest` (18), `tests/test_end_event_bridge_transfer_volume.py`, `tests/test_end_rift_bridge_reassertion_contract.py` | `UNIT_PASS`; reconnect `OWNER_TEST_REQUIRED` |
| V7-81 | A05 — the cocoon grab never fires | `domain/BossPhasePolicy` pool + `bossActionAvailable` admission | `tests/test_end_rift_last_seal_grab_admission.py`, `BossPhaseGatingTest`, `tests/test_boss_ai_polish.py` | `UNIT_PASS`; live grab `OWNER_TEST_REQUIRED` |
| V7-82 | A04 — the forge opens outside the main tower | `runtime/RiftRamEncounter` forge refresh | `tests/test_end_rift_forge_main_tower_admission.py` | `UNIT_PASS` |
| V7-83 | A03 — the chest beam runs twice | `domain/BossCastTimelinePolicy`, `domain/ChestBeamPolicy`, `CopiMineEndEvent.ownsResolvedTimeline` | `ChestBeamPolicyTest` (527), `tests/test_end_rift_chest_beam_timeline.py`, `tests/test_end_rift_chest_beam_admission_ledger.py` | `UNIT_PASS` (timeline core); restart `OWNER_TEST_REQUIRED` |
| V7-84 | A06 — the marksman has three movement owners | `domain/WaveSixPillarSkeletonPolicy`, `runtime/RiftRamEncounter` restore | `tests/test_end_rift_pillar_skeleton_modes.py` | `UNIT_PASS`; live restart `OWNER_TEST_REQUIRED` |
| V7-85 | A07 — lava leaves no way out | `domain/WaveSixForgePolicy.settle/cells/depthAt` | `WaveSixForgePolicyTest` (69), `tests/test_end_rift_forge_escape.py` | `UNIT_PASS`; survival escape `OWNER_TEST_REQUIRED` |
| V7-86 | A08 — the W6 AI guard runs for every entity | `CopiMineEndEvent.isWaveAiCombatEntity` inside the numbered-wave branch | `tests/test_wave6_converted_arrow_runtime.py`, `tests/test_wave_coordinator_fog_lifecycle.py` | `UNIT_PASS` |
| V7-87 | A09 — the Ram's armour is drawn twice | `CopiMineEndEvent.syncRiftRamArmorOwner`, `runtime/RiftRamEncounter` panels | `tests/test_end_rift_ram_armor_single_owner.py` | `UNIT_PASS`; seven stages live `OWNER_TEST_REQUIRED` |
| V7-88 | A10 — seal runes appear over a sandbox wave | `CopiMineEndEvent.maintainRitualVisuals` gate | `tests/test_end_rift_pad_sandbox_fence.py` | `UNIT_PASS` |
| V7-89 | A11 — the Kagune throw lands short or toward the boss | `domain/TentacleThrowPolicy.carriesTargetAway` | `tests/test_end_rift_tentacle_throw_direction.py` | `UNIT_PASS`; live throw `OWNER_TEST_REQUIRED` |
| V7-90 | A12 — the Parabellum overload ring does not fire | `CopiMineEndEvent.tickOverloadSignatureCasts` (fire-ring signature + forge ledger), `domain/BossSignatureCastGatePolicy`, `domain/RiftFireRingPolicy` | `tests/test_boss_edge_volley_runtime.py`, `tests/test_phase4_infernal_wiring.py` | `UNIT_PASS` (ledger); the live ring now runs on 240 t cooldown, twice at most (`OWNER_TEST_REQUIRED`) |
| V7-91 | A12 — the boss forge never arms | `CopiMineEndEvent` overload forge ledger (`OVERLOAD_FORGE_FIRST_REQUEST_TICKS=480`, max 2 casts) | `tests/test_end_rift_overload_forge_event.py` | `UNIT_PASS`; live forge `OWNER_TEST_REQUIRED` |
| V7-92 | A12 — the Ram forge and the boss forge are different events | `domain/WaveSixForgePolicy` (W6) vs `CopiMineEndEvent` overload forge | `WaveSixForgePolicyTest`, `tests/test_end_rift_overload_forge_event.py` | `UNIT_PASS` (they share only the name) |

Also in the §24 revision: the specification table in §0 of this document now
names the 2026-12-06 master (`c2d284cb…542a7e`, 392 550 B); the 2026-11-26 row
stays for history. `V7_CHECKLIST.md` carries the same identifiers; it is the
short checklist, the evidence lives in the ledger.

The two ledgers really are separate code: the ring spends one receipt bit per
`OVERLOAD_FIRE_RING_THRESHOLDS` entry (two) behind `RiftFireRingPolicy.mayCast`,
the forge keeps `infernalForgeCasts` against `OVERLOAD_FORGE_FIRST_REQUEST_TICKS`
and logs `BOSS_SPELL_INFERNAL_FORGE`, and the Wave 6 Ram forge is
`WaveSixForgePolicy` alone. `tests/test_phase4_infernal_wiring.py` pins the
budgets (480 / 2 / two ring events) and `tests/test_end_rift_overload_forge_event.py`
drives the forge clock.

## H. V7-53 … V7-78 (previously missing identifiers)

The master's §18.6 summary table carries **78** identifiers. Earlier revisions of
this matrix stopped at V7-52, so 26 requirements had no trace. They are listed
here with the owner code and the automated evidence that exists today. Every
native/visual cell is `BLOCKED` until the owner playtest: no screenshot, video,
frame-time or gameplay claim in this table is a measurement.

| ID | Requirement (master §18.6) | Owner code | Automated evidence | Status |
|---|---|---|---|---|
| V7-53 | W6 recoverable swarm/site: legal mob envelope, zero-width regression, invalid site rejected, alternative spawn, finite debt, 7 contacts / 5 releases, restart at each boundary, Ram survives display loss | `runtime/RiftRamEncounter`, `domain/RiftRamPillarRosterPolicy`, `swarmVolumeFree` | `test_rift_ram_charge_permit_runtime.py`, `test_rift_ram_skeleton_restore_runtime.py`, `RiftRamPillarRosterPolicyTest` | PARTIAL — policy/receipts unit-tested; live 7-contact run BLOCKED |
| V7-54 | W6 rig and movement: 7 plate stages, custom texture/material/UV, run and turn, no backward/sideways locomotion, charge direction matches contact, restart/rebind | `runtime/RiftRamEncounter` armor/anim state (torn plate keeps its own display and flies), `domain/RiftRamPolicy` (seven joint sections, shed velocity, arc/floor/skid, tumble, debris cap, chain jolt), client `RiftRamArmorGeometry.animate` + `RiftRamArmorAnimationPolicy` (reaction + stage rattle, absolute poses) | `RiftRamArmorShedPolicyTest` (473 checks, in the gate), `RiftRamArmorGeometryTest`, `RiftRamArmorAnimationPolicyTest`, `test_rift_ram_runtime.py`, `test_rift_ram_skeleton_restore_runtime.py` | IMPLEMENTED_UNVERIFIED — the seven-stage shed physics and the client reaction are unit-pinned; native close-up of the break/tumble/landing BLOCKED |
| V7-55 | Ordinary and main towers: height/base/body, 3D rocks and real impact sites, cannon recoil/core/explosion, three disable stages, separate skeleton support | `runtime/RiftRamEncounter` tower roster, `domain/WaveSixTowerPolicy`, `RiftRamPolicy` | `WaveSixTowerPolicyTest`, `test_end_rift_wave_six_tower_runtime.py`, `test_end_rift_wave_six_runtime_contract.py` | PARTIAL — four tiers, four warned cannons with visible core/recoil/AoE and the 1/2/3 stage ladder are in the runtime and pinned by tests; a warned volley can no longer be lost when the forge rescue skips its release tick (`WaveSixTowerPolicy.cannonReleaseDue`, gate `PASS (56 checks)`); native 2026-12-06 sandbox run: live HUD stepped 7→5 plates and 1/5→3/5 pillars with two real `END_RIFT_RAM_PILLAR_COLLIDER_CLEARED` events, and the ram carried its seven plate markers; the shed-flip/landing frames are still BLOCKED (`V7_ACCEPTANCE_LEDGER.md` §Native sandbox run, finding N-07) |
| V7-56 | Fortifications: default 5 / hard cap 6 with reservations, wall and tower construction, no build in a committed path, auxiliary collision stops a charge with no credit, wall expiry, stage-2 disable, restart residue | `domain/WaveSixTowerPolicy`, `CopiMineEndEvent.placeWaveSixStructure`, `RiftRamEncounter` construction yard | `WaveSixTowerPolicyTest`, `test_end_rift_wave_six_tower_runtime.py`, `test_rift_ram_charge_permit_runtime.py` | PARTIAL — walls/turrets are real journaled blocks (`RIFT_STRUCTURE`) with the 5/6 budget, telegraph, expiry, shatter-without-credit and boot recovery; native 2026-12-06 sandbox run retired two pillars in-world (`restored=176` each) and the bare-arena ram walk-off failed closed with `RIFT_RAM:ravager-outside-arena`; route/geometry capture still outstanding |
| V7-57 | Lava relief: real preflight depth, main/branch network, bridges, bounded flow, original and owned BlockData, stage growth, restart at each stage, bitwise restoration | `domain/WaveSixForgePolicy`, `runtime/RiftRamEncounter` forge terrain, `WaveSixTowerPolicy.onForgeSurface`, `HazardMutationJournal.isRiftForgeMutation` | `WaveSixForgePolicyTest`, `WaveSixTowerPolicyTest`, `test_end_rift_wave_six_tower_runtime.py` | PARTIAL — the managed surface is replaced by real carved trenches (`LAVA` blocks), three lava lakes and three bridges with 5 channels/8 branches and fail-closed boot recovery; in-world depth/route capture BLOCKED. Details in §J |
| V7-58 | Tower marksman: three modes, two charge stages / three hail volleys, honest projectile counts, ceiling, LOS, tells, bounded AoE, visible arrow rig, fall after third impact and active ground AI | `domain/WaveSixPillarSkeletonPolicy` (`ArrowKind`, hail/rupture), marksman runtime in `RiftRamEncounter` / `CopiMineEndEvent`, `domain/wave7/Wave7MarksmanDefenderPolicy` | `WaveSixPillarSkeletonPolicyTest` (516 checks), `test_wave6_pillar_skeleton.py`, `test_rift_ram_bone_rain_runtime.py`, `Wave7MarksmanDefenderPolicyTest` | PARTIAL — §6.7 rotation and both hail stages are implemented with explicit arrow kinds; all three attacks remain visual BLOCKED. Details in §J |
| V7-59 | W7 transition and cleanup: both observed failures in survival, vanilla + custom gear, all party sizes, missing profile/bridge, death/quit/reconnect, spawn/save refusal, exactly one actor, no stale Warden bar, no real item copies | `runtime/wave7/*` adapters, `Wave7TrialRoutePolicy`, sequential advance receipts | `test_wave7_stage_advance_adapter.py`, `test_wave7_miniboss_pose.py`, `test_tentacle_guardian_role_separation.py` | PARTIAL — advance-once and recovery receipts unit-tested; live reconnect matrix BLOCKED |
| V7-60 | Warden combat: real hits on 12×10 and R10, exact edges/vertical/cover, honest dodge, accepted native damage, no double hits, chase/return, no permanent stun | Warden runtime, 06.12 working profile | `WardenV5CombatPolicyTest` (incl. `warningsOutlastOrdinaryEscapes`), `WardenSlamTriggerPolicyTest`, `Wave7WardenCombatPolicyTest`, `test_warden_v5_runtime.py` | PARTIAL — geometry, admission and the walking-escape audit unit-tested; native damage BLOCKED |
| V7-61 | End-to-end W6→W7→Guardian: mandatory deaths and 7+5 receipts, W6 cleanup and original arena, 10 s runes, full W7 route, 30% repair/full heal/40 s transition, stop and repeated run | sequential wave runtime `CopiMineEndEvent` | `test_wave7_stage_advance_adapter.py`, `test_warden_v5_runtime.py`, `test_victory_world_access_readback_runtime.py`; full suite green is the regression gate | PARTIAL — no live full-run yet, BLOCKED |
| V7-62 | Four phases and HP: 70/50/30 thresholds, 6000/7500/10000/15000/20000 scale, migration, no HUNT/RAGE, legal large hit, frozen roster, restart, no post-cocoon regeneration | `BossPhase.forHealth`, `BossScalingPolicy`, `BossPhasePolicy` | `test_boss_scaled_health_authority.py`, `BossRealHealthDamagePolicyTest`, `test_end_rift_boss_phase_mutation_and_echoes.py` | AUTOMATED — thresholds/scale/crossing verified in the local gate; live HUD OBSERVED 2026-12-02 (`6 000/6 000` → RIFT `4 140` → OVERLOAD → LAST_SEAL `1 740`, see §K) |
| V7-63 | Real damage on carrier and Interaction proxy: same legal result with weapon/profile, distinct attacks, shield/immune/LOS/dedupe, real HP and HUD in every ground stage, no systematic 1 HP | `BossDamagePolicy`, `BossRealHealthDamagePolicy`, official lethal-hit adjudication | `BossDamagePolicyTest`, `BossRealHealthDamagePolicyTest`, `EventRealHealthDamagePolicyTest`, `test_boss_phase_damage_transaction_adapter.py`, `test_end_rift_boss_damage_acceptance.py` | AUTOMATED — transaction arithmetic and dedupe unit-tested; the 1 HP live symptom needs the native weapon test, BLOCKED |
| V7-64 | Awakening: −30% locomotion, heavy steps/wind-ups, separation knockback ×3 real distance, vanilla red hurt without frequent kneel, no combat title/subtitle/actionbar | boss ground-handler in `CopiMineEndEvent`, `BossKnockbackPolicy` | `test_end_rift_stage1_lifecycle_contract.py` (no `sendTitle`/`sendActionBar` from the announce helpers), `test_phase4_infernal_wiring.py` | PARTIAL — silence and wiring unit-tested; locomotion/knockback distance BLOCKED |
| V7-65 | RIFT geysers: frequent simultaneous 3×3/4×4, round super Ø16, band, identical hit/visual/terrain masks, ceiling, safe paths, cleanup, no starvation by an unplaceable super | `Footprint.SUPER`, `RiftFractureEruptionPolicy`, `SequentialGeyserWavePolicy` | `test_v7_super_geyser_footprint.py`, `RiftFractureEruptionPolicyTest`, `SequentialGeyserWavePolicyTest` | AUTOMATED — footprint/height/sequencing unit-tested; observed cast frequency BLOCKED |
| V7-66 | Whole legal square burns through OVERLOAD 80/20 with connected safe paths, fire ring and Forge during the active environment, finite assistants, separate queues, cancellation, exact restore | `InfernoSurfacePolicy`, `InfernoArenaLifecyclePolicy`, `arenaInferno`, `heatedInfernoCells` | `ArenaInfernoPolicyTest`, `InfernoArenaLifecyclePolicyTest`, `test_end_rift_inferno_phase_ownership.py`, `test_end_rift_inferno_front_runtime.py` | PARTIAL — static hot/safe sets unit-tested; measured in-world coverage BLOCKED |
| V7-67 | Full round scene §13: native End visual material in fissures without teleport, 6–8 doubled defenders with 200–1000 HP, real hitboxes and red flash, looping animation, attacks, grab and throw, four cocoon spells | `TentacleGuardianPolicy`, `TentacleScalingPolicy`, `TentacleController`, `LastSealSceneCompositionPolicy` | `TentacleGuardianPolicyTest`, `TentacleScalingPolicyTest`, `test_tentacle_guardian_role_separation.py`, `test_last_seal_scene_composition.py` | PARTIAL — per-guardian HP (200→1000) and the 6/7/8 shield profile are enforced in the JVM probes (2026-11-30); the doubled ~9–10-block model is implemented in `EndRiftTentacleWorldScalePolicy` + the matched carrier envelope and proven by unit probes (2026-11-30), while every visual detail and the native frames remain BLOCKED |
| V7-68 | Cocoon chest beam: real chest origin, whole path readable without shaders, 400 t emission / 2400 t cooldown, real hit and cover, target/cancel/restart release ownership, no invisible damage | `CocoonBeamPolicy`, `ChestBeamPolicy.mayCast`/`trackToward`, `CopiMineEndEvent` beam admission | `CocoonBeamPolicyTest`, `test_end_rift_chest_beam_core_stage_guard.py`, `test_end_rift_chest_beam_admission_ledger.py`, `test_chest_beam_family.py` | PARTIAL — duration/cooldown/clipping unit-tested, and a fired lane can no longer be re-aimed and refuses a lethal inferno overlap (§J); 20 s render BLOCKED |
| V7-69 | Last shield → same UUID → central landing → correct final model/texture/HUD → real ×1.5 damage with no regeneration, shields, Kagune, helpers or copies, progressive decor destruction, no leash teleport, outcome and restore | `BossFinalSealAnchorPolicy`, `CocoonFallPolicy`, final-duel handler | `BossFinalSealAnchorPolicyTest`, `BossFinalSealBarrierPolicyTest`, `test_cocoon_fall_adapter_runtime.py`, `test_end_rift_cocoon_contract.py` | PARTIAL — landing anchor and multiplier unit-tested; landing/duel visual BLOCKED |
| V7-70 | Combined HP and ground-fight contract: scale, thresholds, real weapon damage, post-cocoon ×1.5 once, no regen, HUD, restart, −30% opening movement, ×3 separation, vanilla red hurt | as V7-62/63/64 | `test_boss_scaled_health_authority.py`, `BossRealHealthDamagePolicyTest`, `test_end_rift_stage1_lifecycle_contract.py` | PARTIAL — arithmetic verified; live HUD OBSERVED 2026-12-02 (§K), live weapon-damage feel still BLOCKED |
| V7-71 | Combined RIFT/OVERLOAD contract: geyser frequency and band, identical masks, full-floor 80/20 inferno, both rare signatures and finite assistants during burning | as V7-65/66 | `test_v7_super_geyser_footprint.py`, `ArenaInfernoPolicyTest`, `test_end_rift_inferno_phase_ownership.py`, `test_boss_ai_polish.py` (assistant selection) | PARTIAL — selection/inference unit-tested; in-game observation BLOCKED |
| V7-72 | 12–16 s physical reveal, composition of the whole round arena, large objects and real relief/fissures, native End visual in the depths with no portal block, authored main/fallback placements, full client render | `LastSealArenaReveal`, `LastSealSceneComposer`, `LastSealSceneCompositionPolicy` | `LastSealSceneCompositionPolicyTest`, `test_last_seal_scene_composition.py`, `test_end_rift_last_seal_arena_reveal.py` | PARTIAL — plan/admission unit-tested; top/edge/four-side/close-up frames BLOCKED |
| V7-73 | Permanent defenders: 6–8 slots with intermediate HP scale, ≥200 and 1000 at 20 players, doubled model, real multipart hitboxes, legal damage on reachable parts, red flash, anti-spam, no chain stun, seamless loop, every attack executes, shield destroyed once | `TentacleScalingPolicy`, `TentacleController`, `TentacleAnimationPolicy` | `TentacleScalingPolicyTest`, `TentacleGuardianPolicyTest`, `TentacleControllerTest`, `TentacleAnimationPolicyTest`, `TentacleGuardianLayoutPolicyTest` | PARTIAL — the 200→1000 per-defender pool and the 6/7/8 band are enforced by JVM probes; the doubled model is implemented in the client role scale + matched server envelope (2026-11-30); four-section multipart hitboxes are deployed and a real client swing reaches each section (2026-12-01); red hurt flash and the continuous idle loop remain BLOCKED; the attack family and victim are now chosen from live distance, sidestep, local cluster, the heavy-contact lease and real boss-damage threat instead of a fixed counter/UUID wheel (`chooseAttack`/`selectTarget`, `SituationalGuardianProbe`), with native strike frames still BLOCKED |
| V7-74 | Defender grab: evade window, hold not interrupted by an ally hit, release on owner/player death, quit, world change, cancel and cocoon break, high long throw to the rim with one landed damage, no double fall damage, no instant regrab | `TentacleThrowPolicy`, `TentacleAnimationPolicy` (HOLD 44 t), grab ownership in `TentacleController` | `TentacleThrowPolicyTest`, `TentacleAnimationPolicyTest`, `TentacleControllerTest` | PARTIAL — trajectory/landing, the 2.2 s hold and release rules unit-tested; live grab/throw BLOCKED |
| V7-75 | Four cocoon spells only: 400/2400 beam, abrupt 5×5 eruption with launch, three ring waves and scattered ordinary strikes without launch or grab; defender actions independent; no fifth old spell; cancel and restart correct | `CocoonBeamPolicy`, ring/eruption runtimes, `BossPhasePolicy` pools | `test_end_rift_cocoon_contract.py`, `test_chest_beam_family.py`, `test_end_rift_last_seal_ring_runtime.py`, `test_boss_ai_polish.py` | PARTIAL — pool is now exactly the three pooled cocoon casts plus the separate 400/2400 beam subsystem; the old fifth casts are proven out of the pool by JVM probes (2026-11-30); readiness now tightens with the destroyed-defender share (≤30 %, 60-tick floor, ring limit 2 intact) and logs `RIFT_LAST_SEAL_CAST pressure=… destroyed=… roster=…`; the four spells observed natively remain BLOCKED |
| V7-76 | Ring: three waves to the rim, changing two-block gaps, stable ids and angles, smooth without flicker, visual equals contact, ~5-block launch with headroom, one hit per cast, ceiling/rim/fall checks | ring runtime + `RingStabilityPolicy` | `test_end_rift_last_seal_ring_runtime.py`, `CocoonBeamPolicyTest` | PARTIAL — angular stability and gap geometry unit-tested; launch apex BLOCKED |
| V7-77 | Last shield → collapse → central landing of the same UUID → correct final texture/HP/HUD → vulnerable fight without Kagune/helpers/copies/regen → staged destruction by HP → victory, death, rewards, square restored, no leaked state | `BossFinalSealAnchorPolicy`, victory/restoration runtime, `RestorationSealPolicy` | `test_victory_world_access_readback_runtime.py`, `EndRiftVictoryCoordinatorPolicyTest`, `VictoryCeremonyPolicyTest`, `RestorationSealPolicyTest` | PARTIAL — readback and one-shot victory unit-tested; final duel/rewards visual BLOCKED |
| V7-78 | Actual four-phase survival completion without force-phase or admin gear at 2/5/10/11/20 (solo diagnostic separate), ~6–9 min at five players, DPS/frame-time/MSPT/packet/entity measurements, stop/all-dead/restart per substage, all independent W1–W7 and victory contracts preserved | whole event runtime | `build/tools/run_full_pytest.ps1` (CI contract suite) plus the gate; no synthetic substitute is accepted for the timing/duration rows | BLOCKED — needs the owner's survival playtest through `D:\Desktop\connect_server.bat` |

## I. Native run 2026-12-01 (commit `a9f485a5`)

This section records what a real Minecraft 26.3 client actually showed after the
2026-12-01 deploy; it narrows but does not replace the rows above. Full evidence:
`docs/end-rift/evidence/2026-12-01/README.md`.

| Item | Native observation | Status |
|---|---|---|
| V7-67 / V7-73 doubled defender model | Six defenders spawned by `/cmend test showroom`; beside a 10-block `diamond_block` ruler at the same depth the tentacle top reaches the ruler top within the READY-pose lean (~8.3–9.7 blocks vs the 4.88-block single baseline). | VISUAL_PASS for the doubling; exact 9.76 varies with lean |
| V7-67 / V7-73 per-defender HP | `cmend debug tentacles --json` reports `health=200.0/200.0` for all six at 2 participants. | runtime JSON confirmed |
| V7-67 / V7-73 hitbox envelope | `cmend debug tentacles --json`: `hitboxWidth=2.95`, `hitboxHeight=9.76`; `RIFT_TENTACLE_REGIONS … sections=4 carriers=12` and all twelve carriers answer `data get entity … Pos`. | multipart implemented; native per-region routing below |
| V7-73 real multipart contact | Four real client swings at eye 73.62 / 75.62 / 77.62 / 80.62 → `region=0/1/2/3` (HP 200→196). Before the `bodyCarrierScale` fix, the whole-rig `0.8358333` carrier made both 75.62 and 77.62 route to `region=1`. | NATIVE_PASS |
| V7-67 defender animation | Log: `RIFT_TENTACLE_STATE` cycles `SMALL_WINDUP` → `SMALL_STRIKE` → `SMALL_RECOVERY` and `SHIELD_CHANNEL` for slots 0–5; 18 s recording. | NATIVE_PASS for loops/telegraphs; strike landed damage rejected in the showroom |
| V7-75 three pooled cocoon casts | `kagune_eruption` and `kagune_stab` accepted by `/cmend boss spell`; `SMALL_KAGUNE` dashed ring rendered; `chest_beam` staged and aim-locked (`BOSS_CHEST_BEAM_*`). | 3 of 4 observed; `CocoonBeam` (400/2400 t) not triggered |
| V7-67 red hurt flash / V7-74 grab + long throw | Not observed: the showroom carrier is invulnerable and the damage window is closed outside an official fight. | BLOCKED |
| V7-62/63/64 four phases in a real fight | Not re-run natively this session; the live event was already `RECOVERY_REQUIRED`. | BLOCKED |

Deployment and CI evidence for this run is in the ledger's
"Release 2026-12-01 — commit `a9f485a5`" section: CI `46505359408` green,
EndEvent jar `17da922b…`, pack SHA-1 `db32bbd7…`, live config `2.95/9.76/0.30`,
`copimine-game.service` active.

## J. Boss and Wave 6 repairs after the 2026-12-01 native run

These rows narrow the `PARTIAL` statuses above with code that now exists and is
driven by the automated gate. They do **not** claim native or visual acceptance;
that remains `NATIVE_BLOCKED` until the owner's playtest.

| Requirement | Owner code | Automated evidence | Status |
|---|---|---|---|
| §6.6 real dug forge trenches instead of a managed surface | `domain/WaveSixForgePolicy` (five 21–29-block channels, eight branches, three lava lakes, three bridges, depth 1–2, `CARVE_WARNING_TICKS=40`, `MAX_RADIUS=30`, `CHANNEL_START=6.2`, pool channels clamped so every lake centre is `MAX_RADIUS - POOL_RADIUS`), `WaveSixTowerPolicy.onForgeSurface`, `RiftRamEncounter.refreshForgeTerrain/tickForgeTerrain/applyForgeTerrain/clearForgeTerrain/retryPendingForgeRestore/rescueRamFromForge`, `CopiMineEndEvent.placeWaveSixForge` + `RIFT_FORGE` boot recovery, `HazardMutationJournal.isRiftForgeMutation` | `WaveSixForgePolicyTest` (62 checks incl. the carved `depth+1` batch budget and three separate lake clusters inside the safety radius), `WaveSixTowerPolicyTest` (52 checks), `test_end_rift_wave_six_tower_runtime.py` | PARTIAL — the rim is excavated to air and the `LAVA` sits on the trench bottom (a flush pool read as paint), bodies keep a one-block guard so the support under a standing player is never carved, the Ram is nudged out of its own trench (`rescueRamFromForge`), burn pulses only read the *installed* phase and a really carved cell, a refused restore is retried instead of leaking lava, and boot recovery stays fail-closed; in-world route/geometry capture BLOCKED |
| §6.7 Tower marksman: three attacks, explicit arrow kinds, two-stage Sky Hail | `domain/WaveSixPillarSkeletonPolicy` (`TRIPLE_SHOT`, `SKY_HAIL` with `SKY_HAIL_AIM_TICKS=26` + `SKY_HAIL_HOLD_TICKS=22`, three volleys at 16 t, 18–30 arrows, 10×10 area, spawn at height 12 clipped by the ceiling, one hit per player per volley, `RUPTURE_ARROW` charge 34 t / R4 / 8 damage / one counted AoE), `RiftRamEncounter.scheduleSkyHail/hailLanding/hailSpawn/releaseHailVolley/resolveHailImpact/fireRuptureBolt/detonateRupture/tickSkeletonProjectiles`, `CopiMineEndEvent.prepareBoneArrow(Arrow, ArrowKind)` | `WaveSixPillarSkeletonPolicyTest` (516 checks), `test_wave6_pillar_skeleton.py`, `test_rift_ram_bone_rain_runtime.py` | PARTIAL — rotation is `RUPTURE_ARROW` at range ≥8 → `SKY_HAIL` → `TRIPLE_SHOT`, the retired `BONE_RAIN` is no longer selected, and projectile cancel covers `died/suspend/close/dropPillarSkeleton`; visual/impact frames BLOCKED |
| §9.4 authored phase-transition window | `BossPhaseTransitionCinematicPolicy` (`MIN_DURATION_MILLIS=3_000`, `MAX_DURATION_MILLIS=6_000`, clips 3.2 / 3.8 / 4.4 / 5.0 s) | `BossPhaseTransitionCinematicPolicyTest` | UNIT_PASS (native timing BLOCKED) |
| §10.1 chest beam tell integrity | `ChestBeamPolicy.mayCast` refuses a live lethal 80/20 firefront; the aim tracks only while `chargingAt(tick)` and freezes once `damagesAt(tick)` opens; `stageBossForChestBeam` reads the real `arenaInfernoTask` | `ChestBeamPolicyTest` (575 checks), `test_end_rift_chest_beam_admission_ledger.py` (8 tests) | UNIT_PASS — a fired lane can never be re-aimed, and the 20 s beam cannot overlap an unavoidable inferno window |
| §10.3 static connected 80/20 inferno | `InfernoSurfacePolicy` (`HOT_SHARE=0.80`, delta inside the 17–23 % band at the shipped radius 20), `paintInfernoSafeNetwork`, `InfernoArenaLifecyclePolicy.traversalLane` | `InfernoArenaLifecyclePolicyTest.theFreeGroundIsAConnectedTwentyPercentNetwork` (share 0.188, 4-neighbour connected, no cold cell under the Core, arms reach the rim), `InfernoSurfacePolicy` tests | UNIT_PASS — the retired decaying cold islands are not the shipped layout; in-world coverage BLOCKED |
| §12.2 grab hold and §12.3 eruption lift | `TentacleAnimationPolicy` (`HOLD=44` t, contact-to-release 40–60 t), `TentacleThrowPolicy.eruptionImpulse(headroom, distance, radius)` / `MAX_ERUPTION_RISE=4.0`, `LastSealConstructRuntime` host `headroom(Location)` | `TentacleAnimationPolicyTest.testTheGrabHoldsForTwoToThreeSeconds`, `TentacleThrowPolicyTest.testEruptionLiftUsesRealHeadroomAndCellDistance` | UNIT_PASS — the hold lasts 2.2 s and the 5×5 lift tapers from the centre and is refused under a low ceiling instead of the old unbounded 0.98; live grab/throw BLOCKED |

## K. Native run 2026-12-02 (commit `0d289004`, jar `2a576fa9`)

First native run driven by the agent on the live server with the real Minecraft
26.3 client. Full evidence: `docs/end-rift/evidence/2026-12-02/README.md` and 69
F2 stills. It narrows the rows above; it does not upgrade any row that was not
observed end-to-end.

| Item | Native observation | Status |
|---|---|---|
| V7-06 Wave 1 | `wave=1 event-mobs=26`; three charge carriers and the rune pad visible in `10/12/15-wave1*.png`. | spawn + visuals OBSERVED; three real deliveries not played |
| V7-07 Wave 2 | `event-mobs=11`, observer cluster with purple eyes (`19/20-wave2-*`). | spawn + visuals OBSERVED |
| V7-08 Wave 3→4 | `event-mobs=13` with the portal frame (`22`), `event-mobs=7` with obelisk-style enemies (`31`). | spawn + visuals OBSERVED; portal capture and Giant not played |
| V7-09 Wave 5 | `event-mobs=17`, rift projectiles, black fog wall (`34`). | spawn + visuals OBSERVED |
| V7-10 Wave 6 | HUD `плит осталось: 4, опора 1/5` (`41`); forge `INTACT`→`CANNONS_DOWN` (458→1098→1354 cells); main tower stages 0 and 1 built (`47`); stage 2 refused on an occupied site (`48`, `WAVE_SIX_STRUCTURE_REFUSED reason=occupied`). | PARTIAL — siege geometry and tower stages observed; ram breach not played |
| V7-10 test hook | `cmend test wave 6 capture` cannot place the player in the sphere: wave 6 objective is `RIFT_RAM`, so no ritual sphere exists. | FIXED in `d1be213b` — explicit `capture` is refused before spawning; `combat` is the only siege mode; LIVE RCON on the deployed jar 2026-12-02 returns the refusal with `wave=0` afterwards; re-verified on `f16ba458` 2026-12-03 (same refusal, `wave=0` after) |
| V7-12 / V7-13 / V7-66 Wave 7 Warden | `event-mobs=75`, `Хранитель Бездны` bar, large Warden body and multipart Kagune (`66`). 2026-12-06 sandbox: `cmend test wave 7` → route `[WARDEN, PERSONAL_ECHO, MOBILE_MARKSMAN, RIFT_ARCHMAGE]`; killing the WARDEN logged `END_RIFT_WAVE7_STAGE_ADVANCED completed=WARDEN next=PERSONAL_ECHO`. | PARTIAL — presentation observed and the real-death stage advance is proven; the Echo duel itself needs the named-duel room/V4 bridge and was not played |
| V7-18/19/20/62/63/64 four Guardian phases | `6 000 / 6 000` → RIFT `4 140` → OVERLOAD → LAST_SEAL `1 740` (`49/52/53/54`). | phases OBSERVED; full fight not played |
| V7-62 chest beam | white core + cyan/pink beams (`55/56`); `Boss spell test started: chest_beam`. | VISUAL_PASS for the charge/beam frames |
| V7-67/73 Wave 7 / cocoon VFX | `kagune_eruption` star and ground rings (`58`), `small_kagune` ring (`59`), showroom with 87 bodies (`62/64`). | VISUAL_PASS for those casts; hit/HP routing not re-tested |
| V7-26 cold restart / cleanup | Restart with leftover Wave 6 sandbox: `Done (43.900s)`, 0 SEVERE/ERROR, same generation, no recovery-required; after `cleanup`/`wave clear`/`reset`: `wave=0 event-mobs=0 occupied=0`, `journal=RESTORED entries=1020`, probed test cells restored. | OBSERVED (server-authoritative half only; full mid-fight client restart still BLOCKED) |
| V7-15 authored W6 Ram / Wave 7 assets | The Ram renders the shared `end_rift_ram_siege.png` atlas with seven joint-attached plates; a torn plate is now a real body with a chain reaction, but no close-up frame of the armoured body or the shed animation was captured; the Wave 7 V4 zip is not extractable. | NATIVE_BLOCKED (visual gap) + BLOCKED-ASSET (V4 zip) |
| Duo abilities | Q/W/E need a second living participant; one client on the host. | NATIVE_BLOCKED |
| Signed native receipt | no `MIGRATION_ACCEPTANCE_PUBLIC_KEY`, no `acceptance.json`/`acceptance.sig`; lock candidate stays `nativeVerified: false`. | BLOCKED-OWNER |

Findings: N-01 AuthMe pre-join dialog blocks this client (production join risk,
needs an owner decision), N-03 stale wave-6 `capture` test mode — CLOSED and
live-verified on `d1be213b` and again on `f16ba458`, N-04 correct occupied-cell
refusal for `ram 2`, N-05 `cmend test visuals mobs` RCON overflow — CLOSED and
live-verified on `d1be213b` and on `f16ba458` (12 sender lines + summary
`MOB_VISUAL_TOTAL=25 … fullDetail=server-log`, 25 detail lines in `latest.log`).
Details in the evidence READMEs.

Not exercised and therefore still not a pass: a full wave played to completion,
the Wave 6 ram breach, death/disconnect mid-wave, duplicate-callback bursts and
native load profiling.

Deployment: native run jar `2a576fa9…` (3 128 077 B) was active on
`copimine-game.service` during the run, 0 SEVERE/ERROR, resource-pack push
restored, AuthMe and Emotecraft restored, CI run `46777495518` for `0d289004`
green. It was then replaced by `d1be213b…` (3 127 804 B) after CI run
`46806650626` for `b18e974d` went green: `Done (46.289s)`, 0 SEVERE/ERROR, and
both test hooks were re-checked over RCON on the new jar (see below).

The final candidate is `f16ba458…` (3 170 852 B), source `e6c54783`, CI run
`46992778826` green (all three jobs). It replaces `d1be213b` because the legacy
`java-plugins` gate compiles with JOML 1.10.5, where `Matrix4f(float[])` does not
exist; `PermanentKaguneRig` now uses the explicit 16-float constructor (probe
`JOML 1.10.5 constructor OK`, 26.3 gradle exit 0, 268 targeted tests pass,
`check_pins.py` exit 0). Deployment: backup
`/opt/copimine-game/backups/end-rift-jar-20261203T001716Z`, staged = installed
hash, `Done (46.610s)`, new boot 09:13:04 `Done (44.787s)`, `ERR_AFTER_BOOT=0`,
`generation=47 wave=0 event-mobs=0`, `invariants failures=0`,
`journal=RESTORED entries=176`, production AuthMe `preJoin.enable: true`
restored. Live re-checks on `f16ba458`: wave-6 `capture` refusal, `combat` siege
with a live Ram and tower stages 0/1, `cmend test visuals mobs` sender cap, and
Guardian `6000 → rift → overload → last_seal (1740/6000)` plus a chest-beam cast.

N-03 and N-05 were closed in `d1be213b` (ledger section
`Release 2026-12-02b`, evidence README `Follow-up 2026-12-02b`):
`cmend test wave 6 capture` now answers
`Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет;
используйте /cmend test wave 6 combat.` before any spawn, and
`cmend test visuals mobs` sends 12 detail lines plus a `senderLines=12
fullDetail=server-log` summary while all 13 lines go to the server log. Both were
observed on the deployed jar with no player online; the old jar's ambiguous
`Тестовая волна не запущена` reply is recorded in the same evidence section.

## L. Native run 2026-12-09 — Kagune combat, cocoon and Last Seal rollout

The stand (`local-runtime/end-rift-server-26.3`, Paper 26.3, Temurin 25) ran the
whole Guardian script with a real Fabric client and a disposable Last Seal boss.
Evidence and exact console lines are in `V7_ACCEPTANCE_LEDGER.md`, section
`Нативный прогон 2026-12-09`.

| Criterion | Evidence | Verdict |
| V7-54 Wave 6 Ram rig and charge | `RIFT_RAM_AWAKENING beat=1..3`, `RIFT_RAM health=191/191`, `WAVE_MOB_DAMAGE … source=rift_ram`; towers and fortifications stood in the same run | `NATIVE_VERIFIED` (rig, charge, damage) |
| V7-55/V7-58 Wave 6 towers and marksman | towers and fortifications were present and took damage; no separate marksman volley receipts were collected | `PARTIAL` (native siege layout only) |
| V7-59 Wave 7 transition | `WAVE_TEST_STARTED … wave=7 objective=REALITY_SPLIT` with `END_RIFT_WAVE7_SOLO_TRIAL_NO_DIVIDER one_room=true` — one arena, one actor, no divider | `NATIVE_VERIFIED` (transition) |
| V7-60 Warden combat | `WAVE7_WARDEN_SLAM … coverage=0.25`; `WAVE7_WARDEN_ECHO_SPACE caught=1 damage_each=10.00`; `WAVE7_WARDEN_SWEEP volume=12x10x4.0` | `NATIVE_VERIFIED` (server-side casts) |
| V7-61 end-to-end W6→W7→Guardian chain | the waves ran as separate test starts in one session; the mandatory-death / 30 % repair / 40 s transition chain was not observed | `BLOCKED` locally |
| V7-62 four phases and HP | `BOSS_STATS … total_attack=18.0 players=2 hp=6000`; `4140 → 2940 → 1740`; `GUARDIAN_V5_MOVE move=FAN half_angle=62.5`; `PHASE4_TRANSITION_CINEMATIC_START total_ticks=64` | `NATIVE_VERIFIED` |
| V7-63 real damage on the carrier | real `player_attack` → `RIFT_TENTACLE_DAMAGE … damage=100.000 health_before=180.000 health_after=80.000` → `RIFT_TENTACLE_DAMAGE_ROUTE region=0`; the hit was injected with an explicit entity selector, so routing and per-section HP are verified | `NATIVE_VERIFIED` (command-injected) |
| V7-63 client targeting of a section | the client's own aim-and-strike on a chosen Kagune section was not exercised | `OWNER_TEST_REQUIRED` |
| V7-63 projectile damage | the carriers are non-collidable but stay `pickable` (`canBeHitByProjectile = isAlive && isPickable`, `LivingEntity.isPickable = !isRemoved`), so an arrow does select the carrier; the swept route rejects outside-rig segments | `OWNER_TEST_REQUIRED` — geometry unit-tested, no live player shot |
| V7-67 round scene composition | `LAST_SEAL_SCENE planned=50 accepted=49 rejected=1 islands=4 debris=25 ribs=7 fractures=5 seal_sectors=8 signed_batches=31`; `LAST_SEAL_FALLBACK rendered_entities=8 planned=8` | `NATIVE_VERIFIED` (server composition), client render `BLOCKED` |
| V7-69/V7-77 shield → collapse → landing | six `RIFT_GUARDIAN_DESTROYED` → `RIFT_COCOON_BROKEN_PERMANENT destroyed=6` → `fall_ticks=40` / `plates=18` / `RIFT_COCOON_LANDING x=0 y=65 z=0` → `MELEE_FURY` → `RIFT_GUARDIAN_SHIELD_BROKEN duration_ms=15000` | `NATIVE_VERIFIED` |
| V7-72 reveal composition | `LAST_SEAL_COCOON_ADMITTED … radius=10.25`; the 12–16 s reveal duration itself was not measured | `PARTIAL` |
| V7-73 permanent defenders | `RIFT_TENTACLE_REGIONS … sections=6 carriers=6` for all six guardians, slots 0–5, 200 HP each, independent hits, `CRITICAL` → `DEAD` | `NATIVE_VERIFIED` |
| V7-77 progressive destruction and restore | `BOSS_ADMIN_HEALTH_SET 2040→1340→640`, `LAST_SEAL_GROUND_COLLAPSE stage=1 hp=640`; disposable defeat → `RESTORATION_SEAL_ACTIVE ticks=100` → `RELEASED reason=elapsed`, boss reset to `AWAKENING` | `NATIVE_VERIFIED` (disposable) |
| V7-78 survival completion and rewards | needs the official plan in a full-size arena at 2/5/10/11/20 players; the stand box is 40×40 and the run was disposable | `BLOCKED` locally |
| V7-67/V7-72/V7-76 visuals | window capture of the running client returns a black frame (PrintWindow/HDC) | `BLOCKED` |
| Dungeon editor wand picking (owner request) | code plus pure-policy tests; a human has not used the wand menus yet | `OWNER_TEST_REQUIRED` |

## M. Финальный интеграционный кандидат 2026-12-11 (`c9bb6dc8`)

Ветка `codex/end-rift-v7-integration-20261210` (PR `#9`) объединяет
глубоко-сиквейсную линию `a933511c` с мобильным LAST_SEAL `e494211b`
(merge `78994925`) и закрывает три отказа CI:

| Отказ CI | Причина | Правка | Проверка |
|---|---|---|---|
| `RiftRamEncounter.java:804 cannot find symbol setItemModel` | CI собирает все плагины против legacy Paper API 1.21.1, где метода нет | `364dba11`: рефлексивный шим `ItemPresentationComponents.setItemModel` | legacy- и 26.3-сборки локально, exit 0 |
| `Local plugin artifact SHA-256 differs from its lock` | lock пинил старый Gradle-кандидат `9270075f…` | `2951e4f1`: `a132c4ae…` / 3 319 461 B, старый — в `replaceSha256[0]` | локальная Gradle-сборка воспроизвела CI-хеш байт в байт |
| `test_end_rift_ram_armor_single_owner.py` требует прямой `setItemModel` | тест закреплял форму вызова вместо намерения | `c9bb6dc8`: требует шим, авторский ключ и отсутствие прямого вызова | `2 passed`; полный pytest-прогон на CI |

Кандидат слит в `deepseek/end-rift-v7-full-rework` коммитом `c62222ca`
(дерево `67b89395…` совпадает с проверенным `6312d567`); CI merge-SHA —
прогон `48738414447` — success.

Семантика слияния, критичная для приёмки (строки ниже перенесены вручную, не
взяты одной стороной):

| Требование | Где | Статус на кандидате |
|---|---|---|
| V7-23/V7-73 индивидуальные HP Kagune 200–1000, 6 носителей, мультипарт | `PermanentKaguneRig`, `RiftTentacleDamageRoute`, `tests/test_end_rift_tentacle_multipart_hitboxes.py` | `INTEGRATION_VERIFIED` (серверные строки `RIFT_TENTACLE_REGIONS`/`RIFT_TENTACLE_DAMAGE` в §L); клиентский прицел по секции — `OWNER_TEST_REQUIRED` |
| V7-63/§L урон снарядами по Kagune | носители не коллизионны, но `pickable`; `permanentKaguneContact` проверяет swept-сегмент по видимым секциям | `OWNER_TEST_REQUIRED`: маршрут и геометрия (туннелирование/промах/все секции) покрыты тестами; выстрел живого игрока не выполнялся |
| V7-67/V7-69/V7-72 кокон, четыре способности, кольца, посадка в центр | `LastSealConstructRuntime`, `LastSealRingRuntime`, `BossBrain` ranking, `pinBossToFinalSealCore` | `INTEGRATION_VERIFIED` по серверным кастам §L; визуал кольца/кокона — `BLOCKED` (чёрный кадр захвата) |
| V7-24/V7-77 повреждённый Страж, прогрессивное разрушение, восстановление | `CopiMineEndEvent`, `ChameleonGuardianGeometry`, `RESTORATION_SEAL_ACTIVE` | `INTEGRATION_VERIFIED` (disposable fail в §L); официальная победа/награды — `BLOCKED`/`OWNER_TEST_REQUIRED` |
| V7-10/V7-11/V7-52 осада Волны 6, Таран, лучник, траншеи | `RiftRamEncounter`, `RiftRamPolicy`, `RiftRamArmorGeometry` | `INTEGRATION_VERIFIED` (политика + рантайм-тесты); полный цикл стадий — `OWNER_TEST_REQUIRED` |
| V7-56…V7-61 Волна 7: Warden, Archmage, Echo | `Wave7*Runtime`, `tests/test_wave7_*`, `test_end_rift_crushing_gravity` | `INTEGRATION_VERIFIED` (серверные касты §L); сквозная цепочка W6→W7→Страж — `BLOCKED` локально |
| Артефакты | `a132c4ae…` (End Event, 3 319 461 B), `46e31b06…` (Dungeon, 315 154 B) | `RELEASE_READY`: lock, инвентарь, `--stage-only` (31 кандидат) и воспроизводимость совпадают |

Полные доказательства, состояние прода только для чтения и процедура деплоя —
в `docs/end-rift/V7_ACCEPTANCE_LEDGER.md`, раздел «Финальный интеграционный
кандидат 2026-12-11». Визуальная и нативная приёмка остаётся за владельцем:
`OWNER_TEST_REQUIRED`, не `pass`.

## Нативное подтверждение 2026-12-12 (реальный клиент, прод `a132c4ae`)

Прогон настоящим клиентом `CopiMineClient-0.1.5+26.3.jar` (`d4f4f33a…`) против
живого прода с `a132c4ae…`/`46e31b06…`: пять вызовов
`/cmend test run creative`, F2-скриншоты из игры, серверные маркеры стадий.
Подробный журнал — `V7_ACCEPTANCE_LEDGER.md`, раздел «Нативная и визуальная
приёмка 2026-12-12».

Новые статусы (остальные строки не меняются):

| ID / группа | Было | Стало | Основание |
|---|---|---|---|
| V7-06 Волна 1 | native BLOCKED (спавн наблюдался 2026-12-06) | `PARTIAL`: `NATIVE_OBSERVED` спавн 25 эндерменов в живом клиенте | `CREATIVE_TEST_WAVE_1 live=25 composition={enderman=25}`; `wave-02` на экране |
| V7-07 Волна 2 | native BLOCKED | `PARTIAL`: `NATIVE_OBSERVED` стадия волны и уборка | `CREATIVE_TEST_WAVE_2 live=1`, `INTERMISSION_1 live=1` |
| V7-08 Волна 3 | native BLOCKED | `PARTIAL`: `NATIVE_OBSERVED` состав и заклинания минибоссов | `live=13 composition={enderman=6, spider=2, skeleton=5} miniBossSpells=[web_shot, rift_bolt]` |
| V7-18 HP и фазы Стража | native BLOCKED | `PARTIAL`: `NATIVE_OBSERVED` смена 6000 → 3600 → 1200 и bossbar в клиенте | `CREATIVE_TEST_BOSS_ACTIVE health=6000.0 bossbar=true`, `RIFT_PHASE health=3600.0`, `LAST_SEAL health=1200.0`; кадры `wave-04`, `wave-05`, `run3-08` |
| V7-23/50/67 визуал Last Seal и Kagune | native BLOCKED (визуал) | `PARTIAL`: `NATIVE_OBSERVED` щупальца, rift-купол, ядра, слуги в живом клиенте | `run3-04` (щупальце с маджентовым ядром), `run3-08` (rift-купол), `wave-05` |
| V7-26 дубликатный вызов | UNIT_PASS | `NATIVE_VERIFIED` | повторная команда во время прогона: сообщение «Creative full-run уже выполняется…», второго `CREATIVE_TEST_START` нет, прогон дошёл до `success=true` |
| V7-26 guard оператора и уборка | UNIT_PASS (native BLOCKED) | `NATIVE_VERIFIED` | `/kill TestRift1` в середине прогона → `CREATIVE_TEST_CLEANUP success=false reason=operator/session guard failed`, `cmend status` чистый: `wave=0 boss=none assault=IDLE`, арена цела после респавна |
| V7-26 обрыв клиента в бою | native BLOCKED | `NATIVE_VERIFIED` | обрыв `javaw` на стадии живого босса (`BOSS_ACTIVE 6000`, две каста) → `lost connection: Disconnected` + `CREATIVE_TEST_CLEANUP success=false reason=operator/session guard failed official_phase_unchanged=true`, после: `wave=0 boss=none assault=IDLE fireballs=0 occupied=0` |
| V7-28 визуальная проверка арены | native BLOCKED | `PARTIAL`: `NATIVE_OBSERVED` арена, Core, руны, bossbar, отсутствие старой сферы/камеры в кадре | `wave-01`, `wave-02`, `respawn-01` |

Сознательно **не** переведено в pass:

| Пункт | Статус | Почему |
|---|---|---|
| V7-25/V7-78 официальный ивент, 7 волн, награды | `BLOCKED` | `requiredPlayers=2`; второй живой игрок автономно недоступен, Creative full-run — диагностический путь и не входит в roster |
| V7-13/V7-60 боевые предупреждения и урон Warden | `BLOCKED` (как было) | в Creative full-run волна 7 не участвует |
| V7-63 урон снарядами по Kagune | `OWNER_TEST_REQUIRED` | носители не коллизионны, но `pickable`, поэтому стрела выбирает носитель; swept-геометрия покрыта тестами; выстрел живого игрока не воспроизведён |
| V7-06 три реальные доставки зарядов | `BLOCKED` | в Creative full-run доставки не разыгрываются |
| Серверный рестарт посреди прогона | `BLOCKED` | рестарт прода на живом прогоне не выполнялся |

## Реконсиляция Codex-кандидатов 2026-12-12

Детальный журнал — в `V7_ACCEPTANCE_LEDGER.md`, раздел «Реконсиляция
Codex-кандидатов 2026-12-12». Кратко:

| Коммит | Статус | Влияние на матрицу |
|---|---|---|
| `db8bc5b5` | `PORTED` | восстановление хитбоксов Стража: `UNIT_PASS` + `NATIVE_OBSERVED` (эксгауст не воспроизводился нативно) |
| `5cf91e88` | `PORTED` | чекпоинт v3: `UNIT_PASS` (legacy v2 читается) |
| `2d7e3d43` | `PORTED` | рой/завершение Тарана: `UNIT_PASS` |
| `06b5038b` | `PARTIAL` | общий 20-Гц помах и кольцо 7 блоков: `UNIT_PASS` + `NATIVE_OBSERVED`; маршрут Тарана superseded |
| `9e5f0a48` | `PARTIAL` | заземлённый помах и тайминги Кузни: `UNIT_PASS`; кузнечные ассеты superseded |
| `fb6566f9` | `NOT PORTED` | фича широкого настила и марксмана шпиля остаётся `BLOCKED` для владельца |
