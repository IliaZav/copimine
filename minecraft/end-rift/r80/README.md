# CopiMine R80 · Minecraft 26.4 / Fabric 0.20.1

Build the overlay with Java 25 and Python from the parent of this directory. The private development kit supplies the pinned R79 base, R76 and R78 reference jars, map74 game API and world fixture, lab libraries, and the previous server fixtures in source/. No private catalog, world data, credentials, or executable artifacts are included. Set BREW_TEST_CATALOG to the local RecipeBook catalog. Install moderngl for standalone shader compilation, numpy and nbtlib for the region check.

```powershell
python r80/build_r80.py qa
python r80/tests/build_full.py
python r80/tests/build_route.py
python r80/tests/build_map.py
python r80/tests/package_check.py
python r80/tests/glsl_check.py
python r80/tests/verify_release.py
python r80/tests/verify_motion.py
python r80/tests/run_brew_trial.py
python r80/trial.py full80Final 10 none
python r80/trial.py route80Final 1 play
python r80/trial.py plate80Final 10 none
python r80/trial.py cold80Final 1 first
python r80/trial.py cold80Final 1 resume
python r80/trial.py live80Final 1 play
Rename-Item -LiteralPath live80Final/mods/test-only.jar -NewName test-only.off
python r80/trial.py live80Final 0 resume
python r80/tests/walk.py
```

Use new disposable directories for each trial. The ten-player test uses the integrated fixture. The map test checks admission, skips to the boss after entering wave one, crosses the portal and reopens the saved world without QA code. The furnace trial places participants in the paths of real server attacks and records actual damage. The lab test accelerates the game clock on an isolated server. Client pose evaluation and standalone GLSL compilation do not establish in-game visual acceptance.

The v2 still payload lists up to four receivers. Install the same build on server and launcher. The production scripts under release80 require the site's existing staging service. Supply the verified artifact and set the release metadata commit to the source revision before staging. The rollback backup includes the previous jar and a private config archive. No world files are shipped.
