# R137 native carrier compatibility

This server-side adapter is scoped to Minecraft 26.4 / PacketEvents 2.15.2+15c3cc2-SNAPSHOT / GrimAC 2.3.76-6fa07ea. It gives the event carrier its own exact native entity identity and base dimensions. The normal Grim transaction-compensated SCALE, interpolation, collision, and combat checks remain in use. No vanilla aliases, check cancellation, punishment changes, player-wide exemptions, or client packet modifications are introduced.

Production integration adds:
- server entrypoint `me.copimine.fabric.anticheat.CarrierRegistrySnapshot`
- SERVER-only Mixin config `copimine.pe-carrier-geometry.server.mixins.json`
- the compiled classes corresponding to the six sources in `src/`

Standalone test candidate (exact R136 base only) SHA256: `0387b80d5406d694988e0391f52f28a0da3c16d8b9953d22d28176aa730870d7`. The combined release JAR has independent SHA.

Isolated native verification:
- actual Minecraft spawn codec and PacketEvents decode preserve the precise carrier identity
- native and compensated dimensions match at all three tested scales; native attribute update preserves transaction timing
- existing vanilla registry and combat controls pass
- no check family or punishment rule is disabled

This adapter is intentionally limited to the tested carrier. Future mechanics require their own native geometry and movement acceptance tests, not generic entity substitutions.

The server-side adapter also supplies the exact native carrier update cadence to Grim?s existing stepped interpolation. Minecraft 26.4 derives both updateInterval and interpolationSteps from EntityType.updateInterval(). Registry snapshot verifies this field; native transaction test checks vanilla and carrier cadence, path delivery and final position. No movement or checks are exempted.
