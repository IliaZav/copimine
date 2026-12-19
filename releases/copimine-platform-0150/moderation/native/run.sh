#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${COPIMINE_RUNTIME_DIR:-$here/../../../waves-0149/runtime}")
jar=$(realpath "${1:?exact CopiMine JAR}");base=$(realpath "${2:?exact old base}")
if [ -n "${3:-}" ]; then printf '%s  %s\n' "$3" "$jar" | sha256sum --check; fi
out=$(mktemp -d "$here/run.XXXXXXXX");echo "NATIVE_LOG_LOCATION $out"
mkdir -p "$out"/{classes,server,baseline,home}
"$r/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$(cat "$r/compile.cp"):$jar" -d "$out/classes" "$here/ModerationFixture.java"
cp "$here/fabric.mod.json" "$out/classes/fabric.mod.json"
"$r/jdk/bin/jar" cf "$out/fixture.jar" -C "$out/classes" .
run(){
 local wd="$1" file="$2" mode="$3" marker="$4"
 mkdir -p "$wd/mods" "$wd/config/copimine"
 cp "$out/fixture.jar" "$wd/mods/fixture-only.jar"
 cp "$file" "$wd/mods/copimine.jar"
 printf 'eula=true\n' >"$wd/eula.txt"
 printf 'enabled=false\n' >"$wd/config/copimine/auth.properties"
 printf 'end=false\nnether=false\nradius=10000\n' >"$wd/config/copimine/worlds.properties"
 local port;port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY
)
 cat >"$wd/server.properties" <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=moderation-fixture-only
level-type=minecraft:flat
view-distance=4
simulation-distance=3
generate-structures=false
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":2}],"structure_overrides":[]}
PROPERTIES
 (cd "$wd"; env -i HOME="$out/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 80 \
    "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx1000m \
    -Dcopimine.test.moderation=true "-Dcopimine.test.moderation.mode=$mode" -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 \
    "-Dfabric.gameJarPath=$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar" -cp "$(cat "$r/runtime.cp")" \
    net.fabricmc.loader.impl.launch.knot.KnotServer nogui) >"$out/$mode.log" 2>&1 || { tail -100 "$out/$mode.log"; return 1; }
 grep -F "$marker" "$out/$mode.log" || { tail -100 "$out/$mode.log"; return 1; }
}
run "$out/server" "$jar" green COPIMINE_MODERATION_NATIVE_PASS
run "$out/server" "$jar" restart COPIMINE_MODERATION_RESTART_PASS
run "$out/baseline" "$base" baseline COPIMINE_MODERATION_NATIVE_BASELINE
