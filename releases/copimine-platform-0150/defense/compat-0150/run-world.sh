#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime}")
jar=$(realpath "${2:?exact CopiMine release JAR}"); proof=$(mktemp -d "$d/benign.XXXXXXXX")
def="$d/CopiMine-Defense-Observe-0.1.0-for-0.15.0.jar"
mkdir -p "$proof/proof" "$proof/server/mods" "$proof/server/config/copimine" "$proof/home"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$jar:$def:$(cat "$r/compile.cp")" -d "$proof/proof" "$d/ObserveWorld.java"
printf '%s\n' '{"schemaVersion":1,"id":"copimine_defense_test_world","version":"0.0.1","environment":"server","entrypoints":{"server":["me.copimine.defense.fixture.ObserveWorld"]}}' >"$proof/proof/fabric.mod.json"
"$r/jdk/bin/jar" cf "$proof/server/mods/test-only.jar" -C "$proof/proof" .
cp "$jar" "$proof/server/mods/copimine.jar";cp "$def" "$proof/server/mods/defense.jar"
server="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY
)
cd "$proof/server"
printf 'eula=true\n' >eula.txt
printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
cat >server.properties <<PROPS
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=disposable-defense-observe
level-type=minecraft:flat
view-distance=4
simulation-distance=4
generate-structures=false
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":2}],"structure_overrides":[]}
PROPS
echo "BENIGN_DEFENSE_RUN $proof"
env -i HOME="$proof/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 135s  "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx960m  -Dcopimine.defense.movementAudit=observe -Dcopimine.test.defenseWorld=true  -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9  "-Dfabric.gameJarPath=$server" -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"$proof/runtime.log" 2>&1 || { tail -100 "$proof/runtime.log"; exit 1; }
grep -q 'COPIMINE_DEFENSE_BENIGN_WORLD_PASS' "$proof/runtime.log"
! grep -q 'COPIMINE_MOVEMENT_REVIEW' "$proof/runtime.log"
grep -E 'COPIMINE_DEFENSE_BENIGN_WORLD_PASS|Saving worlds' "$proof/runtime.log"
