# R143 native Guardian hard hull and boss mechanics regression

This standalone synthetic game-side fixture does not change release classes and does not launch a graphical/audio client. It extends the existing native I/III boss regression with direct authoritative world entity collision, actual `Entity.collideBoundingBox` and real `ServerPlayer.move` tests against the native Guardian. Three signed embedded Survival participants enter the event; an unrelated signed embedded guest connects after phase IV roster snapshot. The test listens for the game's actual per-recipient `GuardianHull.Lease` packet, not an inferred nearby actor flag.

The native phase-I ray is acquired naturally on its authenticated real boss, with its original warning/live duration, center anchor, legitimate incoming damage and release. A true overlapping passive native Guardian shove into a participant is checked separately from receiver pushability: the source remains able to push the other player even when `PrismAnchor` rejects all displacement of the boss itself. Ordinary IV body shape is exercised from the side and above via actual native world movement. Cast 5/35 use their real body rules; cast16 and nonparticipant guest must pass through; no source geometry/damage mechanics are replaced. Test sets are synthetic practice encounters, not a whole raid replay.

## Run

Use Java 25, compatible official Minecraft/Fabric lab (server JAR, Fabric Loader, libraries/API), the sandbox SQLite module and a synthetic alchemy fixture. Only the provided release JAR is read; the runner creates a new disposable loopback-only game directory and a fixture JAR. Never use a production world, real account, production configuration or production token. Synthetic per-run credentials and test marker are generated solely inside that disposable game directory.

    python run_trial.py --jar TARGET_JAR --jdk JDK_HOME --lab LAB_DIR --sqlite SQLITE_JAR --alchemy SYNTHETIC_ALCHEMY_JSON --name local-guardian-regression --members 3

This game-side regression intentionally runs without Grim installed; it establishes the authoritative native game behavior against the exact integrated artifact, complementing the separate actual client+server transaction and anti-cheat integration tests. See `verification.json` for the verified exact hash and numeric result; no raw world/player/log files are published.
