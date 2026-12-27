# CopiMine R86

Incremental overlay built on top of `CopiMine-R85.jar` (`c5931bdd97c0cf4d0b99eb47f0565104471b43b853e8f5f9215bc7be168ddb28`).

## Changes
- **Auth UX & masked password prompt (`AuthWire`, `AuthModule`, `AuthPromptClient`):**
  - Preserves 100% of fail-closed BCrypt / AuthMe `$SHA$` / SHA-256 verification.
  - Adds a masked client-side `LoginPromptScreen` (`copimine:auth_prompt` S2C / `copimine:auth_login` C2S) so passwords never enter chat history; `/login <password>` remains supported as fallback.
  - Sends centered Title + Subtitle on join, live Actionbar countdown, and explicit chat feedback when `AuthCommandMixin` rejects a command (e.g., `/gamemode creative` before login).
- **Unified brewing mini-factory (`BrewLabClient`, `BrewLabModule`):**
  - Grounded floor sump plate with corner bronze bolts wrapping connected vats/shell footprint.
  - Shared overhead riveted steam header manifold uniting 2–9 cauldron vats visually.
  - Cast-bronze junction collars and radial radiator cooling fins along working condenser routes (`>= 5` active links), animated mist beads strictly on active branches, and readiness halos on filled/aged receivers.
  - Enriched Shift+ПКМ inspection readout (vats `N/9`, pipes `M/64`, cooling `%`, exhaust `улица/вода/внутри!`).
- **Boss Phases I–IV (`GuardianRegalia`, `InfernalCourt`, `PhaseFourRingFx`):**
  - Four-phase crown/halo silhouette evolution behind the Guardian (`5/7/9/13` prongs across Phases I–IV) while keeping face and fists unobstructed.
  - Phase III molten perimeter seam rails connecting the 16 iron kiln ribs.
  - Phase IV leading luminous shear filament along advancing obsidian wave crests.
- **Server resource pack:**
  - `CopiMineResourcePack-26.4-c85b93a18e066206.zip` (`min_format: [97, 1]`, `max_format: [104, 0]`, SHA-1 `73ae3c0e6be21d88bc9272892be5ee6fa821b3c2`) enabled in `server.properties` alongside `acceptTextures: 1` in Launcher `v2.0.11`.

## Verification
- `JVM_FRAME_AUDIT`: `classes=2305 methods=20719 errors=0`
- `MOTION_CHECK PASS`, `CIVIC_BRIDGE_TEST PASS`, `R82_LINKS PASS`, `ASM PASS classes=83 methods=1200`
- `FK PASS`, `DYNAMICS PASS`, `VAULT_CHECK PASS`, `BREW_MESH PASS`, `REGALIA PASS`, `PROCESSION_CHECK PASS`
- `BREW_LAB_TRIAL PASS` (real Fabric server, incl. `TEST_MULTIBLOCK_9`, `TEST_ROOM_MERGE_20`, `TEST_R83_*`, `TEST_PLAYER`, `TEST_BLASTS`)
- `25/25` `R76` civic classes and `R84` `OverloadSceneRenderer.class` preserved byte-for-byte.
- SHA-256: `0af8f23ace88ac8045f45d5c7dd520b2b4f4b61842e47aead4d6ed42167c6df8` (`3238` entries, `563` valid JSONs, zero test classes).
