#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd)
r=$(realpath "${COPIMINE_RUNTIME_DIR:-$here/../runtime}")
jar=$(realpath "${1:?reviewed jar}");want=${2:?exact SHA};mode=${3:?baseline or green}
[[ $mode == baseline || $mode == green ]]
printf '%s  %s\n' "$want" "$jar" | sha256sum --check
mkdir -p "$here/native-runs"
run=$(mktemp -d "$here/native-runs/$mode.XXXXXXXX"); echo "W6_AUDIENCE_NATIVE_RUN $run"
mkdir -p "$run/fixture-classes" "$run/home" "$run/game/mods" "$run/game/config/copimine"
cp "$jar" "$run/game/mods/copimine.jar"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -cp "$jar:$(cat "$r/compile.cp")" -d "$run/fixture-classes" "$here/tests/SiegeAudienceFixture.java"
cat > "$run/fixture-classes/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"copimine_0149_siege_audience_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.SiegeAudienceFixture"]},"depends":{"copimine_rift":"*","minecraft":"26.4"}}
JSON
"$r/jdk/bin/jar" cf "$run/game/mods/test-only.jar" -C "$run/fixture-classes" .
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY
)
cd "$run/game"
printf 'eula=true\n' >eula.txt
printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
cat >server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=siege-audience-disposable
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19}],"structure_overrides":[]}
spawn-monsters=false
view-distance=4
simulation-distance=4
generate-structures=false
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
selected=false; mark=PASS; if [[ $mode == baseline ]];then selected=true;mark=BASELINE_RED;fi
runtimecp=$(cat "$r/runtime.cp")
env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 540 \
 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xms192m -Xmx1000m \
 -Djava.awt.headless=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 '-Dcopimine.test.siegeAudience=true' \
 "-Dcopimine.test.siegeAudience.baseline=$selected" "-Dfabric.gameJarPath=$serverjar" \
 -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$run/runtime.log" 2>&1 || { tail -100 "$run/runtime.log"; exit 1; }
log="$run/runtime.log"
if ! (grep -q "SIEGE_W6_AUDIENCE_$mark form=mortar" "$log" && grep -q "SIEGE_W6_AUDIENCE_$mark form=cannon" "$log");then
  tail -110 "$log";exit 1
fi
grep -E 'SIEGE_W6_AUDIENCE_(BASELINE_RED|PASS)' "$log"
