# CopiMine R83 — Sculptural Vanilla Brewing Stations

Overlay build on top of verified `CopiMine-R82.jar` (`af261a576387de1dd7ed26c92a5e254f8aeb5d1fd0924c6944bbb2a1e12a0680`). All R82 boss/event/shader classes and all 25/25 `R76` civic classes remain byte-for-byte identical.

## Highlights
- **Free-form sculptural multiblock detection** (`BrewGraph.java`):
  - Classic 1–9 cauldron starter setups remain compatible.
  - Tall boilers & smelters (`copper_block*`, `cut_copper*`, `chiseled_copper*`, `copper_bulb*`, `iron_block`, `obsidian`, `blast_furnace`, `furnace`, `smoker`, `chiseled_polished_blackstone`, `chiseled_tuff*`) up to 48 shell blocks, with `shroomlight`/`glowstone` glowing fireboxes.
  - Banded chimneys & walls up to 64 blocks; `copper_grate*` and `copper_trapdoor*` stay in the pipe/exhaust graph so chimneys properly vent outdoors.
  - Glowing sight-glass liquid columns (`glass`, `*stained_glass`, `*glass_pane`) up to 16 blocks.
  - Large wooden casks (`spruce_*`/`dark_oak_*` + `barrel`) up to 24 blocks with `tripwire_hook` pouring tap.
  - Overhead mechanical mixer frames (`iron_bars`, `copper_bars*`, chains, fences).
  - House-wall bleed guard: masonry joins only directly around strong shell/furnace/copper blocks.
- **Wire protocol** (`BrewWire.java`): bumped `StillFrame` channel to `copimine:brew_still_v3`.
- **Client-side subtle stitching & patina** (`BrewLabClient.java`): only on active station blocks — welded outer silhouette seams (zero inner grid lines), bronze corner rivets, subtle patina wash (`0.14..0.22`), `1.75×` flush boiler dial gauge, chunky spoked valve wheel (skipped on `tripwire_hook` taps), spinning overhead mixer shaft, glowing sight-glass liquid columns with bubbles, and animated pouring tap stream.

## Artifact & Production
- Version: `0.15.2-rift-r83`
- SHA-256: `2d4c66f567ac82c65e2cd039c9b371bf0fbc2c603d438961854636d7ddb6de6a`
- Launcher Release ID: `fd50a61d2cb34e00` (Deploy ID `fd562c3692dc4130`)
- Rollback backups: `/opt/copimine-backups/rift-r83-2d4c66f567ac`, `/opt/copimine-backups/mod-deploys/mod-20261227-180455-fd562c3692dc4130`

## Verification (headless, no MC client launched)
- `build_r83.py`: `entries=3231 overlay=27 civic=25/25`
- `BREW_LAB_TRIAL PASS` (starter, 3×3, scrubber, venting, 20-still Room Merge `0.020 ms/tick`, cascade queue, codecs, `TEST_R83_SCULPTURAL_BOILER`, `TEST_R83_CASK_TAP`, `TEST_R83_NO_WALL_BLEED`, player flow, blasts)
- `BREW_MESH PASS` (`maxModuleFaces=990 stitchFaces=536 clientLaunched=false`)
- `R83_ASM PASS` (`classes=27 methods=415 clientLaunched=false`)
- Shaders byte-identical to R82 (`GLSL PASS` 3/3)
- Live checks: `game/status` `26.4` online/ready/linkReady/gameSkinSync, `elections` `civic_v2 single_treasury`, direct download HTTP `200` SHA-256 match, `.torrent` HTTP `200`, `/api/v6/admin/narcotics` HTTP `401`, `launcher=2.0.4` unchanged.

Client visual inspection / F2 screenshots in-game were not run under the current constraint.
