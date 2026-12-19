#!/usr/bin/env bash
set -euo pipefail
w=$(cd "$(dirname "$0")"&&pwd)
r=${COPIMINE_RUNTIME_DIR:-$(cd "$w/../runtime"&&pwd)}
j=$(realpath "${1:?jar}"); want=${2:?exact sha}; mode=${3:?baseline or green}
[[ $mode == baseline || $mode == green ]]
printf '%s  %s\n' "$want" "$j" | sha256sum --check
folder=$(mktemp -d "$w/native.$mode.XXXXXXXX"); printf 'W5_NATIVE_DIR %s\n' "$folder"
mkdir -p "$folder/classes" "$folder/home" "$folder/server/mods"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$j:$(cat "$r/compile.cp")" -d "$folder/classes" "$w/tests/WaveFiveObstructedApproachFixture.java"
cat > "$folder/classes/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"copimine_0149_wave5_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.WaveFiveObstructedApproachFixture"]},"depends":{"copimine_rift":"*","minecraft":"26.4"}}
JSON
"$r/jdk/bin/jar" cf "$folder/server/mods/test-only.jar" -C "$folder/classes" .
cp "$j" "$folder/server/mods/copimine.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY
)
cd "$folder/server"
printf 'eula=true\n' >eula.txt
cat >server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
pause-when-empty-seconds=0
level-name=wave5-obstruction-fixture
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19},{"block":"minecraft:deepslate_tiles","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=6
simulation-distance=6
PROPERTIES
baseflag=false
if [[ $mode == baseline ]]; then baseflag=true;fi
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
env -i HOME="$folder/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 540 \
 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xms192m -Xmx1000m \
 -Djava.awt.headless=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 '-Dcopimine.test.waveFiveApproach=true' \
 "-Dcopimine.test.waveFiveBaseline=$baseflag" "-Dfabric.gameJarPath=$serverjar" \
 -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$folder/runtime.log" 2>&1 || { tail -100 "$folder/runtime.log"; exit 1; }
log="$folder/runtime.log"
if [[ $baseflag == true ]]; then
 grep -q 'WAVE5_BLOCKED_ROUTE_BASELINE_RED trappedWither=true genuineWarning=true' "$log"
else
 grep -q 'WAVE5_ROUTE_WITHHELD .*players=1' "$log" && grep -q 'WAVE5_BLOCKED_ROUTE_PASS fogVisible=true blockedExposure=0 reachableExposure=' "$log"
fi || { tail -110 "$log"; exit 1; }
grep -E 'WAVE5_(WARNING|LIVE|ROUTE_WITHHELD|BLOCKED_ROUTE_)' "$log"
