#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
cfg="$(printenv COPIMINE_RUNTIME_DIR || true)"
[ -n "$cfg" ] || { echo "Set COPIMINE_RUNTIME_DIR to the pinned runtime directory." >&2; exit 64; }
r="$(cd "$cfg" && pwd)"
if [ "$#" -lt 1 ]; then echo "Usage: bash run-native.sh <candidate.jar> [duo|five|cold-echo|cold-handoff|footfall]" >&2; exit 64; fi
release="$(realpath "$1")"
mode=duo
if [ "$#" -gt 1 ]; then mode="$2"; fi
case "$mode" in duo|five|cold-echo|cold-handoff|footfall) ;; *) exit 64;; esac
testsrc="${COPIMINE_TRIAL_SOURCE:-$f/trials-native}"
terrain="${COPIMINE_TRIAL_TERRAIN:-$testsrc/../wave-five/FogFixtureTerrain.java}"
[ -s "$terrain" ]
expected=${EXPECTED_SHA256:?pin the exact candidate SHA-256}
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
printf '%s  %s\n' "$expected" "$release" | sha256sum --check
[ -s "$release" ]
w="$(mktemp -d "${COPIMINE_QA_DIR:-${TMPDIR:-/tmp}}/copimine-w7.$mode.XXXXXXXX")"
mkdir -p "$w/classes" "$w/server/mods"
printf 'Loopback fixture directory: %s\n' "$w"
sha256sum "$release"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(find "$r/libraries/compile-api" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$runtimecp:$apicp:$release" -d "$w/classes" "$testsrc/"*.java "$terrain"
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-geyser-fixture.jar" -C "$w/classes" . -C "$testsrc" fabric.mod.json -C "$testsrc" copimine-trial-native.mixins.json
cp "$release" "$w/server/mods/copimine.jar"
printf '%s  %s\n' "$expected" "$w/server/mods/copimine.jar" | sha256sum --check
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(("127.0.0.1",0)); print(s.getsockname()[1])
PY
)
cd "$w/server"
printf 'eula=true\n' > eula.txt
cat > server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=copimine-w7-qa
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19},{"block":"minecraft:deepslate_tiles","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=6
simulation-distance=6
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
[[ -s "$serverjar" ]]
launch(){
  local stage=$1 logfile=$2
  env -u COPIMINE_WEBHOOK_URL -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN -u COPIMINE_SITE_BRIDGE_TOKEN \
  COPIMINE_FEED_PORT=0 timeout 320 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
    -Xms224m -Xmx1000m -Dcopimine.test.trialNative=true "-Dcopimine.test.trialNative.mode=$stage" \
    "-Dfabric.gameJarPath=$serverjar" -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$logfile" 2>&1 || { tail -100 "$logfile"; return 1; }
}
if [[ "$mode" == cold-* ]]; then
    launch "${mode}-seed" "$w/first-boot.log"
    grep -F 'COPIMINE_TRIAL_NATIVE CHECKPOINT' "$w/first-boot.log"
    launch "${mode}-restore" "$w/runtime.log"
else
    launch "$mode" "$w/runtime.log"
fi
grep -E 'COPIMINE_(TRIAL_NATIVE|FOOTFALL)' "$w/runtime.log" || true
if ! grep -Eq 'COPIMINE_(TRIAL_NATIVE|FOOTFALL).*PASS' "$w/runtime.log"; then tail -85 "$w/runtime.log"; exit 1; fi
