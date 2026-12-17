# Fabric 26.4 · 0.7.0 · native event and Guardian pass

Branch: `deepseek/fabric-native-event-overhaul`  
Base: `codex/fabric-release-review` @ `aed332b4`  
Artifact: `build/fabric-26.4/CopiMine-26.4-preview.jar`  
SHA-256: `41abe87f78023158e408bf47d662280e729dea35b0052da8a98354fb32e43483`

## Scope

This is a continuation of the Codex release-review integration, not a competing
tree. It starts the native event/boss rework requested after the whitelisted
Fabric cutover.

- Guardian keeps four grounded phases, real HP and accepted damage. The old
  permanent defender/cocoon runtime is no longer active.
- Added `event.LastSealController` with finite temporary Kagune casts:
  `SWEEP360`, `GRAB_THROW`, `ERUPTION`, `RING_WAVES`, `SCATTER`, `BEAM`, one
  heavy slot, per-family cooldowns and one accepted hit per application.
- Added persisted one-shot receipts for the 50% repel and the 20%/10%
  progressive destruction cues.
- Wave 1 now uses a genuine charge item, carrier-position drop and a real
  300-tick item-use hold at the Core.
- Wave 2 rotates the marked participant on a 20-second clock and applies
  personal Darkness only to that participant.
- Wave 5 uses the roster-frozen 5–10 cycle count and Wither II/III plus
  Slowness II outside the safe volume instead of the old direct fog damage.
- Removed the procedural arena crown/chandelier and reduced wave VFX budgets
  and duplicate cues. Added real service blocks for the bank, election
  tribune and admin console; alchemy uses a normal heated vanilla cauldron.
- Narcotics now run a bounded server-side trip session with ambient sounds,
  particles, nausea, darkness and a short levitation beat, plus the existing
  inverted-control client lease. Three cosmetic trip skins
  (`trip_rainbow`, `trip_soul`, `trip_void`, `trip_ash`) are generated at build
  time; the client renderer scales the avatar and swaps the skin/tint.
- Optional Simple Voice Chat integration shifts the affected player's received
  voice: GIANT 0.55×, TINY 1.8×, SOUL 0.82×, VOID 0.68×, ASH 0.62×. Both the
  model scale and the voice pitch ramp smoothly from 1.0 to the target and back
  over a bounded ~0.9 s ease, so the effect does not snap on or off.
- A second cauldron mode exists in the Nether: soul sand plus soul fire enables
  three Nether-only narcotics (`ashveil`, `soulfire`, `voidtear`).
- Echo trial now supports bow/crossbow replicas with a finite arrow budget,
  owner-only arrow damage and no Echo boss bar.
- Guardian phase changes and death now drive authored cast IDs; the death scene
  keeps the model for 400 ticks and clears it only after victory processing.
- BlueMap 5.31 Fabric is pinned as the map backend; `/cmmap status` and
  `/api/v1/map` report the loopback web map. See `MAP.md`.

Detailed implementation notes and limits:
`docs/fabric-26.4/NATIVE_EVENT_REWORK.md`.

## Verification

| Check | Result |
|---|---|
| `python tools/fabric-26.4/build.py` (JDK 25) | PASS |
| `TrampleTest` | PASS, including new run-state receipts and cycle/hold boundaries |
| `AssetTest` | PASS |
| Dedicated server boot | PASS: `Done`, `COPIMINE_RIFT_READY 26.4` |
| `/cmblocks list` and `setblock copimine:bank_terminal` | PASS on dedicated server |
| `cmrift selftest` on the local `integration` terrain | BLOCKED at Wave 6: no legal tower placement on the current diagnostic footprint |
| `cmrift selftest` on clean flat `eventflat` | PASS: seven waves, four Guardian forms, cleanup |
| Native client/F2/combat | NOT VERIFIED |
| Public 25565 cutover | Not touched by this pass |

The local selftest result is recorded as blocked, not as a pass. Codex reported
the same selftest passing on a clean flat diagnostic world; this worktree needs
a clean flat stand before the event path can be called runtime-verified again.

## Next gates

1. Re-run `cmrift selftest` on a clean flat 26.4 world and record the log.
2. Add a deterministic Last Seal test harness for cooldowns, cast ownership,
   one-hit receipts, grab hold/throw and phase-change cleanup.
3. Re-author the shared chest beam for the mobile Last Seal and add real ring
   gaps, safe throw arcs and exact 5×5 geometry.
4. Native client pass for the Guardian animation binding, temporary Kagune
   rig, W1 hold feedback, W2 personal mark and W5 Wither/fog presentation.
5. Only after those gates and owner approval: deploy to the existing
   whitelisted Fabric service. Do not touch the world or production database
   from this branch.