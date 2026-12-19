#!/usr/bin/env bash
set -euo pipefail
w="$(cd "$(dirname "$0")" && pwd)"
r="$(realpath "${COPIMINE_RUNTIME_DIR:?Missing official runtime}")"
j="$(realpath "$1")"
printf '%s  %s\n' "${EXPECTED_SHA256:?Missing candidate SHA}" "$j" | sha256sum --check
run="$(mktemp -d "$w/native.XXXXXXXX")"
mkdir -p "$run/classes" "$run/server/mods"
printf '%s\n' "$run"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(cat "$r/compile.cp")"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$apicp:$j" -d "$run/classes" "$w/SealIVRehearsal.java"
printf '%s\n' '{"schemaVersion":1,"id":"copimine_seal_rehearsal","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.SealIVRehearsal"]},"depends":{"fabricloader":">=0.20.1","copimine_rift":"*","minecraft":"26.4"}}' > "$run/classes/fabric.mod.json"
"$r/jdk/bin/jar" cf "$run/server/mods/seal-collapse-fixture.jar" -C "$run/classes" .
cp "$j" "$run/server/mods/copimine.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(("127.0.0.1",0)); print(s.getsockname()[1])
PY
)
cd "$run/server"
printf 'isolated-seal-test\n' > loopback-fixture.marker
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
level-name=disposable-seal-practice
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19}],"structure_overrides":[]}
generate-structures=false
view-distance=4
simulation-distance=4
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
COPIMINE_FEED_PORT=0 timeout 360 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xms192m -Xmx1000m \
  -Dcopimine.test.sealIVRehearsal=true -Dcopimine.test.roofCompact=${EXPECTED_COMPACT:-false} -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 "-Dfabric.gameJarPath=$serverjar" -cp "$runtimecp" \
  net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$run/runtime.log" 2>&1 || { tail -100 "$run/runtime.log"; exit 1; }
grep -E 'REHEARSAL_(ACTIVE|BURST)|SEAL_IV_REHEARSAL_PASS' "$run/runtime.log" || { tail -100 "$run/runtime.log"; exit 1; }

grep -q 'SEAL_IV_REHEARSAL_PASS' "$run/runtime.log" || { tail -100 "$run/runtime.log"; exit 1; }
