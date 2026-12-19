#!/usr/bin/env bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$src/../../../.." && pwd)
build=$(cd "${COPIMINE_BUILD_DIR:-$repo/build/fabric-26.4}" && pwd)
case "${1:-duo}" in duo|five|cold-echo|cold-handoff|footfall) mode=${1:-duo} ;; *) echo "Use duo, five, cold-echo, cold-handoff or footfall" >&2; exit 2;; esac
expected=${EXPECTED_SHA256:?pin the exact candidate SHA-256}
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
game="$build/CopiMine-26.4-preview.jar"
printf '%s  %s\n' "$expected" "$game" | sha256sum --check
root=${COPIMINE_QA_DIR:-${TMPDIR:-/tmp}}
out=$(mktemp -d "$root/copimine-trial-native.XXXXXX")
mkdir -p "$out/dependencies" "$out/classes" "$out/server/mods" "$out/jtmp"
jbin=${JAVA_HOME:+$JAVA_HOME/bin/}
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:-UsePerfData -Djava.awt.headless=true -Djava.io.tmpdir=$out/jtmp"
printf 'TRIAL_NATIVE_EVIDENCE %s\n' "$out"
(
  cd "$out/dependencies"
  "${jbin}jar" xf "$build/server.jar"
  "${jbin}jar" xf "$build/fabric-api-0.169.4+26.4.jar"
  cp=$(find -L META-INF "$build/libraries" -name '*.jar' -printf '%p:')
  "${jbin}javac" -proc:none -cp "$cp$game" -d "$out/classes" "$src/"*.java "$src/../wave-five/FogFixtureTerrain.java"
)
"${jbin}jar" cf "$out/server/mods/trial-native-fixture.jar" -C "$out/classes" . -C "$src" fabric.mod.json -C "$src" copimine-trial-native.mixins.json
cp "$game" "$out/server/mods/CopiMine.jar"
printf '%s  %s\n' "$expected" "$out/server/mods/CopiMine.jar" | sha256sum --check
cd "$out/server"
ln -s "$build/libraries" libraries
ln -s "$build/server.jar" server.jar
cp "$build/fabric-server-launch.jar" .
printf 'eula=true\n' >eula.txt
port=$(python3 -B - <<'PYPORT'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1",0))
    print(sock.getsockname()[1])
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
PROPERTIES
cap=${COPIMINE_FIXTURE_HEAP_MB:-960}
[[ "$cap" =~ ^[0-9]{3,4}$ ]] && ((10#$cap>=512&&10#$cap<=1500)) || exit 2
launch() {
    local phase=$1 logfile=$2
    env -u COPIMINE_WEBHOOK_URL -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN -u COPIMINE_SITE_BRIDGE_TOKEN \
      COPIMINE_FEED_PORT=0 timeout "${COPIMINE_FIXTURE_TIMEOUT:-320}" "${jbin}java" \
      -Dcopimine.test.trialNative=true -Dcopimine.test.trialNative.mode="$phase" -Xms224m -Xmx"$cap"m \
      -jar fabric-server-launch.jar nogui > "$logfile" 2>&1 || { tail -100 "$logfile"; return 1; }
}
if [[ "$mode" == cold-* ]]; then
    launch "${mode}-seed" "$out/first-boot.log"
    grep -F 'COPIMINE_TRIAL_NATIVE CHECKPOINT' "$out/first-boot.log" || { tail -100 "$out/first-boot.log"; exit 1; }
    launch "${mode}-restore" "$out/runtime.log"
else
    launch "$mode" "$out/runtime.log"
fi
grep -F 'COPIMINE_TRIAL_NATIVE PASS' "$out/runtime.log" || { tail -100 "$out/runtime.log"; exit 1; }
