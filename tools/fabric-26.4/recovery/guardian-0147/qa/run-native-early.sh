#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
r="${COPIMINE_RUNTIME_DIR:-/tmp/copimine-official-runtime-0146}"
release="$(realpath "${1:-$f/../CopiMine-0.14.6-early-guardian-0147-test.jar}")"
w="$(mktemp -d "$f/run.XXXXXXXX")"
mkdir -p "$w/classes" "$w/server/mods"
printf 'Practice fixture directory: %s\n' "$w"
sha256sum "$release"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$release:$(cat "$r/compile.cp")" -d "$w/classes" \
  "$f/GuardianEarlyCombatFixture.java" "$f/GuardianRiftWhiffRed.java"
cat > "$w/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"copimine_guardian_early_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.event.GuardianEarlyCombatFixture"]},"depends":{"copimine_rift":"*","fabric-api":"*"}}
JSON
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-guardian-fixture.jar" -C "$w/classes" . -C "$w" fabric.mod.json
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
enforce-secure-profile=false
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=guardian-practice
level-type=minecraft:flat
generator-settings={"layers":[{"height":1,"block":"minecraft:bedrock"},{"height":5,"block":"minecraft:deepslate"}],"biome":"minecraft:plains","features":false,"lakes":false,"structure_overrides":[]}
generate-structures=false
view-distance=5
simulation-distance=5
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
[[ -s "$serverjar" ]]
COPIMINE_FEED_PORT=0 timeout "${COPIMINE_FIXTURE_TIMEOUT:-450}" "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
  -Xms256m -Xmx1250m -Dcopimine.test.guardianEarly=true "-Dfabric.gameJarPath=$serverjar" \
  -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$w/runtime.log" 2>&1 || { tail -100 "$w/runtime.log"; exit 1; }
if ! grep -q 'GUARDIAN_EARLY_NATIVE_PASS' "$w/runtime.log"; then tail -85 "$w/runtime.log"; exit 1; fi
grep -E 'GUARDIAN_EARLY_|RIFT_SHOVE_NO_FREE_FOLLOWUP_PASS' "$w/runtime.log"
