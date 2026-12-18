# Native website link/skin fixture

This fixture uses a fresh loopback-only PG host, ephemeral SQLite/AuthMe rows, two embedded test connections and the real Fabric site bridge. The website app runs through its FastAPI stack, using real local PostgreSQL, standard cookies and CSRF. Login commands are real vanilla `ServerboundChatCommandPacket` messages; code and skin are read only from each established connection's actual outbound packet stream. It does not open a graphical Minecraft client, contact a human, use a real payment, or take an existing database or endpoint as input.

Supply a website source checkout with no .env and a disposable scratch directory; the script requires the exact Minecraft artefact SHA. It verifies all relevant source digests as it starts. The website frontend path is used for static mounting only, not for rendering the browser.

Prerequisites: JDK 25; pinned Fabric build dependencies already in the build dir; a runnable standalone PostgreSQL with `initdb`, `pg_ctl`, and `postgres`; site Python dependencies incl. Pillow and psycopg. Use a genuine scratch filesystem with room for a Java build and test world, not a nearly full /tmp.

```sh
export JAVA_HOME=/path/to/jdk25
export PYTHONPATH=/path/to/site/test-dependencies
python3 -B tools/fabric-26.4/test-server/site-native/run_site_native.py \
  --pg-bin /path/to/pg/bin --site-tree /path/to/site-source \
  --fabric-build /path/to/build/fabric-26.4 \
  --jar /path/to/pinned-CopiMine.jar --sha256 <full-sha256> \
  --frontend /path/to/site-source/frontend --scratch /path/to/scratch
```

The default database initializes migrations 001/002/018/019, then the current site schema, then the actual Fabric website migration 020. Use `--skin-migration` to point to a separately checked-out copy of migration 020. The historical optional registration IP variant can also be exercised with `--include-legacy-registration-ip`; it is intentionally off by default. A 404 for snapshots at cold boot may only indicate that the periodic feed has not emitted its first snapshot yet; the fixture waits for it.

Checks: unauthenticated bridge rejection, rejection before real AuthMe login, successful game-to-site link with one pending code becoming USED, identity continuity across web and bank PostgreSQL rows and the same AuthMe profile, site inventory privilege, actual loopback event feed, column-level skin read access, local 64×64 slim and legacy 64×32 wide PNG upload → SQL and HTTP readback → equal SHA/UUID for both native recipients, local avatar and skin body endpoints, SQL deletion and native reset. The fixture never edits the subject's UUID or game AuthMe data to make a site link pass.

Known scope limits: the real player packet pipeline is observed server-side on an EmbeddedChannel; actual client baking, model seam alignment and a real launcher login are not verified. Offline and real payment flows are intentionally out of scope. An assertion identifies an observed failure; no failures are converted into passes.
