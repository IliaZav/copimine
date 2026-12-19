# CopiMine / civic, moderation and Black platform 0.15.0 source handoff

The Fabric and Black candidates were verified **locally**, not deployed. The baseline
for this work is CopiMine **0.14.9**, Minecraft **26.4**, Fabric Loader **0.20.1**, Java **25**.
The separate production action enabled only the existing AR checkout. None of the
new election, moderation, manual CM or defense features are represented as live.

- **Fabric local combined SHA-256:** 09ace174ac0ec9e268a3f6fd80e872c5f1491bbba2cceefa769f68ffbfdc2574.
  See integration/game-entry-audit.json for the inputs and each changed member.
- **Black combined:** 71 HTTP/unit/loopback database tests passed, plus separate
  atomic PostgreSQL quota and Black quota confirmation checks. Tests used disposable
  records, not player accounts. The Black audit records the actual file hashes.
- **Elections:** Java source RC2, authority/ledger tests and synthetic native examples
  of runoff, expiry and annulment. The game and Black bridge are separate components.
- **Moderation:** audit, case review, bounded restoration and restart/baseline fixtures,
  without production moderation cases or a live world.
- **Manual CM:** a separate, default-off operator workflow. Existing CM checkout,
  top-ups, and rental/lease behavior are outside this patch.
- **Defense:** source, candidate templates and isolated tests for movement observation
  and account quota. This handoff is not a switch to enforce any of them in production.
- **AR verification:** separate fixture-only source and SQL schemas, no database dump.
  The original native check retained vanilla ordinary diamond mining and checked silk
  mining, cyan/no-glint presentation, owner-only pickup, a full inventory and no duplicate
  debit or delivery. The Black AR fixture is separate.

## Review and reproduce

1. Build the two Fabric layers with each module's notes and externally supplied,
   authorized Minecraft/Fabric runtime. Verify their layer scopes and pass the pinned
   baseline, two artifact paths, scope JSONs and empty output paths to
   **python3 integration/compose-game.py --help**.
2. Apply the election and manual CM reviews to separate copies of the matching local
   Black source. Use defense/apply-black.py for the separate quota candidate.
   **python3 integration/compose-black.py --help** takes the base, three candidate
   directories and an empty output path. These patches are for source review, not live deployment.
3. For the Black regression suite, set COPIMINE_TEST_PYTHON, COPIMINE_TEST_PG_BIN
   and COPIMINE_TEST_BLACK_BASE_TESTS to local test dependencies, then run
   **bash integration/run-site-combined.sh /path/to/combined/Black**.
   It starts a disposable loopback database with a random password.

No assembled JAR, dependency binaries, private addresses, production scripts or
visual/GPU assets are contained here. Stand-in public-network values in quota tests
are inputs to address classification only; the fixtures connect only to localhost.
