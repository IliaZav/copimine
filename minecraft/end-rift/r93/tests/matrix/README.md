# R101F: fixture-only native factory acceptance

These checks use the private game LAB, never production. The user-facing gameplay code and JAR contain no test agent. Use the existing official local Java 26.4 / Fabric 0.20.1 demo and an isolated authorised Synthetic AuthMe account. The dedicated QA config never transfers a live account. Unchanged demo time rules remain in force. Do not copy test worlds, login files or compiled QA mods into a release.

1. `python build_r101f.py <lab>`.
2. From the lab root, `python <src>/tests/matrix/build_qa.py . 101F`.
3. Recipe/form run: `python <src>/tests/matrix/start.py . 101F brew-matrix-unique-name`. Presets load real vanilla blocks, finite original recipe items and paid Survival use callbacks. Fails if any real product stamp/type/form/count differs, including the last powder still physically held before pressing. The native graphical recording uses standard client clicks instead and is separate.
4. Capacity + fuels: set `COPIMINE_BREW_SCENE=capacity`. This checks 5 heating sources × 11 payment materials, then each *actually paid* load from 1 to 9, puts the 10th cauldron into a running load, then repairs it.
5. Cold: `python <src>/tests/matrix/run_cold.py . brew-matrix-cold-newname` starts three independent Java processes across the same test world. A test-only receipt stores only the *observed* lot identifier outside the game save. It does not construct or change a game receipt.
6. Player-facing capture: set `COPIMINE_BREW_SCENE=hero`; the scene arranges only the testing room, finite inventory and initial viewpoint. Brewing and payments go through the normal client's interactions; `RawMovie` captures the actual Minecraft game framebuffer continuously.
7. For the offline Workshop use its own `check_recipe_r101f.py` and the Chromium packaged in the lab. Browser footage is not an ingame test.

The QA scripts depend on the previously supplied local lab launch harness and lawfully available official game assets; they are not a distributable game client, a bypass for its demo policy or a replacement for a real multiplayer release check. Do not publish local account material, personal worlds or the separately commissioned sound tracks.
