# R139 native movement and presentation QA

A real 26.4 game client running the candidate mod and a test-only input/observation helper joined an isolated 26.4 Fabric server from a disposable local game directory as an authenticated, non-operator Survival player. The test only uses ordinary keyboard movement and item-use input; no synthetic movement packets and no anticheat exemptions were used. The production-equivalent movement checks remained enabled. Server and client used the same artifact in every case. The client used a private noninteractive desktop and the OpenAL null output device.

## What was measured

- Actual game renderer extraction returned world positions for visible fireballs. Consecutive frames were compared to the originating obelisk's constant authoritative projectile displacement at the measured fractional tick. Spawn, reflection, impacts and removal are distinct events; the linear-flight metric is not a screenshot or a latency guarantee.
- In the R138 control, the rendered displacement error exceeded 0.2 block in 23 of 56 visible frame pairs (95th percentile 0.569 block). Across 10 physical fireballs the median client displacement was 0.508 block/tick, versus 0.94 authoritative.
- The standalone W4 v3 candidate showed 455 visible frame pairs from 17 fireballs. Only the first spawn pair exceeded 0.2 block; 95th percentile was 0.00003 block. The median client displacement was 0.940 block/tick. The 20 initial combatants and 19 native shells were observed during normal activity. A real native tower-blast handler invocation damaged the armored player and the client moved more than 15 blocks outward. Separate encounter tests exercise the destruction trigger itself.
- Standalone phase-II warning: 70 actual vanilla shallow lava cells mapped to PacketEvents as minecraft:lava level 7 (raw state 112, fluid height 1/9). Ordinary movement and shield use lasted 120 ticks on warning cells. The transaction-compensated client mirror and native server both returned to air after cleanup. No violation was recorded during this contact test.

## Scope of the anticheat check

Two prior-release phase-IV proximity/grapple tests recorded NoSlow on legitimate key input, without disconnect. The exact cause was not established. This release does not weaken anticheat decisions, add event/player exemptions, or substitute approximate vanilla mob aliases. Startup timing reports from a local game are not mixed with in-encounter results.

On the standalone W4 v4 under 80 ms simulated round-trip delay (12 ms jitter), 366 visible frame intervals had a 95th-percentile displacement error of 0.061 block. One above 0.2 occurred at spawn. Twenty opening mobs, 19 shots, 32 damage events and a 16.48-block outward knockback were observed, with no Grim flags during the encounter.

Initial assembled candidate (prior to the phase-III lifecycle correction): 22636310039f2ff08790ad631032457fb7eab879ab1a0d97074cc1dccee8722e. Independent headless native Reach controls passed: near targets accepted and distant targets rejected for a vanilla zombie and four supported CopiMine types. All 163 vanilla entity IDs remained unchanged; native and compensated movement intervals matched (custom 1, vanilla zombie 3).


On that initial assembly, all 19 native tower shells were drawn. Across 454 consecutive frame pairs from 18 visible shells the 95th-percentile displacement error was 0.00004 block; none exceeded 0.2. The signed player took 30 damage events amid 20 guards, with 319 native / 320 compensated shield ticks and no violation during W4. The tower blast at 3.28 blocks reduced armored health from 20 to 18.25 and produced 23.77 blocks of subsequent outward movement over 33 ticks. Separate shallow-warning traversal observed 120 native / 119 compensated wet ticks, 118 moving ticks, zero flags, and restoration to air on both sides.

## Final corrected release

Final artifact: fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c. The native session completed without disconnect, registry warnings or dropped renderer observations due to nonconsecutive ticks. Wave IV: 20 guards, 19 shots, 29 damage events, 321 shield-use ticks, zero in-scenario flags; armored health 20 to 18.33 on the blast and 15.04 blocks of outward movement over the next 33 ticks. From 355 visible frame pairs across 16 shells, rendered displacement error was 0.059 block at p95 (0.569 in R138); four larger corrections were confined to the first birth interval.

Warning traversal: 70 real shallow cells, 76 movement ticks, no flags, and native/compensated restoration to air. In ordinary boss II, the player spent 177 ticks in lava, encountered 13 damage events and produced zero violations. Boss III: four damage events and 559 native/compensated shield ticks, zero violations. Ending the active-buff practice no longer crashes the server and did not leave the temporary attribute or actor behind; separate stop, shutdown and active-sound checks are documented under lifecycle. Standard near/far Reach controls passed again on this exact artifact.

Known exception: boss IV still flags legitimate shield movement (25 NoSlow records in 680 ticks, without a disconnect). Two R138 controls had recorded 16 in 460 ticks and 9 in 900 ticks. One observed grapple lasted around 2.3 seconds and the local client received native self-motion packets during that interval. Neither a single underlying cause nor resolution of this pre-existing risk was demonstrated. No anticheat check or threshold was disabled or softened.
