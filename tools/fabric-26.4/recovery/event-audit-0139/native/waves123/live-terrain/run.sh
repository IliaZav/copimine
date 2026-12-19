#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
cfg="$(printenv COPIMINE_RUNTIME_DIR || true)"
if [ -z "$cfg" ]; then cfg="$f/../runtime"; fi
r="$(cd "$cfg" && pwd)"
if [ "$#" -lt 1 ]; then echo "Usage: COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh <candidate.jar>" >&2; exit 64; fi
release="$(realpath "$1")"
testwave=${2:-two}
mode=${3:-normal}
case "$testwave:$mode" in
 two:normal|two:abort|two:blocked) fixture=WaveTwoFixture; property=waveTwo;;
 three:normal|three:suspend|three:resume|three:terrain-loss) fixture=WaveThreeFixture; property=waveThree;;
 *) echo 'Usage: run <candidate.jar> [two (normal|abort|blocked) | three normal]' >&2; exit 64;;
esac
[ -s "$release" ]
if [ "$mode" = resume ]; then
  w="$(realpath "${4:?resume requires exact isolated previous run workdir}")"
  [[ "$w" = "$f"/run.three.suspend.* && -f "$w/server/wave-three-checkpoint.properties" ]]
else
  w="$(mktemp -d "$f/run.$testwave.$mode.XXXXXXXX")"
fi
mkdir -p "$w/classes" "$w/server/mods"
printf 'Loopback fixture directory: %s\n' "$w"
sha256sum "$release"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(find "$r/libraries/compile-api" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$runtimecp:$apicp:$release" -d "$w/classes" "$f/$fixture.java"
printf '{"schemaVersion":1,"id":"copimine_native_wave_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.event.%s"]},"depends":{"fabricloader":">=0.20.1","fabric-api":"*","copimine_rift":"*","minecraft":"26.4"}}\n' "$fixture" > "$w/fabric.mod.json"
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-wave-fixture.jar" -C "$w/classes" . -C "$w" fabric.mod.json
cp "$release" "$w/server/mods/copimine.jar"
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
level-name=guardian-geyser-practice
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19},{"block":"minecraft:deepslate_tiles","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=6
simulation-distance=6
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
[[ -s "$serverjar" ]]
COPIMINE_FEED_PORT=0 timeout 210 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
  -Xms256m -Xmx1250m "-Dcopimine.test.$property=true" "-Dcopimine.test.$property.mode=$mode" -Dcopimine.test.waveTwo.rosterHitGuard=true \
  "-Dfabric.gameJarPath=$serverjar" -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$w/runtime.log" 2>&1 || { tail -100 "$w/runtime.log"; exit 1; }
grep -E 'COPIMINE_WAVE_(TWO|THREE)_FIXTURE|WAVE_THREE_CHECKPOINT' "$w/runtime.log" || true
case "$testwave:$mode" in
 two:normal) marker=COPIMINE_WAVE_TWO_FIXTURE_PASS;;
 two:abort) marker=COPIMINE_WAVE_TWO_FIXTURE_CANCEL_PASS;;
 two:blocked) marker=COPIMINE_WAVE_TWO_FIXTURE_BLOCKED_PASS;;
 three:terrain-loss) marker=COPIMINE_WAVE_THREE_FIXTURE_TERRAIN_LOSS_PASS;;
 three:normal) marker=COPIMINE_WAVE_THREE_FIXTURE_PASS;;
 three:suspend) marker=COPIMINE_WAVE_THREE_FIXTURE_SUSPENDED;;
 three:resume) marker=COPIMINE_WAVE_THREE_FIXTURE_RESTART_PASS;;
esac
if ! grep -Fq "$marker" "$w/runtime.log"; then grep -A14 -B3 'FIXTURE_FAILED' "$w/runtime.log" || tail -55 "$w/runtime.log"; exit 1;fi
