# R135 source-only release

Base R134 SHA-256 eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038
Candidate SHA-256 8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403
16 class entries changed/added; no removed entries, all PNGs/resources/manifest preserved exactly. 3929 entries verified.

## Scope
Wave I only: fivefold carrier+escort formations and charge hunters for ordinary tested roster sizes (one: 6→30, 4→20; ten: 15→75, 12→60). Safety cap applies to large rosters, three delivered shards remain required. Hold is not interrupted by damage, but invalid range/input continues to stop it. Native 300 tick channel under repeated damage completed on 1 and 10 signed tests.

Every Wave I carrier, escort and hunter uses exact existing authorized artist normal/scream texture atlases, no new texture pixels. Brief impact VFX, growth duration 60→18 ticks; vanilla arms, combat remains at age 220. Headless model 1768 checks and real packet receipts with 29 actual escorts passed. No actual user-client visual validation.

Admin /cmend wave clear clears only active wave, preserves previous progress, paid/roster, world and existing signed arena journal. Restart with /cmend wave N or /cmend resume. Native W1, W2, repeat, disk reattach, boss/intermission no-op, authorization checks all passed on exact combined candidate.

LaunchAccess regression PASS. Source-only reproduction: first apply visual build to exact R134, then mechanics/patch_jar.py --integration to that JAR (overlap WaveOneRitual methods begin vs tick), then merge wave1-combined and clear v2 against exact R134 with merge_candidate.py.
The deployment tool is included as source only, with the exact accepted candidate and unchanged companion hashes. Live world, deployment state, generated logs and binaries are not tracked here. The full event route from entrance to final boss was not replayed for R135; the evidence is the focused native and headless checks described here and in the component READMEs.


## Reproducibility
Use the exact R134 base and authorized Minecraft 26.4/Fabric dependencies,
JDK 25, SQLite JDBC and an artificial alchemy fixture. The original texture
atlases are read only from the pinned input JAR; no artwork files are
included. Each output must be a new JAR. The recorded SHA-256 values are the
accepted artifacts; rebuilt ZIP metadata can vary even when entry bytes match.

A Windows PowerShell example with local paths set via environment variables:

    python visual/build.py --base R134.jar --out visual-only.jar --jdk "$env:QA_JDK" --lab "$env:QA_FABRIC_LAB" --client-jar "$env:QA_CLIENT_JAR" --client-libs "$env:QA_CLIENT_LIBRARIES"
    python mechanics/patch_jar.py --integration --base visual-only.jar --out wave1-combined.jar --jdk "$env:QA_JDK" --lab "$env:QA_FABRIC_LAB"
    python clear/build_wave_clear.py --base R134.jar --out CopiMine-R135-wave-clear-v2.jar --jdk "$env:QA_JDK" --lab "$env:QA_FABRIC_LAB"
    python merge_candidate.py --base R134.jar --out CopiMine-R135-26.4.jar wave1-combined.jar CopiMine-R135-wave-clear-v2.jar

See each component README for the native regression commands and the exact
scope of published checks. All test identities and worlds are artificial,
created in a new disposable loopback-only run. The signed launch-access
regression uses the fixture already recorded alongside R133.
