# Fabric 26.4 native Wave VII acceptance
These headless tests use a fresh, disposable Minecraft dedicated server on 127.0.0.1. No graphical client, live world, production configuration or account token is used. See inherited `trials-native/run.sh` for historical runtime layout, or `run-pinned.sh` for the separated cloud runtime of Java 25, Fabric Loader 0.20.1, Fabric API/Mojang compile dependencies and vanilla 26.4 server modules.

    EXPECTED_SHA256=<exact artifact digest> COPIMINE_RUNTIME_DIR=/path/runtime \
      bash run-pinned.sh /path/CopiMine.jar duo

Run each mode serially. Modes: duo (full combat and legal hit witnesses), five (frozen scaling and three archers), cold-handoff (legitimate checkpoint across cold restart), cold-echo (only unfinished owner state rearmed), footfall (accepted movement samples instead of guessed history). Cold modes preserve the same isolated disposable world across their two boots. A mode passes only if its actual native witness prints PASS after the relevant assertions.

Sources: exact fixture objects recovered from the approved original 0.13.7 patch and verified Git OIDs. `trials-native/` and `wave-five/FogFixtureTerrain.java` are original fixture source. `run-pinned.sh` is this audit's launcher adaptation. Do not copy fixture artifacts into production.

The older continuous harness from the public source tree verifies an earlier event contract. Its local separately documented baseline only verified official Wave I; all-wave end-to-end status must not be inferred from those runs or this scoped Wave VII package.
