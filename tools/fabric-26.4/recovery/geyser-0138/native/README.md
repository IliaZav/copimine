# Guardian II geyser loopback acceptance

This fixture is not installed with CopiMine. It only starts a new disposable Fabric 26.4 world with an arbitrary loopback port and two in-memory Survival ServerPlayer connections. No graphical client, account, production authentication change, live world, or live configuration is used. It exercises Fabric's real channel advertisement by passing its registration packet to the vanilla server PLAY listener; ServerPlayNetworking.canSend must agree.

Use the same pinned runtime layout as the committed Guardian review:

    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar scheduler
    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar terrain
    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar deck
    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar transition
    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar reconnect
    COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh /path/to/candidate.jar unsupported

advertise is a transport sanity check without starting combat. scheduler does not force any cast or change the controller state. It opens II practice and observes real server packets/accepted damage until all three variants complete; synthetic movement places players in the published delayed cell and on a safe tile. terrain changes the real floor, adds a wall and supplies a second deck after warning: the invalidated warning must send CLEAR without going live. deck separately puts a real lower actor in an announced cell and a higher actor on an adjacent real platform, with the higher actor’s center still indexing that same hazard cell. The lower must take exactly one real hit; the upper must take none. transition accepts a real player attack that crosses the health threshold into III. reconnect removes a real in-memory player from the server list, then reconnects the same UUID and negotiates again, standing in the originally warned cell without inheriting the lost actor’s damage eligibility. unsupported includes a live participant who cannot receive the new telegraph.

Baseline checks on exact 0.13.7 SHA-256 504f57f79877fd58958e3d64810cfe064dfdfbf0753c52e62355248511dd485a: advertise passed; scheduler deliberately RED with the boss active and two real fixture participants, no typed geyser at all through 2600 ticks. This demonstrates that simply starting the old boss cannot pass the test. No production result is implied.

The scheduler proof establishes exact first contact at the announced timing, stable geometry and bounded/round-trippable codec messages against the chosen local release. Transport is verified through normal vanilla/Fabric listener and packet objects, not a graphics/client integration test or an authentication roundtrip. Timings are game ticks, accelerated for isolated QA only.
