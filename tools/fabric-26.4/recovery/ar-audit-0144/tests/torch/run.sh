#!/bin/bash
set -euo pipefail
d=$(cd "$(dirname "$0")" && pwd); rt=$(realpath "$1"); jar=$(realpath "$2"); expectation=${3:-false}
w=$(mktemp -d "$d/witness.XXXXXXXX"); chmod 700 "$w"
printf 'Torch native sandbox %s\n' "$w"
mkdir -p "$w"/{classes,game/mods}
port=$(python3 - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(('127.0.0.1', 0)); print(sock.getsockname()[1])
PY
)
cp="$jar:$(find "$rt/libraries/fabric" "$rt/libraries/mojang" "$rt/libraries/compile-api" -name '*.jar' | paste -sd:)"
"$rt/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$cp" -d "$w/classes" "$d/WallTorchFixture.java"
"$rt/jdk/bin/jar" cf "$w/game/mods/test-only.jar" -C "$w/classes" . -C "$d" fabric.mod.json
cp "$jar" "$w/game/mods/CopiMine.jar"
cd "$w/game"
mkdir -p config/copimine
cat > config/copimine/dungeon.layout <<'LAYOUT'
qa_overlap minecraft:overworld ENTRY true 2 70 4 2 71 4
qa_overlap minecraft:overworld GATE true 5 70 5 7 76 5
LAYOUT
printf 'eula=true\n' >eula.txt
cat >server.properties <<CFG
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-status=false
enable-query=false
enable-rcon=false
pause-when-empty-seconds=0
level-name=command-surface-disposable
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=4
simulation-distance=4
CFG
game="$rt/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
runtimecp="$(find "$rt/libraries/fabric" "$rt/libraries/mojang" -name '*.jar' | paste -sd:)"
env -i HOME="$w" PATH=/usr/bin:/bin LANG=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 480 "$rt/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC \
  -Xms256m -Xmx1000m -Dcopimine.test.wallTorch=true "-Dcopimine.command.surface.expectClosed=$expectation" \
  -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 "-Dfabric.gameJarPath=$game" \
  -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"$w/server.log" 2>&1 || { tail -65 "$w/server.log"; exit 1; }
if ! grep -F 'ARTIFACT_NATIVE_WALL_TORCH_PASS' "$w/server.log" || grep -Fq 'ARTIFACT_NATIVE_WALL_TORCH_FAIL' "$w/server.log"; then tail -85 "$w/server.log"; exit 1; fi
