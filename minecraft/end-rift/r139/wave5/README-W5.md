# Wave V: immediate opening pack (R139)

The existing Wave V encounter deliberately held all opening actors for the first 220 active ticks. Because an empty eligible-party branch also paused silently, the start could present no actors and no explanation. The fix removes only the wait for actors: the original 720-tick first combat clock, warning, shelter geometry, real fog exposure, saved kill masks, pack scaling and rewards stay intact.

* Opening combat packs materialize on the first director tick with an active participant. In an authorized **practice** attempt an admitted Creative observer can see the reserved initial pack inside the arena; this does not run the clock, grant kill credit, or start exposure. Spectators and guests cannot use this to start a pack.
* Short jumps, low obstacles and stairs inside the combat footprint no longer suspend combat solely for leaving the physical fog mesh. The original ground and shelter tests still gate the warning transition, live hazard and exposure; the combat presence extension does not add a new damage volume.
* When no eligible fighter is present, authenticated roster members in the arena world receive a brief action-bar explanation. No forced game mode, teleports, exemptions, changes to other waves or unconditional wave advances.

## Build and verification

Overlay input: R138 `751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398`. Only the existing `WaveFiveEncounter.class` and new `WaveFivePresence.class` change. The overlay recipe patches checked method signatures/call sites in the exact input (including earlier fog patches), then verifies every unrelated member is identical. The Windows build helper accepts an existing Minecraft 26.4 / Fabric lab and JDK 25; it does not fetch dependencies.

```text
python build_patch.py --base R138.jar --out W5-release.jar --lab <lab> --jdk <jdk25>
python check_arrival.py --jar W5-release.jar --lab <lab> --jdk <jdk25>
```

The arrival contract covered 61,150 combinations: exactly the 220 early ticks change the unsettled reservation, and settled slots never respawn. Private loopback Fabric trials used signed synthetic peers, actual entity instances and Survival attack packets. The unmodified release showed no actors for 345 ticks in Creative and first materialized its ordinary Survival pack at tick 229 from the command. The new pack appeared at tick 9 in the solo restored-terrain trial, and tick 4 in a separate two-player arena. Both cleared and resumed the wave, preserved its combat clock while only a Creative tester was present, rejected unauthorized attacks, completed all five fog cycles and reached INTERMISSION_5 exactly once. Post-completion observation: 40 ticks without further Wave V actors. These are server/packet acceptance trials, not screenshots or GUI playtesting.

No signing harness, player material, raw logs, deployment settings or world data are included.
