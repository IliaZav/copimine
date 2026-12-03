# Native visual evidence — 2026-12-02

Runtime under test: commit `0d289004` (the `74b45aef` release line plus the
CodeRabbit follow-up on `43c670c5` and the Wave 6 forge journal / burns / lake
radius fix). The deployed server artifact is `CopiMineEndEvent.jar`
SHA-256 `2a576fa95d878c26f1f9e6cf543de16fb88161dadbbbc5c7d1ba5005f804108c`
(3 128 077 B), the same digest pinned as the lock candidate and installed in
`/opt/copimine-game/minecraft/server/plugins/`. GitHub CI run `46777495518`
for `0d289004` finished `success` (56 m 17 s).

This file is filled only from a real Minecraft 26.3 Windows client. F2 stills are
written by the game itself; `build/tools/native_shot.ps1` copies them here under
meaningful names. Server state is read through RCON on the game host
(`build/tools/native_rcon.sh`). F2 stills live under
`artifacts/end-rift-native-visual/20261202-native-acceptance/` (69 PNG files);
`artifacts/` is intentionally untracked, so the SHA-256 column below is the
portable proof of each frame.

## Environment

| Item | Value |
|---|---|
| Client | `javaw`, window `Minecraft* 26.3`, instance `ElyPrismLauncher/Copimine` |
| Client memory | `MaxMemAlloc=2048` (lowered from 4096 after a native OOM, `hs_err_pid8156.log`; the host commit charge could not back the larger reservation) |
| Client log | `C:\Users\zavod\AppData\Roaming\ElyPrismLauncher\instances\Copimine\minecraft\logs\latest.log` |
| Server | `copimine-game.service`, `environment: local`, Paper 26.3, tz UTC+7, RCON only over SSH |
| Server jar | `2a576fa95d878c26f1f9e6cf543de16fb88161dadbbbc5c7d1ba5005f804108c` |
| Resource pack | client file `CopiMineResourcePack-26.3.zip`, SHA-1 `db32bbd7…` (byte-identical to the server-pushed `CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip`) |
| Arena | `CopiMine [2014,71,2014]..[2082,111,2082]`, volume 195 201, core `2048,72,2048` |
| Capture helper | `build/tools/native_shot.ps1` (F2 → `artifacts/end-rift-native-visual/20261202-native-acceptance/`) |

## What was actually run

1. Client joined the live server, spawned at the arena, and the Core overlay
   (`visuals=coreOverlay=true coreModel=830001 runes=2/2 occupied=1`) rendered in
   the real client.
2. Waves 1–7 were spawned with `cmend test wave <n> [capture|combat]` from the
   game console through RCON while the tester stood inside the arena.
3. Wave 6 was additionally exercised with `cmend test ram 0`, `cmend test ram 1`
   and `cmend test ram 2`.
4. The Guardian was spawned with `cmend boss spawn`, switched through
   `cmend boss phase awakening|rift|overload|last_seal`, and cast
   `cmend boss spell chest_beam`, `kagune_eruption`, `small_kagune`.
5. `cmend test showroom` was used to place the static boss, the tentacles and
   every wave-mob variant in one arena for a single visual pass.
6. Server state was restored afterwards: AuthMe `config.yml` restored from
   `config.yml.bak-acceptance-20261202`, `server.properties` restored from
   `server.properties.bak-acceptance-20261202` (push pack back on), the
   Emotecraft Paper jar moved back into `plugins/`, client `options.txt`
   restored from `options.txt.bak-acceptance-20261202`.
7. The event host was cold-restarted with leftover test state, then reset with
   `cmend cleanup confirm`, `cmend wave clear` and `cmend reset confirm`, and the
   world was re-read to confirm the hazard journal restored the terrain.

## Restart and cleanup (server-authoritative, no client needed)

Cold restart while the event held leftover Wave 6 sandbox state (generation 43,
`COLLECTING`, 0 online players):

```
before: state=COLLECTING generation=43 wave=0 event-mobs=0
systemctl restart copimine-game
after:  [09:45:49] Done (43.900s)!
        state=COLLECTING generation=43
        grep -c "SEVERE|ERROR" logs/latest.log -> 0
```

No duplicate structures, no recovery-required flag, no error lines. Then the
sandbox was torn down:

```
cmend cleanup confirm -> Удалены только event-owned entities текущей сессии.
cmend wave clear      -> Удалены только event-owned wave entities.
cmend reset confirm   -> Сброшен только event progress; world и player data не затронуты.
cmend status          -> wave=0 event-mobs=0 participants=0 occupied=0
                         bossPhase=AWAKENING victory=NONE
cmend debug           -> HAZARD_DIAGNOSTICS journal=RESTORED entries=1020
                         PERF_DIAGNOSTICS tps=20.00/20.00/20.00 avgTickMs=0.64 online=0
execute if block 2064 72 2040 minecraft:light            -> no match
execute if block 2058 72 2050 minecraft:deepslate_bricks -> no match
```

The journal restored all 1 020 hazard entries (forge trenches, lava, tower
cells) and both probed test cells are back to their original blocks, so the
sandbox left no permanent terrain change.

## Server-side observations (verbatim RCON output)

Wave 1 — three real charge carriers and the rune pad are alive:

```
wave=1 event-mobs=26 boss=none
visuals=coreOverlay=false coreModel=0 runes=0/2 occupied=0
```

Waves 2–5 (each spawned from a fresh sandbox, then re-read after the intro):

```
wave=2 event-mobs=11          wave=3 event-mobs=13
wave=4 event-mobs=7           wave=5 event-mobs=17
```

ClearLag fired `Items and entities will be cleared in 30s!` while Wave 3 was
live, and `cmend status` still reported `wave=3 event-mobs=13` after the purge
window, so event mobs are not deleted by the global sweep.

Wave 6 — siege objective and the main tower:

```
Таран Разлома — плит осталось: 4, опора 1/5
[CopiMineEndEvent] RIFT_FORGE_TELEGRAPH wave6 stage=INTACT cells=458 radius=30.0
[CopiMineEndEvent] RIFT_FORGE_BUILT wave6 stage=INTACT cells=1098 planned=458 batch=5
[CopiMineEndEvent] RIFT_FORGE_TELEGRAPH wave6 stage=CANNONS_DOWN cells=586 radius=30.0
[CopiMineEndEvent] RIFT_FORGE_BUILT wave6 stage=CANNONS_DOWN cells=1354 planned=586 batch=5
cmend test ram 0 -> Главная башня создана на стадии 0: четыре яруса, пушки, строительство и кузница.
cmend test ram 1 -> Главная башня создана на стадии 1: четыре яруса, пушки, строительство и кузница.
cmend test ram 2 -> Главная башня не создана
[CopiMineEndEvent] WAVE_SIX_STRUCTURE_REFUSED reason=occupied cell=2064,72,2040 type=LIGHT
```

Wave 7 — Warden bar and the multipart Kagune:

```
wave=7 event-mobs=75
boss=b7f269dc-… hp=6000/6000 physical=6000/6000   (showroom static boss)
HUD: "Хранитель Бездны" (Wave 7 Warden bar)
```

Guardian phases and HP:

```
cmend boss spawn      -> Test boss создан; hp=6000/6000 physical=6000/6000
cmend boss phase rift -> Boss phase RIFT вызвана;    hp=4140/6000
cmend boss phase overload -> Boss phase OVERLOAD вызвана
cmend boss phase last_seal -> Boss phase LAST_SEAL вызвана; hp=1740/6000
cmend boss spell chest_beam -> Boss spell test started: chest_beam
cmend boss spell kagune_eruption -> started (VFX visible, see 57/58)
cmend boss spell small_kagune   -> started (rings visible, see 59)
```

Showroom (all variants in one static scene):

```
SHOWROOM готов: статичны boss, щупальца и все варианты волновых мобов.
visuals=coreOverlay=true coreModel=830001 runes=2/2 occupied=1
wave=0 event-mobs=87 boss=…
```

Production restoration check after the run:

```
systemctl is-active copimine-game           -> active
Done (45.344s)!                              -> clean boot
sha256sum plugins/CopiMineEndEvent.jar      -> 2a576fa9…804108c
grep -c "SEVERE|ERROR" logs/latest.log      -> 0
resource-pack=https\://copimine.ru/assets/CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip
require-resource-pack=true
loginTimeout: 30 / registerTimeout: 30      -> AuthMe restored
plugins/emotecraft-paper-for-MC26.3-3.5.0-a.build.171.jar -> present
```

## Stills

Only the frames that carry a distinct observation are listed; the full run is 69
PNGs, including the join troubleshooting sequence `00`–`09`.

| File | What it shows | SHA-256 |
|---|---|---|
| `00-title-menu.png` | Minecraft 26.3 title screen, instance boots | `07487863d6a2938bc121b3ce1d0c9a4e4f908c3c243d474d7849c8742c0d69ec` |
| `02-server-list.png` | `copimine` entry in the multiplayer list | `6369dd372e06c50d8d4fac3fd0f42342b04f15c6d3dd80689ef76f62ce17fac6` |
| `06-after-kick.png` | AuthMe configuration-phase kick, first reproduction | `807bbf10f1a3530b17586ecd49843c92b7ea612a4bd79c2663c98c898c0af4f1` |
| `09-ingame-authme.png` | Player in the world after `authme forcelogin` | `3487d632c7743144c649d13d436c93f4769286b68422c701105ef73016446a41` |
| `10-wave1.png` | Wave 1 live in the arena | `0e51c6ff2360efdfbf9f35d357cb2ec446fac6ae0c39cc349f9a2c91a23c8b7e` |
| `12-wave1-overview.png` | Wave 1 wide view, charge carriers spread out | `cb0c15d11abc32fee1ed7cc0248c87d0b6c1b0ea5c8a97f5678a8c7031ef53b6` |
| `15-wave1-floor.png` | Wave 1 floor-level view | `17b00e492b210272d6fc8df4b478b860ddb5feaee4445b67787286d230fdcb73` |
| `19-wave2-noNV-intro.png` | Wave 2 intro, observers with purple eyes | `7f2704da336892dafd1fb37a59c89d450c656dfb947deecb7e4dcd0684ceb68e` |
| `20-wave2-noNV-combat.png` | Wave 2 combat, observer cluster | `30890778d8d2ceb0b4b8c9910537808595b94cf2404d8b6ea7ea166284fd64bf` |
| `22-wave3-combat.png` | Wave 3 portal frame + mobs | `3797f268e95baff9ddd058159fc04a512ee6ba15da0b4920d05e23f0838c864b` |
| `31-wave4-near2.png` | Wave 4 obelisk-style enemies and glowing blocks | `ce2a0c6e875812f9884daa8e9ff42045f960bcf810ab377ddb8691244df348ef` |
| `34-wave5-intro.png` | Wave 5 mobs, rift projectiles on the floor, fog wall | `f73cd3e1fab8125157569b34b266a1f34a4f5497b7abd880f3d88a0a8f9308f0` |
| `41-wave6-combat2.png` | Wave 6 HUD `плит осталось: 4, опора 1/5` | `cc353e618d13863887ccf41fa86c3deb5be6c48bf4f58612f622f6351af04b4e` |
| `45-wave6-fort-close.png` | Wave 6 fortification, trenches, ram pillar | `ce5e8ed7181d423caf9159d705b5dabbd83402909f7124409f0497627ce4515b` |
| `47-ram-stage1.png` | Main tower at stage 1, lava trench network | `ca002a4da732b3927de457069005ec9c54b51e7c21b837e17ba0448a04fee7df` |
| `48-ram-stage2.png` | Stage-2 attempt refused (occupied cells) | `ff0e4970c7e85a4fdadc7eb6c2c064888940760f5cab17936c1facd6f705d93b` |
| `49-boss-awakening.png` | Guardian bar `6 000 / 6 000 HP`, AWAKENING | `0506e91056d9d1262a12a57caa9bcfb3bbd903ce7d34133c0d44f4a353a08319` |
| `52-boss-rift.png` | Guardian RIFT phase, `4 140 / 6 000` | `85a090a9af6ce1f9d1845bcb70acc4a6562dbe855a6a17a11b5c9f3e73358fc7` |
| `53-boss-overload.png` | Guardian OVERLOAD phase | `dda5479ffed3920a66c2b071a5a911e4404f2d6e782ed13e44d6f6597ab7cc32` |
| `54-boss-last-seal.png` | Guardian LAST_SEAL, `1 740 / 6 000` | `c38881e32ac3a025479f58d2df88a429ec8ea6318ee877caa8131665712184d4` |
| `55-boss-chest-beam.png` | Chest beam charge: white core, cyan/pink beams | `c876a151a190dacd2b028a6a84e2a3e64eb22fdb404849acbf8b526dc450e33d` |
| `58-boss-kagune-eruption2.png` | Kagune eruption star + ground rings | `e5e63296b18a1b8dc6ae6eca0f226182b4f57dc9655f4f314f98b72e263c394b` |
| `59-boss-small-kagune.png` | Small-Kagune ring cast | `c886261aa45876e6a9eb6e54dfbdd3f15def72691521029dfb82d3d0e5e3e85b` |
| `62-showroom.png` | Showroom: static boss, tentacles, wave mobs | `4bd3ffebd5c06b4ac21a8d6d645b2ae16ab4871f886d97f3457cf50351987209` |
| `64-showroom-lineup.png` | Showroom lineup, Core overlay and runes lit | `286a201affa1927c34ebea73de051d087ff4e89cfa43ee3d5c8551fe1f1821a3` |
| `66-wave7-combat.png` | Wave 7: `Хранитель Бездны` bar, multipart Kagune | `31b27fc5d0335b9b5b6c18717dd56162d51f13c55a015ff1f4363a7592deb86f` |

## Findings

**N-01 — AuthMe 6.0.1 pre-join dialog blocks this client (production risk).**
`plugins/AuthMe/config.yml` had `settings.restrictions.dialog.preJoin.enable:
true`. Paper shows that dialog in the configuration phase; this Fabric client
never answers, the configuration phase times out at ~30 s and AuthMe kicks with
`Login timeout exceeded`. Reproduced on every join (`06-after-kick.png`,
`07-kick-generic.png`, `08-stuck-connecting.png`). With the dialog disabled for
the acceptance run the client joined immediately. This is not End Rift code and
was not changed permanently: the owner must decide whether to disable the AuthMe
dialog or ship a client that answers it. Until then a normal join through this
client can be kicked.

**N-02 — Death blocks teleport, not the event.**
A first teleport into the arena dropped the tester from y=106 into spectator →
survival and killed them; `minecraft:tp` then silently refused to move the
removed player (`11-teleport-blocked.png`). After respawn the same teleports and
wave starts work. Documented as an operator procedure, not a defect.

**N-03 — `cmend test wave 6 capture` cannot work on this build.**
Wave 6 is the Rift Ram siege (`EndRiftObjective.objective(6) == RIFT_RAM`), so
`spawnTestWave` never spawns the ritual-sphere display that
`prepareSandboxRitualCapture` requires. The command therefore always answers
`Тест захвата отменён: не удалось поместить живого участника в печать`. The
siege itself works and was verified with `cmend test wave 6 combat`; the
`capture` test path is stale and must be removed or renamed before the next
acceptance run. It never affects a production wave.

**N-04 — `cmend test ram 2` is correctly refused on an already-built site.**
`WAVE_SIX_STRUCTURE_REFUSED reason=occupied cell=2064,72,2040 type=LIGHT`
(the previous stage is still standing). Stage 2 needs a fresh sandbox or a
tower teardown; the refusal is the intended protection of occupied cells, not a
miss.

**N-05 — `cmend test visuals mobs` cannot be sent over RCON.**
The RCON client rejects the reply: `Warning: invalid packet size (4128)`. The
showroom and the per-wave tests were used instead. The command needs a shorter
reply payload before it can be part of the RCON acceptance script.

**N-06 — The armored Ram body was not captured close-up (visual gap, not a missing asset).**
The siege tower, trenches, plates and HUD were observed, but the run did not play
the ram breach and never framed the armored Ravager body. The ram textures do
exist in the client source
(`CopiMineClient/src/main/resources/assets/copimineclient/textures/entity/end_rift_ram.png`
and `end_rift_ram_armor0..3.png`), so this is an unobserved visual row
(`NATIVE_BLOCKED` for the armor reading), not `BLOCKED-ASSET`. The only
`BLOCKED-ASSET` item remains the Wave 7 V4 zip content already listed in the
ledger.

**N-07 — Two-player abilities could not be observed.**
The sphere capture message asks for a second living participant for Q/W/E. With
one client on the host, duo-only HUD and ability paths are `NATIVE_BLOCKED`
(needs a second authenticated client), never a pass.

## Blockers

- The formal signed native receipt (`artifacts/minecraft-26.3/native-acceptance/acceptance.json`
  + `acceptance.sig`, Ed25519, `MIGRATION_ACCEPTANCE_PUBLIC_KEY`) was not
  produced: no acceptance signing key exists in the workspace or environment,
  and `validate_native_acceptance.py` requires `customModelRendered` and
  `shaderRuntime` client checks that this run did not assert. The lock candidate
  therefore stays `nativeVerified: false`; the stills above are evidence, not a
  signed acceptance record.
- The armored W6 Ram body and the Wave 7 V4 zip contents were not read visually:
  the Ram textures exist in the client source, but no close-up acceptance frame
  was captured, and the V4 zip is not extractable. The Ram row is
  `NATIVE_BLOCKED` (visual gap); the V4 zip stays `BLOCKED-ASSET`.
- `cmend test visuals mobs` and the wave-6 `capture` test mode remain blocked by
  N-03/N-05 until fixed.

## Not exercised in this run

- Full end-to-end play of any wave: each wave was spawned and inspected, not
  fought from the first mob to the wave-clear condition. Wave 1 charges were
  never delivered three times, and the Wave 7 trials/Echo duel were not played.
- The Wave 6 ram breach: the siege structures, trenches, plates and HUD were
  observed, the armored body was never framed close-up and the wall was not
  breached.
- Death and disconnect mid-wave: the run had one client and the AuthMe
  relaxation was already rolled back, so no player death or disconnect was
  induced while a wave was live. `restart` and `cleanup` were exercised instead
  (server-authoritative section above).
- Duplicate callbacks (double credit for one plate, one portal, one charge) are
  covered by the contract suites, not by a burst of real duplicate events.
- Load profiling at 2/5/10/11/20 players and 32+ in the dungeon stays
  `BLOCKED`; only the synthetic packet model exists.

Anything not observed in a real client stays `BLOCKED`/`NATIVE_BLOCKED` in
`V7_TRACEABILITY_MATRIX.md`; this file never upgrades a row without a still or a
recorded client observation.

## Follow-up 2026-12-02b — the two test-hook defects are fixed

Commit `b18e974d` closes N-03 and N-05 in code. The native run above keeps its
original statuses; this section adds proof of the fix, not retroactive evidence
for the earlier jar.

| Step | Result |
|---|---|
| Source | `b18e974d` on `deepseek/end-rift-v7-full-rework` |
| Jar | `d1be213bb5ab702e79588b82a14c669af08936404515182c07764c13d9dd9e27`, 3 127 804 B |
| Strings in the built class file | `fullDetail=server-log` and `ритуальной сферы и захвата` both found in `CopiMineEndEvent.class` |
| Local gate | `powershell -File build/tools/run_gate.ps1` → `GATE_EXIT=0` |
| CodeRabbit CLI | `coderabbit review --committed --base-commit be2d37d5 --agent` → `findings: 0`, 9 files reviewed, exit 0 |
| `git diff --check` | clean (added lines normalised to the per-file EOL style) |

N-03. Wave 6 is `RIFT_RAM`; the ritual sphere is never spawned. An explicit
`cmend test wave 6 capture` is now refused before `spawnTestWave` with
`Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет;
используйте /cmend test wave 6 combat.` A bare `cmend test wave 6` selects
`combat`. The dead `prepareSandboxRitualCapture`, the candidate UUID field and
the candidate reordering in `attemptRitualPrisonerCapture` are gone; the legacy
restart path for a save that still carries a ritual sphere is untouched.

N-05. `cmend test visuals mobs` no longer overflows one RCON packet. Every
`MOB_VISUAL` line goes to the server log, the sender receives at most
`MOB_VISUAL_SENDER_LINES` (12) detail lines, and the reply ends with
`MOB_VISUAL_TOTAL=<n> distinctVisuals=<m> roles={…} senderLines=12
fullDetail=server-log official_phase_unchanged=true roster_unchanged=true
victory_unchanged=true`.

### Live baseline on the old jar `2a576fa9` (before the swap)

Captured through the same RCON helper that the "after" run uses, with no player
online (`wave=0` at the start):

```
== cmend test wave 6 capture ==
Тестовая волна не запущена; причина записана в серверном журнале.
== cmend status ==
wave=0 event-mobs=0 boss=none
```

The reply is the generic spawn failure, and the server log contains no line for
that attempt (`grep -n "capture\|захват\|TEST_WAVE"` → no match), so the
"причина записана в серверном журнале" hint points at nothing. After:

```
== cmend test showroom ==
== cmend status ==
wave=0 event-mobs=86 boss=…
== cmend test visuals mobs ==
MOB_VISUAL uuid=… role=… clientVisual=… boundViewers=0 resource=…
… (all 13 reported mobs, no cap, no per-line log)
MOB_VISUAL_TOTAL=13 official_phase_unchanged=true roster_unchanged=true victory_unchanged=true
```

`latest.log` held exactly one `MOB_VISUAL_TOTAL=13` line and zero
`MOB_VISUAL uuid=` lines, so the whole detail block went to the sender only.
The showroom needs `cmend cleanup confirm` (a bare `cmend cleanup` just asks for
confirmation and clears nothing).

### After the swap to `d1be213b` (same RCON helper, no player online)

```
== cmend test wave 6 capture ==
Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет; используйте /cmend test wave 6 combat.
== cmend status ==
wave=0 event-mobs=0 boss=none
```

```
== cmend test showroom ==
SHOWROOM готов: статичны boss, щупальца и все варианты волновых мобов. Официальный phase/roster/victory не изменены.
== cmend test visuals mobs ==
… 12 "MOB_VISUAL uuid=" lines (13 reported, the cap drops the 13th) …
MOB_VISUAL_TOTAL=13 distinctVisuals=13 roles={RITUAL_GUARD=3, WAVE_GUARDIAN=3, WAVE_MOB=3, ELITE=3, RITUAL_CASTER=1} senderLines=12 fullDetail=server-log official_phase_unchanged=true roster_unchanged=true victory_unchanged=true
```

The reply is 14 lines and `mcrcon` accepts it; `latest.log` contains 13
`MOB_VISUAL uuid=` lines (all detail) plus the same summary. `cmend cleanup
confirm` then returned `wave=0 event-mobs=0 boss=none`, `occupied=0`,
`gate=RESTORED`.

Deployment facts: backup `/opt/copimine-game/backups/end-rift-jar-20261202T195608Z`,
installed `d1be213b…`, `Done (46.289s)`, `severe_or_error_count=0`. CI run
`46806650626` for `b18e974d`: all three jobs success.

Residue noted, not hidden: the showroom leaves `bossPhase=LAST_SEAL` in
`cmend status` with no boss alive (`clearBossOnly` does not reset the field).
`configureBoss()` assigns `BossPhase.AWAKENING` on every spawn, so it cannot
leak into a real fight; `endUnlocked=false`, `victory=NONE`.
