# Wave VI — siege contact tells

Scoped variation of the exact **0.14.8+26.4** baseline `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`. Does not alter `RiftService`, boss, arena generation, entity models, assets, clock lengths, payload registry, dimensions or loot.

## Gameplay

The old battery sent the damage marker at arm/launch but applied damage to the changing party at impact. A player joining after launch or using a client without Wave VI FX could take an unmarked blast; the same was true after exiting/re-entering. A warning is now tied to the exact shell, surface and active connection present at its delivery. A visible tell must be at least 16 ticks old. A correction at launch starts a new receipt; an unchanged tell keeps its age. A player with a newly ready client may still take contact if warned at launch and given the full grace window, not if admitted after launch. Leaving the active party or losing the negotiated visual path drops the receipt. Original launch path, real collision, matched face, radius ≤3 blocks, cover ray, one-hit-per-volley, actual accepted damage, old-client visuals and cancellations are retained.

## Visuals

The mortar gets a low layered chipped rim and six compressed stone indicators. Four raised, steel-and-brass-looking fins distinguish the cannon. All faces are anchored in the outward side of the actual contact plane on floor, walls or ceiling, and the mouth of the rim is clipped at the same three-block radial limit as the hit. No additional packet/texture/render-pass budget. Progress is phase-continuous when the same warning packet is refreshed at launch; the mesh uses time left, not percentage of each individual packet's lifetime.

## Checks

`bash build-wave6.sh` requires a pinned local official Minecraft 26.4/Fabric 0.20.1/JDK 25 SDK by default next to the layer under `../runtime`; alternatively give the SDK, exact input jar and output jar as arguments. It checks the input SHA, exact scoped ZIP read-back and both client geometry contracts at all LODs. `bash run-native.sh JAR SHA baseline|green` runs actual Fabric/Minecraft projectile contact on a disposable flat dry surface with five synthetic players, no rift state mutations or production services. Both forms exercise initial recipient, launch recipient, late entry, same-connection re-entry and legacy client. Rendering contracts use actual code-emitted vertices, not a live playtest or screenshot of a real map.

## Exact isolated evidence

Layer SHA-256: `618bb4f0d00f6ec1ec894420e09aef003a53cffe1b0f70a89c19207c0daeeb61` (this is the Wave VI test layer over 0.14.8, not the combined release).

The checked-in stock source of `SiegeSpellMesh` predates the exact live Sentinel paths. Do not compile it over the release. The reproducible ASM step validates the exact stock class SHA and changes one call inside `emit`. Comparison checks all 18 other methods, including Sentinel lane/thread. `SiegeVisualFrame`, `SiegeBattery$Contact`, wire registration, textures and models are byte-identical to the input.

| Native test | Arm witness | Launch witness | Late arrival | Same connection re-entry | No FX |
|---|---:|---:|---:|---:|---:|
| Stock mortar (RED) | 14 | 14 | 14 | 14 | 14 |
| Candidate mortar (GREEN) | 14 | 14 | 20 | 20 | 20 |
| Stock cannon (RED) | 11 | 11 | 11 | 11 | 11 |
| Candidate cannon (GREEN) | 11 | 11 | 20 | 20 | 20 |

Values are final health points. Both dedicated instances stopped successfully. This isolated proof is not footage from the installed client, an arena terrain scouting run, or production acceptance.
