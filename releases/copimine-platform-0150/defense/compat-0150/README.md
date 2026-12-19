# Observe-only adjunct for CopiMine 0.15.0
Only pair addon SHA `525e91ada62cb372b8520bfd5dffd30c7e73a286328653c24bb85405e59a4d22` with exact CopiMine SHA `09ace174ac0ec9e268a3f6fd80e872c5f1491bbba2cceefa769f68ffbfdc2574`. Server-only, not in Prism or public client package. Frozen old addon `4ea8cc5a0734fe490ac419cb98aeeb74f797566a72f0d96eb61a6f58be39173e` has the 0.14.9 version guard and must not be used. The only changed archive entry is the manifest, only `depends.copimine_rift` value differs. No class rebuild.
 
Enable explicitly with JVM argument `-Dcopimine.defense.movementAudit=observe`; omit flag to disable observation. One INFO-only log from logger `CopiMine.Defense` can include persistent player UUID (`playerId`) and `signal=grounded-stride action=none`, with no IP, position, packet payload, player name, credential, or chat. Treat UUID as sensitive player identifier; leave it visible only to authorized operations staff and apply ordinary retention. The addon neither blocks nor changes movement, nor bans, kicks, limits packets/connection rates or mitigates DDoS. It is not proof of covering a class of cheats or having no false positives in live play.
 
Exact A/B: old addon fails dependency resolution; compatibility metadata addon passes stock KnotServer preLaunch and applies its one teleport mixin. This A/B test was local and did not change production.

Exact benign world: `disposable loopback log`, Exit 0. With observe=true, an ordinary EmbeddedChannel Survival fixture was tracked, walked across a supported path via test-provided accepted positions, was subjected to the real server teleport callback (new grace state verified), and received a legitimate Speed effect. It remained alive/connected/non-op; zero review lines, world saved. This is not measurement of production overhead or multiplayer false positives.

## Reproduce locally

Supply the pinned older monitor JAR and an authorized Minecraft 26.4 / Fabric 0.20.1 SDK on the local machine. The SDK and JARs are not included here.

    python3 repack.py /path/to/frozen-monitor.jar CopiMine-Defense-Observe-0.1.0-for-0.15.0.jar
    bash run-preflight.sh /path/to/runtime /path/to/exact-0.15.0.jar
    bash run-world.sh /path/to/runtime /path/to/exact-0.15.0.jar

For the negative preflight, place the exact 0.14.9-pinned monitor at ../fabric/out/copimine-defense-observe-0.1.0.jar. Do not copy test fixtures or configs into a production instance. scope.json pins the original, candidate and unchanged class hashes; acceptance.txt contains a sanitized reproduction summary.
