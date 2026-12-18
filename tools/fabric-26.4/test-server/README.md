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
collisions and whether the terrain and arena cleanup are intact. Pass a second argument `7` to attempt the extended seven-stage case and verify
that an exposed Ram can be defeated and opens the intermission. If a
cooldown or stomp has brought the ram to the wall, the extended case
repositions it at the very start of aim, before the heading commits.
Every actual charge and collision still runs through the production
mechanics. Neither variant is a natural playthrough on the production map.


## Early waves (W1–W5)

With JDK 25 on PATH and the Fabric release built, run:

```bash
bash tools/fabric-26.4/test-server/run-fixture.sh waves
```

This runs a separate, opt-in test mod (`-Dcopimine.test.waves=true`) and waits
for `COPIMINE_WAVES_FIXTURE PASS`. Two in-memory server players exercise one
W1 delivery (real pickup, damage/range cancellation and a full 300-tick hold),
W2 personal Darkness and all three groups, three W3 portals and field cleanup,
destruction of one W4 obelisk by projectile reflection, and the exposed versus
sheltered players during the first W5 fog cycle. The test uses preview commands
to pick each wave, teleports the test players, and accelerates server ticks;
production code owns progression. It does not cover a continuous playthrough,
a human client's visuals, or live-server conditions.

## Continuous official attempt

`bash tools/fabric-26.4/test-server/run-fixture.sh continuous` uses a separate
empty, loopback-only server to run the official start, all seven waves, all four
Guardian forms, the retained death scene, two physical winner seals and End
unlock. It also checks that a non-final external death is recoverable, not a
victory, and that large player hits cannot skip phase boundaries. Real game
callbacks advance the event; the harness positions players on purpose and
accelerates the simulation. This is not a natural duel, a real GUI or a
performance benchmark.

## Restart and recovery

`python3 tools/fabric-26.4/test-server/recovery.py` creates a new stand in the
OS temporary directory, runs three ordinary boots, and verifies a won attempt
can resume after a cold start without duplicating winners' rewards or leaving
an altered block in an otherwise unloaded chunk. No existing game save or
database is opened. Requires JDK 25 and the completed `build.py` cache.

## Official party defeat

`bash tools/fabric-26.4/test-server/run-fixture.sh party-wipe` uses normal
Minecraft player damage, disconnect/reconnect and respawn in an isolated
official Wave 1. It checks frozen admission, the original return deadline,
unchanged health on return, real inventory copy, complete party defeat and a
clean new generation. It does not award a defeat reward or unlock The End.
The test-only mod isn't included in the release build.

The native attempt records an actual death, not absence from the online
player list. A dead participant can re-enter the configured arena within
their original 120-second window while another admitted participant is still
active. This does not change vanilla respawn, heal again, or invent an arena
return teleport when no entry is configured. A full roster of outstanding
death receipts ends the attempt without reusing the normal victory path or
revoking rewards earned before the wipe.

## Guardian III–IV counterplay and cold restart

`bash tools/fabric-26.4/test-server/run-fixture.sh late-guardian` runs the
same production JAR twice on a new private flat world. The first boot checks
that the locked Fissure can hit someone who stands still, not a player in
the exit or behind real newly placed stone. It wounds one real shield root
and stops. The second boot uses normal resume, checks the exact saved root
and HP, kills it, hits the actual boss in the opening, and confirms that the
replacement root does not steal the opening. Neither boot awards victory or
opens the End. The fixture JAR and file marker remain in the temporary
directory only; the mode does not launch a graphical client.
