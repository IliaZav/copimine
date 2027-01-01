# CopiMine R133 (2027-01-01)

Release candidate against the pinned R132 JAR and current Launcher 2.0.28. This is a reproducible overlay on the existing R132 artifact, not a reconstruction of missing original source.

## Build

1. Run `auth/build.py --base <R132.jar> --jdk <JDK25> --lab <Fabric26.4 test lab> --out <auth.jar>`; see auth/README.md. Run auth/run_regression.py against the auth candidate.
2. `python packaging/unify_mod.py --source <auth.jar> --output <NEW CopiMine-R133-26.4.jar> --icon <repo>/launcher/copimine_launcher_rs/src-tauri/icons/256x256.png`.
3. `python packaging/verify_unified.py <auth.jar> <final.jar> <same-icon.png>` and `java -cp <fabric-loader-0.20.1.jar> packaging/LoaderManifestTrial.java <auth.jar> <final.jar>`.
4. Run auth/run_regression.py a second time against the actual unified final candidate. The server-only Cloud build is in ../r132/cloud264.py with pinned dependency hashes and test runner ../r132/run_trials.py.

## Verified candidates

- R132 base: ce1fcb9a1758ef07192b74cda42d10bca4f686ccd9751fdccb447eff3bf3637d.
- R133 unified: 42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f.
- Cloud (dedicated-server only, not client manifest): df936e5a5e908e51ab235e6247702c9e9e9902f600d08b60a234eaa22dea0b73.

## Tests

- Auth R132 negative regression, R133 positive and adversarial variants including HMAC, current server JAR hash, owner, malformed version, ticket expiry and replay after receipts reload.
- Unified JAR: icon 256x256, author Copimine Studio, five first-party IDs flattened with correct aliases, 3,930 static assertions, 3,918 resources/classes, 58 mixin configs, 111 entrypoints. Actual Loader metadata parser verifies exact before/after side-specific entrypoint and mixin sets/order (client 31 mixins/64 entrypoints; server 32/81).
- Real Fabric 26.4 isolated dungeon/purchase and brewing tests (12 elixirs) passed.
- Grim command permissions: all 18 commands available to operator and denied to guest; both real Minecraft command-tree packets encode/decode; requireAttest, autoBan and Grim compatibility enabled.
- End-user client and visual event acceptance remain distinct from lab verification; do not infer them from server-only tests.

## Deployment

Use deploy_r133.py with staged hashes and service environment. It verifies active catalog and empty server, snapshots full world/state while stopped, rolls back server and database release on failed readiness, matches fresh systemd invocation logs to avoid stale startup results, and rebuilds active mod archive + torrents before validating manifest. No secrets, private music, player data, world backups, or release binaries are committed here. Production world/config snapshots remain private.
