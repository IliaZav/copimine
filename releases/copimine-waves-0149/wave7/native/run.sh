#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
rt="$(realpath "$here/../../runtime")"
candidate="$(realpath "${1:?exact CopiMine release JAR}")"; hash=${2:?exact candidate SHA-256}; mode=${3:-front-cover}
[[ "$hash" =~ ^[0-9a-f]{64}$ ]]
case "$mode" in front-cover|duo|five|cold-echo|cold-handoff|footfall) ;; *) exit 2 ;; esac
printf '%s  %s\n' "$hash" "$candidate" | sha256sum --check
run=$(mktemp -d "$here/run-${hash:0:8}.${mode}.XXXXXXXX")
printf 'W7_NATIVE_LOGS %s\n' "$run"
mkdir -p "$run/bin" "$run/home" "$run/server/mods" "$run/server/config/copimine"
"$rt/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none -cp "$candidate:$(cat "$rt/compile.cp")" -d "$run/bin" "$here/"*.java
cp "$here/"*.json "$run/bin/"
"$rt/jdk/bin/jar" cf "$run/server/mods/trial-native-fixture.jar" -C "$run/bin" .
cp "$candidate" "$run/server/mods/copimine.jar"
printf '%s  %s\n' "$hash" "$run/server/mods/copimine.jar" | sha256sum --check
cd "$run/server"
printf 'eula=true\n' >eula.txt
printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
port=$(python3 -B - <<'PYPORT'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1",0)); print(sock.getsockname()[1])
PYPORT
)
cat > server.properties <<PROPERTIES
level-name=trial-native-fixture
level-type=minecraft:flat
generate-structures=false
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-rcon=false
enable-query=false
enable-status=false
pause-when-empty-seconds=0
view-distance=5
simulation-distance=5
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":2}],"structure_overrides":[]}
PROPERTIES
serverjar="$rt/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
launch() {
    local phase=$1 logfile=$2
    env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout "${COPIMINE_FIXTURE_TIMEOUT:-490}" \
        "$rt/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx960m \
        -Dcopimine.test.trialNative=true "-Dcopimine.test.trialNative.mode=$phase" -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 \
        "-Dfabric.gameJarPath=$serverjar" -cp "$(cat "$rt/runtime.cp")" \
        net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$logfile" 2>&1 || { tail -100 "$logfile"; return 1; }
}
if [[ "$mode" == cold-* ]]; then
    launch "${mode}-seed" "$run/first-boot.log"
    grep -F 'COPIMINE_TRIAL_NATIVE CHECKPOINT' "$run/first-boot.log"
    launch "${mode}-restore" "$run/runtime.log"
else
    launch "$mode" "$run/runtime.log"
fi
grep -E 'COPIMINE_TRIAL_NATIVE (PASS|FRONT|SPEAR_VOLLEY)' "$run/runtime.log" || true
grep -F 'COPIMINE_TRIAL_NATIVE PASS' "$run/runtime.log" >/dev/null || { tail -100 "$run/runtime.log"; exit 1; }
