# Site checkout → Minecraft → AR ledger fixture

Prerequisites: a built Fabric 26.4 release, JDK 25 as `JAVA_HOME`, an
available PostgreSQL 17 tool directory (`initdb`, `pg_ctl`, `postgres`),
and a clean site source snapshot with its test dependencies and
`tests/test_postgres_economy.py`. Do not point it at site production files.
No real database or remote endpoint is accepted.

```bash
python tools/fabric-26.4/test-server/shop/run_shop.py \
  --pg-bin /path/to/portable-postgres/bin \
  --site-tree /path/to/clean-site-test-snapshot
```

This creates a fresh localhost-only PostgreSQL cluster with synthetic
users, minimal SQL grants and migrations 001/002/018/019. It uses the actual FastAPI checkout route and GameAdapter with a synthetic signed-in test identity, then uses a test-only companion mod to execute the real
Minecraft shop commands as an online embedded ServerPlayer. It validates
only one physical miner pickaxe in vanilla playerdata after a replay and
a wrong-owner attempt. The test drives a Silk Touch diamond-ore break
with Shift, collects the dropped signed AR note, deposits it through the
live banking module, and validates final receipts and a site transfer.
The fixture also clicks an actual banking block with an empty hand and with the signed note, and verifies a single network-confirmed transfer, both history panels, the standard lever, and allowed versus protected placements. The embedded player is not a GUI client and won't render the shop panel.
The generated test mod must not be put on any production server.

To verify the additive native GUI packet, repeat with `--modern-menu`. The real
server must show the exact receipt next to its item label, reject a foreign claim
with an actionable notice, send both players their own history, and deliver the
second of two selectable ready AR notes to the actual inventory while the first
stays READY in PostgreSQL. The other player gets a genuinely empty queue.
Repeat without the flag to check legacy packet and chat compatibility.
