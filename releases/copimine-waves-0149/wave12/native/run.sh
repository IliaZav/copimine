#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime SDK directory}")
jar=$(realpath "${2:?exact candidate JAR}"); mode="${3:?w1 or w2}"
expect="${4:-green}"
case $mode in
w1) cls=WaveOneLiveRegression; entry=me.copimine.fabric.test.WaveOneLiveRegression; opt=copimine.test.waveOneSight; allow='WAVE12_LIVE_W1_PASS'; reject='duplicate native START discarded accepted centering time';;
w2) cls=WaveTwoLiveRegression; entry=me.copimine.fabric.event.WaveTwoLiveRegression; opt=copimine.test.waveTwo; allow='WAVE12_LIVE_W2_PASS'; reject='real Watcher corpse concealed from unnegotiated bystander';;
*) exit 42;;
esac
run=$(mktemp -d "$d/exec.$mode.XXXXXXXX")
mkdir -p "$run/bin" "$run/home" "$run/server/mods" "$run/server/config/copimine"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$(cat "$r/compile.cp"):$jar" -d "$run/bin" "$d/$cls.java"
[[ ${COMPILE_ONLY:-0} != 0 ]] && exit 0
printf '{"schemaVersion":1,"id":"copimine_waves12_native_fixture","version":"0.0.1","environment":"server","entrypoints":{"server":["%s"]}}\n' "$entry" > "$run/bin/fabric.mod.json"
"$r/jdk/bin/jar" cf "$run/server/mods/test-only.jar" -C "$run/bin" .
cp "$jar" "$run/server/mods/copimine.jar"
cd "$run/server"
printf 'eula=true\n' >eula.txt
printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
port=$(python3 - <<'PY2'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY2
)
cat >server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=disposable-0149-wave-path
level-type=minecraft:flat
view-distance=6
simulation-distance=6
generate-structures=false
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":2}],"structure_overrides":[]}
PROPERTIES
echo "$run"
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 145 \
 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx1000m \
 -D"$opt"=true -Dcopimine.test.waveTwo.rosterHitGuard=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 \
 "-Dfabric.gameJarPath=$serverjar" -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer nogui \
 > "$run/native.log" 2>&1 || { tail -100 "$run/native.log"; exit 1; }
marker="$allow"; [[ $expect == red ]] && marker="$reject"
grep -F "$marker" "$run/native.log" || { tail -60 "$run/native.log"; exit 1; }
