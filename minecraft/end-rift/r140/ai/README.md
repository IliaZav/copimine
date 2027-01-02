# CopiMine R140: phase IV combat rhythm and locomotion

## Runtime delta
* The old close hand set its next ready tick to 698 ticks in the future, then treated any value greater than 600 as a clock discontinuity and cleared its just-created cast on the next tick. The stale-clock check no longer cancels legal wind-ups. Active warning, hit geometry, 40-tick hold window, native throw and recovery animation are unchanged.
* When IV is vulnerable and no other cast owns the slot, the existing circular attack receives the first available slot regardless of which range lane the player previously occupied. It still verifies the actual center floor, body clearance and two traversable escape corridors, then uses the original orientation, thirty-tick warning, six moving passes, damage rules, particles and sounds. It cannot run on an untraversable footprint. Repeats respect the native per-family cooldown map and normal checkpoint API.
* Existing aimed single-hand and simultaneous group-grab casts share an exclusive slot: eligible members are selected by least recent primary focus, with native distance as tie-breaker, and the original arrest, throw and geometry checks are kept. Party pressure scales through shorter idle time, not reduced warnings or extra simultaneous hazards. A team grip still covers at most four valid members.
* The ordinary IV body now samples the same authored idle/run blend as phase I. Committed IV abilities use their authored IV poses. Existing stride/foot tracking, R139 presentation cleanup, cinematic, victory, audio and hit balance remain unchanged.
* No global fang filtering is installed. On the pinned release the actual EvokerFangs producers are the Wave VII archmage, gated by waveSevenAlive and its own generation, and dungeon Evokers. The IV repertoire has no evoker-fang producer, and no such actor was observed in the native fights below. This does not identify a visually similar effect from a screenshot.

## Files and placement

Rewritten classes/methods:
- event.LastSealController: tick, eligible, begin, finish (scheduler, fair focus and recovery constants only).
- event.CompactHands: tick (age guard, readiness, fair focus).
- client.PhaseFourMotion: sampleScoped (ordinary pose dispatch).
- Added helpers event.PhaseIVTempo and client.PhaseIVGait. No metadata or gameplay assets touched.

Namespace root for the first two is me.copimine.fabric.event; client root is me.copimine.client. No RiftService, CompactFlow, damage, client renderer hooks, victory or anti-cheat classes are replaced.

## Reproduce

From this directory with JDK 25, Minecraft/Fabric 26.4 libraries and the pinned R139 JAR:

    python make.py BASE.jar IV_PARTIAL.jar FABRIC_LAB JDK_HOME
    python gait.py BASE.jar IV_PARTIAL.jar CLIENT_ROOT FABRIC_LAB JDK_HOME

The builder refuses an unexpected base digest or an existing output and checks the exact ZIP delta. The public native test overlay, test/IVTrial.java, runs inside the existing gated loopback-only QA fixture (not distributed here). Do not install the overlay as a mod in a live world. It uses actual phase practice entry, excludes elapsed warnings from cast counts until the active window begins, compares real packet output to every peer, and includes a real III-to-IV transition test and an unwalkable-lane negative.

## Verification

Same native server, flat authored 26-block-radius trial arena, 2,400 combat ticks. The old solo saw four casts reach the end of their warning and zero rings; 62 additional hand wind-ups ended on the next tick. The old trio had six real casts and 40 such one-tick hand wind-ups. On R140, 17/19 casts reached their active windows respectively: 3.6 times as many across the two runs, with no one-tick casts. Trio primary targets split 7/6/6; one genuine group grab reached all three peers; both fights covered a full six-pass circular attack. It started with thirty ticks of warning at combat tick 32 in both cases. In a separate two-player III-to-IV transition, the first active ring pass arrived at combat tick 55, with an actual two-player group-grab. The closed-moat control never started a ring over an escape path it could not verify. These are isolated functional tests, not a visual acceptance pass for a specific production terrain or a substitute for signed movement QA.

Exact component digest: a96a8574343f50cc0e7127e47d7e6d633443747b2105711e93c8892ea4c3a270. Base: fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c.
