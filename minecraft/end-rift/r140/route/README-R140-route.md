# Public six-wave route (R140)

## Contract

The event now has six public waves. After V (Black Fog), the existing personal Echo is VI. The previous Ram encounter remains archived and cannot be started with the public wave command or resumed as active VI.

The durable Echo slot remains **7**, phase `WAVE_7`, existing receipt schema, reward identity, network scene/role IDs and music asset IDs remain unchanged. The boss sentinel 8 also remains internal. `CompactFlow.next(5)==7` is intentional. The public route mapper translates only at command and presentation boundaries. Internal packets to gameplay renderers retain their original semantics to avoid accidentally activating Ram-specific handlers. The public command accepts 1–6; 6 maps to the existing Echo, 7 is rejected. Public status, feed events, admin snapshot, site API, route guide, messages, help, button list and builder label reflect VI. The boss appears as a boss phase, not another numbered wave. The unused Ram slot maps to the archived state, never a playable Echo alias. Music commands use VI naming for the existing Echo asset.

## Build and integration

Exact R139-v2 input SHA-256 `fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c`; route-only overlay output SHA-256 `1f80a126ef788a85d52dce288b22bd1c327b6fb83bf2157563129e3fa8403408`.

```text
python build_route.py --base R139-v2.jar --out R140-route.jar --lab <Minecraft/Fabric lab> --jdk <JDK25>
python check_route.py --jar R140-route.jar --lab <Minecraft/Fabric lab> --jdk <JDK25>
```

This recipe accepts an independently reviewed composed input with explicit `--merged-sha`. Apply the route overlay after overlapping method-level changes rather than replacing entire classes; checked call sites and counts must match. Every entry outside the enumerated class edits/new helper is verified byte-identical. No external dependencies fetched.

`RiftService` patch sites: public wave entry wrapper (existing internal body retained and labeled), afterIntermission announcement, statusLine, completeWave/finishVictory feed fields, music command normalization and diagnostic loop skipping archived Ram. Additional patches: `WaveClear` public compare/message boundaries, command/help/help-text, private battle errors, admin range/button list, website snapshot, builder display label, objective title and route guide. No route state machine schema is rewritten.

## Verification

* 401 command boundary values, all existing enum phases, preserved internal next-wave function, archive exclusion and music labels.
* Native Fabric loopback practice: actual authorized command rejected VII and started VI. Clearing reported VI, resume rebuilt same canonical Echo. Solo completed its real Echo + released zombie, hitting the boss entry naturally (27 + 3 successful native attack packets).
* Native two-player V-to-boss: all five fog cycles and normal intermission seals, then public VI while internal `WAVE_7`; 615 successful Wave V attack packets, two distinct Echo and two distinct zombie deaths (54 + 6 successful packets), guest/foreign ownership controls, no archived Ram actor, actual `BOSS_ACTIVE` transition. V clear and resume tested in same route.
* Genuine R139-v2 isolated legacy save created with existing VII, then R140 loaded same generation and certified saved receipt, native resume, solo real Echo + zombie and actual `BOSS_ACTIVE`. No on-disk enum/schema renumbering required.

These are server-native and packet checks in a disposable environment. No graphical client, audio playback or production change. Raw test fixtures, private signing harness, player material, logs and world files are not included.
