#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
cfg="$(printenv COPIMINE_RUNTIME_DIR || true)"
if [ -z "$cfg" ]; then cfg="$f/../runtime"; fi
r="$(cd "$cfg" && pwd)"
if [ "$#" -lt 1 ]; then echo "Usage: COPIMINE_RUNTIME_DIR=/path/to/runtime bash run-native.sh <candidate.jar>" >&2; exit 64; fi
release="$(realpath "$1")"
mode=wave-one-sight
[ -s "$release" ]
w="$(mktemp -d "$f/run.$mode.XXXXXXXX")"
mkdir -p "$w/classes" "$w/server/mods"
printf 'Loopback fixture directory: %s\n' "$w"
sha256sum "$release"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(find "$r/libraries/compile-api" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$runtimecp:$apicp:$release" -d "$w/classes" "$f/WaveOneChargeSightFixture.java"
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-geyser-fixture.jar" -C "$w/classes" . -C "$f" fabric.mod.json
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
  -Xms256m -Xmx1250m -Dcopimine.test.waveOneSight=true \
  "-Dfabric.gameJarPath=$serverjar" -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$w/runtime.log" 2>&1 || { tail -100 "$w/runtime.log"; exit 1; }
grep -E 'WAVE_ONE_CHARGE_SIGHT_(PASS|FAIL)' "$w/runtime.log" || true
if ! grep -Fq WAVE_ONE_CHARGE_SIGHT_PASS "$w/runtime.log"; then grep -A13 -B3 WAVE_ONE_CHARGE_SIGHT_FAIL "$w/runtime.log" || tail -50 "$w/runtime.log"; exit 1;fi
