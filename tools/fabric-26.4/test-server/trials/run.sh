#!/usr/bin/env bash
set -euo pipefail

src=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$src/../../../.." && pwd)
build=$(cd "${COPIMINE_BUILD_DIR:-$repo/build/fabric-26.4}" && pwd)
game="$build/CopiMine-26.4-preview.jar"
if [[ ! "${EXPECTED_SHA256:?set the pinned candidate hash}" =~ ^[a-f0-9]{64}$ ]]; then exit 2; fi
printf '%s  %s\n' "$EXPECTED_SHA256" "$game" | sha256sum --check
jbin=${JAVA_HOME:+$JAVA_HOME/bin/}
root=${COPIMINE_QA_DIR:-${TMPDIR:-/tmp}}
out=$(mktemp -d "$root/copimine-trial.XXXXXX")
mkdir -p "$out/dependencies" "$out/classes" "$out/server/mods" "$out/jtmp"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:-UsePerfData -Djava.io.tmpdir=$out/jtmp"
echo "EVIDENCE $out/runtime.log"
(
  cd "$out/dependencies"
  "${jbin}jar" xf "$build/server.jar"
  "${jbin}jar" xf "$build/fabric-api-0.169.4+26.4.jar"
  cp=$(find META-INF "$build/libraries" -name '*.jar' -printf '%p:')
  "${jbin}javac" -proc:none -cp "$cp$game" -d "$out/classes" "$src/TrialFixture.java"
)
"${jbin}jar" cf "$out/server/mods/trial-fixture.jar" -C "$out/classes" . -C "$src" fabric.mod.json
cp "$game" "$out/server/mods/CopiMine.jar"
printf '%s  %s\n' "$EXPECTED_SHA256" "$out/server/mods/CopiMine.jar" | sha256sum --check
cd "$out/server"
ln -s "$build/libraries" libraries
ln -s "$build/server.jar" server.jar
cp "$build/fabric-server-launch.jar" .
printf 'eula=true\n' >eula.txt
port=$(python3 -B - <<'PYPORT'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PYPORT
)
cat > server.properties <<PROPERTIES
level-name=trials-qa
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
view-distance=4
simulation-distance=4
PROPERTIES
start_fixture(){
    local logfile=$1
    shift
    env -u COPIMINE_WEBHOOK_URL -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN -u COPIMINE_SITE_BRIDGE_TOKEN       COPIMINE_FEED_PORT=0 timeout 210 "${jbin}java"       -Dcopimine.test.trials=true -Dcopimine.test.trials.expanded=true "$@" -Xms224m -Xmx640m       -jar fabric-server-launch.jar nogui > "$logfile" 2>&1 || { tail -100 "$logfile"; return 1; }
}
if [[ ${1:-trials} == recovery ]]; then
    mkdir -p config/copimine
    cat >config/copimine/arena.properties <<'WORLD'
world=minecraft:overworld
x=0.5
y=-60.0
z=0.5
radius=38
coreX=8.5
coreY=-60.0
coreZ=0.5
WORLD
    cat >config/copimine/event.properties <<'STATE'
generation=4301
phase=WAVE_7
wave=7
progress=4
target=4
official=false
handoffAtMillis=0
STATE
    start_fixture "$out/runtime.log" -Dcopimine.test.trials.recovery=true
    grep -F 'COPIMINE_TRIALS_RECOVERY PASS progress=4 noArchmage=true preservedDeadline=false' "$out/runtime.log"
    start_fixture "$out/restart.log" -Dcopimine.test.trials.recovery=true -Dcopimine.test.trials.existingReceipt=true
    grep -F 'COPIMINE_TRIALS_RECOVERY PASS progress=4 noArchmage=true preservedDeadline=true' "$out/restart.log"
else
    start_fixture "$out/runtime.log"
    grep -F 'COPIMINE_TRIALS PASS' "$out/runtime.log" || { tail -100 "$out/runtime.log"; exit 1; }
fi
