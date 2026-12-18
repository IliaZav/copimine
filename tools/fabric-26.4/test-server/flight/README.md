# Wings: cold player login fixture

This test-only companion mod verifies how the real Minecraft 26.4 login
path treats flight when reloading saved player data. It requires a built
Fabric release and JDK 25 on PATH:

```bash
bash tools/fabric-26.4/test-server/flight/run-flight.sh
```

It creates a private loopback server and a new world, checks the ability
flags in genuine playerdata saved while the item is active, then starts
the server again with those exact saved bytes. The players enter through
vanilla PrepareSpawnTask. Two Survival controls should have no flight
permission after reload, and Creative should retain its vanilla
permission. There is no live player, account or production world.
