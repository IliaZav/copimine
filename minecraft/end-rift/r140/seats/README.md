# R140 initial core seats

This source-only overlay targets the exact R139-v2 artifact listed in component-manifest.json. It implements selectable entrance rune count and stable attempt identity. Resource offerings and activation visuals are the separately composed CoreOffering component, not included in this standalone seat artifact.

### Behavior

- Stand in the arena and look at the same authorized altar. Run `/cmend core set 1` through `/cmend core set 10`; the selected number is exactly the number of entrance runes and the number of actual eligible participants required. One distinct player per rune. Existing command authorization, signed altar/furnace/arena validation, authentic room-token admission, 200-tick charge, world boundaries and actual event route remain intact.
- Positions are chosen from deterministic, evenly spaced ring candidates, roughly 4–8 blocks from the altar, with non-overlapping 1.5-block activation footprints. Each requires a loaded, sturdy safe floor and clear body/head volume. No new block-edit authority, no terrain placement or removal at generated positions. The original signed route and its existing migration permissions are unchanged.
- Configs without the new seat schema keep their original signed layouts and previous behavior; older stored difficulty settings remain readable. Explicit new setup is bounded to 1–10. Malformed new data fails closed instead of silently assigning free slots. The selected positions and attempt key are in the same atomically written core properties. Repeating the same setup or changing only the number before start retains its key; an official started attempt is durably marked used. A new setup after an actually started attempt gets a new identity. An unresolved failure writing the used receipt refuses new setup in that session; official active reattachment reconciles it.
- `/cmend core status` reports the selected rune count. While an event is active or a signed restore is pending, the original command denial continues to apply. Existing legitimate admin diagnostic start commands remain diagnostic; no new bypass or privilege.
- This module supplies `CoreSeats.setupKey()` and `setupUsed()` to the separate resource component. That component is responsible for making pooled resource payment and activation a prerequisite for the ordinary entrance gate.

### Build and checks

Use JDK 25, Python 3.11+, the matching mapped client/server runtime and dependencies. Windows build:
`python package_seats.py --base R139-v2.jar --jdk JDK --lab mapped-server-lab --client mapped-client.jar --clientlibs client-libraries --out CoreSeats.jar`.
The baseline digest is verified before modifying exactly the manifest's class entries. Run the persistence regression:
`python tools/run_properties.py --jdk JDK --classpath "<built candidate and mapped runtime dependencies>"`.

Isolated native checks against the exact component:
- Two and ten authenticated participants: actual authorized commands create exactly N live runes and genuine stage-qualified token pledge succeeds; missing, shared and airborne seats prevent/reset charge; 200-tick native hold begins Wave I with exactly N accepted roster members, durable admission records and no foreign observer. The fixture establishes the previously completed room-stage boundary rather than replaying whole dungeons.
- Non-operator, out-of-range count, insufficient safe terrain and running-event reconfiguration all denied without changing prior setup. Resizing then selecting original count before start preserves attempt key and positions. Native ordinary token rejected, authentic route token consumed. All author route records and non-authorized arena floor kept unchanged.
- On four read-only copied production terrain regions with original eight-rune signed route, all counts 1–10 found safe layouts and the native command generated exactly ten live rune actors. No signed map, real player data or machine paths are redistributed.
- A true second JVM resumed the saved ten-seat setup with the same exact positions, attempt UUID and ten native rune actors; no new setup or consumed receipt.
- The pure configuration regression checks legacy fallback, stable key, persisted used status, malformed schema/count/key, overlapping and out-of-envelope positions.

The standalone check does not claim release-level resource charge visual verification or full boss-route replay; these are covered by combined acceptance tests.
