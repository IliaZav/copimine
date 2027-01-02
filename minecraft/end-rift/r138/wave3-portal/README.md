# Wave III: player-driven portal seal

The R137 wave already owns capture, exact live sessions, terrain/range gates, reinforcement pressure, persistent receipts and the final implosion. This patch changes presentation only. It does not grant capture or bypass a guard. It doesn't write blocks or register packets, entities, sounds or music.

* In an accepted channel actual native trail particles travel from the main hand of each selected player to the portal heart. Nearby admitted participants see the same sources; a guest beside them sees zero. A valid solo roster has one source; a party has two, not every nearby body.
* The portal's front and back show two jointed, pale-amethyst bands closing toward each other. Lit segments depend solely on the existing server progress snapshot, with no synthetic timer. At 0% there are no filled segments; stopping a hold removes those that were filled. A small outward vent plays once on a real lost percentage. After 100% the seal stays latched when combat debt remains; the existing final closure runs only on its original server trigger.
* Four outgoing ticks between stream pulses, two native motes per selected hand. Existing particles have seven-tick lives, so residual in-flight motes expire naturally. No glow outline, floating label, hand pose, or screen effect. Max extra quads 32, including latch, with distance LOD.
* R137's native reinforcement cap can leave the ring at 35–37% in the test arena if nobody kills hostiles. This behavior is intentional in the existing code; the visual neither conceals it nor advances around it. The original 220-tick opening, 160-tick hold and 100-tick final closing are unchanged.

## Distribution
Exact reference base: R137 SHA-256 `130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd`. Standalone final whole JAR `68c7305b7fe6c8873ba2c7d1bb5cafcfd7897c15048628676a01152de0bf6454`. Its five-entry overlay SHA-256 `e6fe9f7d2467f065f3f1a4b5c393bed09417cc529711b998c8ea5f5f297c4a7a`.

Changed: `me/copimine/fabric/event/WaveThreeHold.class`, `me/copimine/fabric/event/WaveThreePortalEncounter.class`, `me/copimine/client/WaveThreePortalRenderer.class`. Added: `me/copimine/fabric/event/PortalSealPulse.class`, `me/copimine/client/PortalSealMesh.class`. The build verifies those three input classes match the unmodified R137 reference even when composing with independent overlays, and verifies all other JAR entry contents are unchanged.

## Reproduce in a disposable Windows workspace
Use Java 25, the trusted project R137 base and existing 26.4 game/Fabric libraries. Set COPIMINE_WORKSPACE to the local workspace containing the exact reference and event-2612/lab, or run under that workspace. Adjust JDK/CLIENT paths in build_portal.py if needed. No production config, credentials, player data, or network download is part of these tests.

1. `python build_portal.py BASE.jar OUTPUT.jar` builds an unused output path, its changed-entry report, and overlay ZIP. Supplied source includes the fail-closed ASM transform and native/client helpers.
2. `python mesh_run.py OUTPUT.jar` exercises actual native client-mesh classes with Java headless, comparing both viewing sides, three gates, near/far LOD, action/interruption, hidden/suspended lease, and preserved opening/guard/final implosion geometry. Writes a front/back software depth-raster geometry proof (not a screenshot of Minecraft). No GUI, audio or installed game is started.

## Native review results
The server regression review used a disposable signed loopback-only simulation, actual server engine movement and selected sessions, explicit interruption, combat pressure, native attributed damage against genuine owned mobs, and the original receipt/state transition. The reusable local test identity/session provisioning setup and lab server harness are not published with the public source patch. No production config, worlds, credentials or logs are included.

The R137 reference fails the visual witness: capture advances but no hand-to-portal trail arrives. The standalone patch and the exact combined R138 both pass solo and a party of three. Both show authoritative capture receipts after interruption, zero packets to an excluded guest, discrete outward-reset cue, and no fabricated closure during a reinforcement-pressure plateau. The third enrolled participant receives scoped effects from the two actual holders. The final geometry was sampled in Java headless (not an in-game screenshot); the Minecraft GUI/audio was never launched.

See verification.json for release SHA-256 values and aggregate test results.
