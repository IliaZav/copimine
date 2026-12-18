# Dedicated combat fixture

This source builds a **separate test-only mod**; the production build never
packages it. It runs only with `-Dcopimine.test.runtime=true`.

After building the Fabric release, put JDK 25 on PATH and run
`bash tools/fabric-26.4/test-server/run-fixture.sh`. This creates a fresh
flat test world and binds to an ephemeral port on `127.0.0.1`, with
normal server authentication still enabled. Success is the
`COPIMINE_COMBAT_FIXTURE PASS` line. The fixture automatically stops its
dedicated server on pass or failure and prints the log location.

It uses three in-memory vanilla ServerPlayers and real damage calls, not
fabricated death receipts. It deliberately injects damage to test transitions;
it is not a natural duel, multiplayer network test, visual acceptance or
evidence of balancing. Never copy the test JAR into a production server.

## Uneven Wave 6 terrain

Run `bash tools/fabric-26.4/test-server/run-fixture.sh siege`. It builds a
different test-only JAR, opted into by `-Dcopimine.test.siege=true`. The real
world is shaped into a plateau five blocks above the arena centre, a two-block
lip, lower ground and an obstruction in the preferred tower slot. The
fixture then positions the ram and a creative-mode bait on a legal approach;
the production code does all movement, collision, armour loss and cleanup.
The test neither fakes hits nor skips armour stages. It checks the first two
collisions and whether the terrain and arena cleanup are intact. It does not
prove all seven stages or a natural playthrough on the production map.
