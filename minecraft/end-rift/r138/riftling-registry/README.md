# R138: Riftling movement compatibility

A standalone, server-only integration for the exact Minecraft 26.4 / GrimAC / PacketEvents versions already used by R137.

The three native Riftlings (skeletal, arachnid, ender) previously lacked a distinct recognized identity in the movement predictor. The adapter resolves only their exact native registry keys, preserves the real living-entity hierarchy, uses certified base dimensions, and supplies the native one-tick update interval. Existing compensated attribute updates, collision prediction, and checks stay active. No flag exemptions, vanilla aliases, or check-threshold changes.

The existing CarrierRegistrySnapshot version gate is reused. Keep the original R137 Carrier entries and append this release's server-only mixin config and server entrypoint to fabric.mod.json. Compile the six Java sources against the pinned server and dependency classpaths; use copimine.pe-riftling-geometry.server.mixins.json.

## Validation
- Before: ordinary native movement alongside the W3 skeletal mob produced a false-positive NoSlow sequence and disconnection at production-equivalent thresholds.
- After: eight authentic native movement probes showed no NoSlow increase, including movement with three Riftlings and a live W3 crowd. The independent invalid-movement control still produced a NoSlow detection. Native geometry matched at three scale values; near/far Reach controls remained discriminating; the original Carrier and all 163 vanilla registry mappings were preserved.
- The crowd scenario tests movement and collisions, not successful closure of a portal. Portal behavior is validated separately.

This is a scoped compatibility change, not a blanket claim about every custom CopiMine mob.

## Integrated R138 verification
The exact merged artifact (SHA-256 751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398) passed eight ordinary native movement scenarios at production-equivalent thresholds. The W3 crowd test included 240 ticks of legitimate shield use, 157 movement samples, up to 17 nearby Riftlings, and 18 real incoming hits. There were no flags in the W3/normal-movement window; no kick. The independent invalid-movement control still triggered detection. There were six unrelated Timer detections immediately after the test player's connection, before W3, reported separately rather than attributed to event gameplay. All four recorded NoSlow detections occurred during the intentional invalid-control phase.

The exact same integrated artifact passed the server-side geometry/interaction oracle for Carrier plus all three Riftlings: all four native identities preserved, twelve scale cases, one-tick native update cadence/transaction paths, real pickable and pushable entities, near/far Reach controls, and all 163 vanilla type mappings. Vanilla zombie interpolation remains three ticks.
