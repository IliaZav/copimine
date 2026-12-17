# Native event and Guardian rework

Branch: `deepseek/fabric-native-event-overhaul`  
Base: `codex/fabric-release-review` @ `aed332b4`  
Worktree: `D:\Desktop\Copimine\copimine-fabric-next`
Artifact: `build/fabric-26.4/CopiMine-26.4-preview.jar`  
SHA-256: `491ff4dc2259c33afc8b92f9a3435e10b442a35da2e68b2e781bcd20e6f7e6ce`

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

## Visual cleanup

- Removed the procedural arena “chandelier” (`ArenaCrown`/`Fx.CROWN`). It was a
  large ring of generated tubes around the arena, not a normal authored model.
  It is no longer sent by the server or drawn by the client.
- Reduced the global VFX budget from 64 to 24 entries, reduced ring segments,
  removed the extra spawn pillar, removed duplicate geyser rings, cut sweep
  trails and shrapnel, and made the 20%/10% destruction cue use a few larger
  fracture slabs instead of a generic debris cloud.
- Reduced wave-specific noise: portal rings update every 50 progress ticks,
  obelisk idle particles every 60 ticks, the boss phase entry uses fewer
  geysers, and the 10% destruction no longer opens a second full-screen
  cinematic.
- The RAM shock front uses 64 angular samples instead of 96.

## Physical service blocks

Four real block + item pairs are registered in `platform.PlatformBlocks`:

| Block | Opens |
|---|---|
| `copimine:bank_terminal` | bank panel / transfer / history / leaderboard |
| `copimine:election_tribune` | election menu |
| `copimine:admin_console` | operator panel |

Alchemy has no extra service block: a normal vanilla cauldron over fire, soul
fire, campfire, soul campfire, lava or magma becomes usable when the player
right-clicks it with an amethyst shard. Its model and texture are unchanged.
The recipes open in the existing panel; starting a batch consumes the shard and
requires the cauldron and heat source to remain present.

The Nether variant requires a cauldron in the Nether over soul sand with soul
fire. It unlocks `ashveil`, `soulfire` and `voidtear`; the same cauldron can
still brew the ordinary recipes.

Crafts:

- bank terminal — iron ingots, gold ingots and a diamond in a 3×3 pattern;
- election tribune — dark oak planks, a book and a gold ingot;
- admin console — deepslate tiles, redstone and an amethyst shard.

The recipe JSON ships under `data/copimine/recipe/` in the built JAR.

## Interfaces and economy

- Bank panel now supports offline recipients through `cmeco payname`, keeps the
  confirmation receipt, and has a live top-balance page (`cmeco top`).
- The admin panel gained bank, election, alchemy and block-distribution entries.
- The election tribune opens the election menu; alchemy uses a normal vanilla
  cauldron over a heat source with an amethyst shard, not a separate block.
- The economy still uses the PostgreSQL adapter and refuses to invent balances
  when no database is configured.

## Waves 1–5

- **Wave 1:** carriers now drop a genuine `copimine:rift_charge` item at the
  carrier position. Delivery is a real 300-tick item-use hold at the Core, not
  an instant interaction. Releasing, moving away, death or disconnect cancels
  the hold. The carrier owner receives Slowness II while carrying a charge.
- **Wave 2:** the marked player rotates on a 20-second clock; Darkness is sent
  only to the marked participant. Official runs now have the 18-second intro;
  the headless selftest skips it.
- **Wave 3:** portals are now strictly sequential — one portal exists at a time,
  the next is created only after the previous closure.
- **Wave 4:** obelisk count is roster-scaled from 3 to 6 and the objective uses
  the actual target.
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
- Dedicated server boot with BlueMap — PASS; `/cmmap status` reports
  `127.0.0.1:8100`, API `/api/v1/map` returns `available=true`.
- Dedicated server boot with Simple Voice Chat — PASS; voicechat loaded
  `copimine_trip_voice`, server started on UDP/Bind before `COPIMINE_RIFT_READY`.
- The older non-flat local `integration` terrain still blocks Wave 6 tower
  placement in the diagnostic footprint; this is BLOCKED, not a pass.
- `/cmblocks list` — PASS: bank terminal, election tribune, admin console.
- `/cmnarcotics list` — PASS: 12 substances, including Nether-only `ashveil`,
  `soulfire`, `voidtear`.
- Native client combat, cauldron UI, narcotic effects, block interfaces, F2 and
  visual acceptance — NOT VERIFIED.

## Deployment boundary

Do not deploy this branch to the public `25565` Fabric service without a fresh
build, a clean-world selftest, a native combat pass and an explicit owner
decision. The public service is already a whitelisted Fabric staging cutover;
this work does not switch it or modify its world/database.