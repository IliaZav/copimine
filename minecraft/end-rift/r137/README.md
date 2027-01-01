# CopiMine R137

Exact integrated artifact SHA-256: `130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd`, 79,844,368 bytes. Built against exact R136 using the collision-detecting merge script.

Changes:
- Wave I's four authoritative charge checkpoints survive release and range interruption; only incomplete progress is discarded. HUD receives the server-authoritative state.
- Server-only exact native Carrier identity, dimensions, SCALE and interpolation cadence for the existing Grim/PacketEvents tracking and checks.
- Native custom damage registry definitions retained under known-pack negotiation.
- Existing anti-cheat checks, runtime punishment configuration and vendor JARs remain unchanged.

Validated in isolated authenticated non-operator native Minecraft 26.4 sessions, including actual TCP movement, carrier contact, knockback, item use and release/resume. The final direct and simulated-latency horde runs completed without disconnect, with 2,547 legitimate held-use ticks, 443 accepted hits, three genuine deliveries, and no Hitboxes flags. Direct run had zero NoSlow; latency run had three transient flags which decayed. Deliberately invalid movement still triggered detection. Native registry, vanilla controls, shop inventory and charge HUD regressions passed.

Production-source modules and focused regression tests are included. Full signed-network QA artifacts, raw logs, world fixtures and private audit detail remain in the local test workspace, not in this public branch. The carrier adapter is limited to the exact validated native entity; future custom entities require individual geometry/collision verification.
