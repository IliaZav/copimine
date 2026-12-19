#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
r="$(realpath "${COPIMINE_RUNTIME_DIR:?Set COPIMINE_RUNTIME_DIR}")"
release="$(realpath "$1")"; w="$(mktemp -d "$f/run.XXXXXXXX")"
printf 'Alchemy fixture directory: %s\n' "$w"
sha256sum "$release"
mkdir -p "$w/classes" "$w/server/mods"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(find "$r/libraries/compile-api" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$runtimecp:$apicp:$release" -d "$w/classes" "$f/AlchemyNativeFixture.java"
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-alchemy-fixture.jar" -C "$w/classes" . -C "$f" fabric.mod.json
cp "$release" "$w/server/mods/copimine.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0)); print(s.getsockname()[1])
PY
)
cd "$w/server"
python3 "$f/seed-test-only.py" config/copimine/alchemy.json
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
level-name=alchemy-practice
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=5
simulation-distance=5
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
[[ -s "$serverjar" ]]
COPIMINE_FEED_PORT=0 timeout 175 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
  -Xms256m -Xmx1250m -Dcopimine.test.alchemyNative=true "-Dfabric.gameJarPath=$serverjar" \
  -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$w/runtime.log" 2>&1 || { tail -100 "$w/runtime.log"; exit 1; }
if ! grep -q ALCHEMY_NATIVE_PASS "$w/runtime.log"; then tail -85 "$w/runtime.log"; exit 1; fi
grep -E 'ALCHEMY_NATIVE|COPIMINE_FORMULAS' "$w/runtime.log"
