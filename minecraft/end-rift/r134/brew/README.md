# R134 / brewing workshop commissioning overlay

Input: unified R133 SHA-256 `42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f`.
Output: brew-only R133 candidate SHA-256 `13c968bf164b4d19a2f941d48e1594b342dbc078362742880eac815933c7a41a`.
The accompanying `*.entries.json` records precise added/modified/removed byte content. All untouched ZIP entries are identical to the exact input.

## What was corrected
- A supported closed boiler may have a service hatch higher/farther from the vats than the old four-cell seed search. Explicit iron-ingot commissioning now deliberately resolves a bounded local recognized topology containing the clicked shell; unrelated blocks and ambiguous banks are rejected. Only the single designated service port may start the rig.
- A wrong attached wall no longer silently ignores the player's intentional Shift+right-click: it provides exact coordinates for the start port and its face (or the next missing heat/water prerequisite). The exterior face of a sealed cabinet wins over the interior air cavity.
- The admin engineer's compass can bind to a dormant real casing, not just exposed vats/running factories. The passport gives heat/water/assembly precedence over optional automation; a dry vat, missing heat, missing connector and disconnected valve have local diagnostic reasons. A physical precommission valve reflects its actual powered state.
- Blueprint remains read-only. The plan screen displays its actual draft separately from the measured installation, including on empty ground, instead of overlaying ghosts on a large real cabinet. The help text explicitly says to place blocks manually. No auto-building, inventory grants, new packet channel, persistence format or production state change.
- Existing R132 dormant-factory performance behavior, limits, material/envelope requirements, paid recipe routing, protection and access checks are preserved.

## Build
Use Minecraft 26.4 game server/client jars, Fabric API/loader from the existing trusted lab, JDK 25:
```
python build_brew.py --base R133.jar --out brew-candidate.jar --jdk JDK25 --lab FABRIC_LAB --client-jar MC26.4_CLIENT.jar --client-libs CLIENT_LIBRARIES
```
The build refuses any different input SHA or existing output file and verifies that no unrelated entry changes.

## Native regression
```
python run.py --jar brew-candidate.jar --jdk JDK25 --lab FABRIC_LAB --sqlite SQLITE_JDBC.jar --alchemy ALCHEMY.json --out NEW_QA_DIR
```
Uses only a disposable local 127.0.0.1 Fabric server, synthetic signed survival peer, and native `ServerboundUseItemOnPacket` for assembly, fuel, ingredients and bottling. No real user client, world or account is launched. The earlier R132 `run_trials.py ... brew` full trial should also run on the merged candidate.
`BREW.patch` is a review-only unified diff against exact R132/R106/R102 source inputs; apply the overlay sources in src/client to the pinned R133 as above. These scripts require existing authorized dependencies; do not commit player configs, screenshots, JAR binaries or worlds.

## Player
1. Place a vat with water and real heat immediately below (magma or lit campfire/furnace). The vat bank and pipe network must satisfy existing 5×5/25-vat and 64-pipe rules.
2. On an open vat, hold an iron ingot and Shift+right-click the vat. On a closed recognized casing, use the designated outward service hatch; clicking an attached wrong wall with iron gives the coordinates. In extended housings retain a real chiseled-copper outer hatch and a glass panel.
3. Add fuel/ingredients via the operating vat/hatch. Install and connect the required output module; a copper golem is optional for manual brewing.
4. For admin engineer: point at actual casing/vat, open Passport for measured status. Draft is a ghost, not an automatic builder; use Shift+right-click to set origin, select template, close screen and place real blocks.
