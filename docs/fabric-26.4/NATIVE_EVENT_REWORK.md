# Native event and Guardian rework

Branch: `deepseek/fabric-native-event-overhaul`  
Base: `codex/fabric-release-review` @ `aed332b4`  
Worktree: `D:\Desktop\Copimine\copimine-fabric-next`
Artifact: `build/fabric-26.4/CopiMine-26.4-preview.jar`  
SHA-256: `432fa0fbefaab4d1a7a5bf5d4eee545f63dc48b3f74953c474c3cfc1a9f2d259`

This pass starts from the Codex integration and moves the event/boss work
towards the native Fabric runtime. It is not a claim of native visual
acceptance, live-player combat or public deployment.

## Guardian

### What changed

- Removed the permanent defender/cocoon path from the active boss runtime.
  `spawnTentacles` is no longer called; temporary carriers are not added to
  `guards`, do not grant shields and do not expose a severable combat HP.
- `Guardian.hurtServer` no longer clamps every accepted hit at the next phase
  floor and no longer rejects damage through the old `bossVulnerable` gate.
  A large legitimate hit keeps its full value; phase entry remains stepwise.
- The four approved phases remain `AWAKENING / RIFT / OVERLOAD / LAST_SEAL`.
  All four are grounded. The 3→4 transition uses the 240-tick reveal contract.
- Added `event.LastSealController`:
  - `SWEEP360` — fixed root, 45-tick warning, 30-tick active sweep, one
    accepted hit per player, 320-tick cooldown.
  - `GRAB_THROW` — locked ground warning, 30-tick warning, 12-tick contact
    window, 40-tick hold, throw away from the current boss, one damage receipt,
    600-tick cooldown.
  - `ERUPTION` — locked 5×5-style ground area, 30-tick warning, one lift/damage
    receipt, 360-tick cooldown.
  - `RING_WAVES` — three time-separated expanding fronts from a fixed centre,
    one accepted hit per application, 900-tick cooldown.
  - `SCATTER` — 3/4/6 temporary carriers at fixed arena positions, one hit per
    carrier per player, 360-tick cooldown.
  - `BEAM` — the shared rare chest beam with a 50-tick warning, 160-tick active
    beam, 2400-tick cooldown, occlusion clipping and per-player periodic
    protection.
  - One heavy slot and a 60-tick gap between dangerous applications.
- `RunState` now persists the one-shot 50% repel, 20% destruction and 10%
  destruction receipts. A cold restart cannot replay them.
- Added the 50% repel event: bounded push, Darkness, Slowness and one durable
  receipt.
- Added progressive 20%/10% destruction cues without changing real HP.

### Still open

- Ring gaps, 5×5 exact geometry, safe throw arc checks and carrier cleanup need
  deterministic tests and native verification.
- Last Seal cooldown/checkpoint persistence is not yet complete. A restart
  keeps the phase and HP, but the temporary spell scheduler starts fresh.
- Client tentacle role/scale, beam body and exact server/client timing still
  need the final authored rig and F2 evidence.

## Waves 1–5

- **Wave 1:** carriers now drop a genuine `copimine:rift_charge` item at the
  carrier position. Delivery is a real 300-tick item-use hold at the Core, not
  an instant interaction. Releasing, moving away, death or disconnect cancels
  the hold. The carrier owner receives Slowness II while carrying a charge.
- **Wave 2:** the marked player rotates on a 20-second clock; Darkness is sent
  only to the marked participant. The 18-second authored intro and full
  three-group presentation are still pending.
- **Wave 5:** cycle count now follows the frozen roster (5–10), and outside the
  safe volume the wave applies Wither II/III plus Slowness II instead of the old
  direct fog damage. Exact combat/warning timing and the full authored fog
  presentation remain pending.

## Verification

- `python tools/fabric-26.4/build.py` — PASS.
- `TrampleTest` — PASS, including the new Wave 1 hold length, Wave 5 roster
  cycle boundaries and the durable boss one-shot flags.
- `AssetTest` — PASS.
- Dedicated server boot — PASS (`Done`, `COPIMINE_RIFT_READY 26.4`).
- `cmrift selftest` on a clean flat `eventflat` world — PASS: seven waves, four
  Guardian forms, cleanup; no temporary Kagune leaked in the empty Last Seal.
- `cmrift selftest` on the older non-flat local `integration` terrain — BLOCKED
  at Wave 6 because no legal tower placement exists on that diagnostic
  footprint. This is recorded as blocked, not as a pass.
- Native client combat, ring gaps, grab hold/throw, F2 and visual acceptance —
  NOT VERIFIED.

## Deployment boundary

Do not deploy this branch to the public `25565` Fabric service without a fresh
build, a clean-world selftest, a native combat pass and an explicit owner
decision. The public service is already a whitelisted Fabric staging cutover;
this work does not switch it or modify its world/database.