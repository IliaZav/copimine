# R137 native custom damage registry compatibility

Exact supported runtime: Minecraft 26.4 / PacketEvents 2.15.2+15c3cc2-SNAPSHOT. Server-only configuration and native registry snapshot preserve the two CopiMine custom damage definitions under normal known-pack registry negotiation. All values come from the authoritative running server registry; no aliases, check exemptions, packet rewriting, or punishment changes.

Integration adds the dedicated server entrypoint `me.copimine.fabric.anticheat.DamageRegistrySnapshot` and server-only Mixin configuration `copimine.pe-damage-registry.server.mixins.json`. Merge the associated class entries and manifest additions; no client configuration changes.

Isolated native regression checks both full and optimized registry definitions and actual native DamageEvent packet decoding. All 53 entries resolve, and vanilla registry behavior remains unchanged. The live shop item registry regression independently verifies all 28 shop products; representative flight, timed revocation, haste, teleport and elytra boost emit the native synchronization packets.

Standalone damage candidate v2 SHA256 `bcab632f462252155fb718199abdfdca864770b1a55a4389f8d4f1da276e15e0`. Combined release has its own independent SHA. Publish source only; never include private QA logs, worlds, or credentials.
