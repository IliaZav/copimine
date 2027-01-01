# R134 source-only release

Base R133: 42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f
Candidate R134: eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038
29 class entries changed/added; no deletions or overlapping overlay changes. Remaining entries byte-identical.
This folder contains the source-only review and reproducibility bundle; release binaries and live deployment state are not tracked here.

## Acceptance checks against the exact integrated artifact
- Factory assembly: 14 checks, full signed survival workflow, real use packets, high hatch, diagnostics, payment, natural brewing, bottle received; exit 0.
- Existing brewing suite: 12 elixirs, worker, 6 valves, atomic behavior; exit 0.
- Anti-grief native explosion / doors / carpets / double chest & NBT, chronological rollback, repeat/idempotence, no extra drops: 4/4; exit 0. Native signed synthetic survival fixture: actual player placement/break, 5/5.
- Admin routing: 7 permitted commands emit only the new Hub packet once, 18 denial cases, no legacy packet; exit 0.
- Admin panel headless checks: 8 tabs, 5 viewport sizes; exit 0. No user-client render or visual acceptance.
- LaunchAccess auth regression against the exact integrated artifact: signed current/future launcher accepted; lower/malformed/tampered/expired/replay rejected; exit 0.
- ZIP integrity and unchanged resources (incl. icon, author, manifest) verified.

## Deployment gate
Obtain owner approval before modifying production, launcher, installed client or publishing to GitHub. Verify clean server state, use a fresh full backup of current world/state, stage exact candidate checksum, wait for a fresh invocation and launcher manifest/download checksum. No historic rollback restoration attempted; legacy logs cannot reconstruct unrecorded state. Source bundle excludes world, screenshots, player records, binaries and secrets. All documented examples and test identities in the new R134 bundle are synthetic. Test runs are in disposable loopback-only worlds.


## Reproducibility
Use the pinned R133 binary and authorized Minecraft 26.4/Fabric client and
server dependencies, JDK 25, SQLite JDBC and an artificial alchemy fixture.
No runtime account, game world, production configuration or secret is needed.
All output JARs must be new files. The expected merge manifest records the
exact original overlay and release hashes, and the 29 class-entry changes.
A repeat build may differ in ZIP metadata timestamps; verify the exact release
hash and entry contents rather than assuming rebuilt ZIP bytes will be identical.

Set paths locally (these examples use environment variables):

    python admin/build_admin.py --base R133.jar --lab "$env:QA_FABRIC_LAB" --jdk "$env:QA_JDK" --client "$env:QA_CLIENT_JAR" --out CopiMine-R134-admin-only.jar
    python admin/run_admin_route.py combined.jar --lab "$env:QA_FABRIC_LAB" --jdk "$env:QA_JDK" --sqlite "$env:QA_SQLITE_JDBC" --alchemy "$env:QA_ALCHEMY_JSON"
    python admin/verify_admin_panels.py --jdk "$env:QA_JDK"
    python merge_candidate.py --base R133.jar --out combined.jar CopiMine-R134-admin-only.jar CopiMine-R133-brew-candidate.jar CopiMine-R134-grief-candidate.jar

See brew/README.md and rollback/README.md for their build and native trial
arguments. The admin preparation script is a historical transformation aid;
the final Java sources are already supplied in admin/src. The archived
brew/build.py provides the R132 compiler helper used by the trial runner;
use brew/build_brew.py for this release. For unrelated R132 anti-cheat
regressions use the existing pinned R132 harness, not the R134 brew copy.
The R133 LaunchAccess regression remains in the pinned R133 source tree.
