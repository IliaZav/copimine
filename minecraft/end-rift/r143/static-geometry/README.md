# R143: exact ordinary living entity registry compatibility
R142 knew Carrier and three specific Riftling types. Add six native identities only; there are no aliases to vanilla entity IDs, no new check exemptions and no threshold changes. Nine existing/more Riftling-family rows plus the separate Carrier mapping use real runtime registry IDs; compile the single source with Java 25 against the exact release and its Fabric dependencies and replace only RiftlingRegistrySnapshot.class.

| New identity | Native raw ID in exact 26.4 | width × height | native update interval |
|---|---:|---|---:|
| copimine:riftling |169|0.8 × 1.5|1|
| copimine:rift_warden |173|1 × 2.9|1|
| copimine:rift_marksman |174|0.65 × 2.1|1|
| copimine:rift_archmage |175|0.65 × 2|1|
| copimine:spire_harbinger |176|0.8 × 3.4|1|
| copimine:fog_shade |177|0.6 × 1.9|1|

The new types inherit ordinary living-entity geometry. Native pose metadata for standing/crouching and living scale at 0.65, 1, 1.5 were verified through actual 26.4 server packets, PacketEvents wrappers and transaction-lagged Grim data. Positive and negative Reach checks remained meaningful. Climb/death/sleep and movement-dependent actors are not inferred from generic aliases. No ordinary sleep-producing AI or setPose calls for these event types exist in the exact baseline; hypothetical forced sleeping on them is outside this certification.

The remaining 13 custom entities are intentionally NOT added: Tower/Bastion have progress-based hard collision and collapsing, Guardian has conditional solid hull and phase anchor, Echo and Ram deliberately do not push, Tentacle has dynamic dimensions and role/grip-dependent pickability, Portal/Seal are non-pickable structures, Obelisk/Core are non-pushable structures, Fireball can be struck/reflected, Statue is a special victory actor, PortalGiant derives from Zombie and needs zombie-specific dimension/age metadata proof. Do not equate any of these to ordinary living bodies. This addition is a scoped compatibility improvement rather than complete certification of all actor mechanics.

QA uses prior R138 carrier/riftling fixture helpers, with expanded list, real native posture packets, native scale and stepped actor transaction cases, negative controls for unmapped dynamic types and all 163 vanilla IDs. See QA.json. All tests are isolated loopback-only.
