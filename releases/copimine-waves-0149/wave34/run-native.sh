#!/usr/bin/env bash
set -euo pipefail
w=$(cd "$(dirname "$0")"&&pwd)
r=$(cd "$w/../runtime"&&pwd)
j=$(realpath "${1:?jar}"); want=${2:?exact sha}; wave=${3:?3 or 4}; mode=${4:?baseline or green}
[[ $mode == baseline || $mode == green ]]
case "$wave" in
  3) klass=WaveThreeFixture; pkg=me.copimine.fabric.event; flag=waveThree;;
  4) klass=WaveFourAuditFixture; pkg=me.copimine.fabric.test; flag=waveFourAudit;;
  *) exit 2;;
esac
printf '%s  %s\n' "$want" "$j" | sha256sum --check
folder=$(mktemp -d "$w/native.$wave.$mode.XXXXXXXX")
printf 'W%s_NATIVE_DIR %s\n' "$wave" "$folder"
mkdir -p "$folder/classes" "$folder/home" "$folder/server/mods"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$j:$(cat "$r/compile.cp")" -d "$folder/classes" "$w/test/$klass.java"
printf '{"schemaVersion":1,"id":"copimine_0149_wave34_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["%s.%s"]},"depends":{"copimine_rift":"*","minecraft":"26.4"}}\n' "$pkg" "$klass" >"$folder/classes/fabric.mod.json"
"$r/jdk/bin/jar" cf "$folder/server/mods/test-only.jar" -C "$folder/classes" .
cp "$j" "$folder/server/mods/copimine.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
 s.bind(('127.0.0.1',0))
 print(s.getsockname()[1])
PY
)
cd "$folder/server"
printf 'eula=true\n' >eula.txt
cat >server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
pause-when-empty-seconds=0
level-name=wave34-fixture
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":19},{"block":"minecraft:deepslate_tiles","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=6
simulation-distance=6
PROPERTIES
baseflag=false
if [[ $mode == baseline ]]; then baseflag=true;fi
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
env -i HOME="$folder/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 540 \
 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xms192m -Xmx1000m \
 -Djava.awt.headless=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 "-Dcopimine.test.$flag=true" \
 "-Dcopimine.test.wave34.baseline=$baseflag" "-Dfabric.gameJarPath=$serverjar" \
 -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$folder/runtime.log" 2>&1 || { tail -100 "$folder/runtime.log"; exit 1; }
log="$folder/runtime.log"
if [[ $baseflag == true ]]; then
 grep -q "WAVE${wave}_BASELINE_RED" "$log"
elif [[ $wave == 3 ]]; then
 grep -q 'WAVE3_VISIBLE_HOLD_PASS' "$log" && grep -q 'COPIMINE_WAVE_THREE_FIXTURE_PASS portals=3 capture=100' "$log"
else
 grep -q 'WAVE4_COMMITTED_TARGET_PASS' "$log" && grep -q 'WAVE_FOUR_AUDIT_PASS wallBeforePlayer=true otherFloorSafe=true warns=true orbShown=true reflected=9 allThreeDestroyed=true typedClear=true' "$log"
fi || { tail -110 "$log"; exit 1; }
grep -E 'WAVE3_(BASELINE_RED|VISIBLE_HOLD_PASS)|COPIMINE_WAVE_THREE_FIXTURE_PASS|WAVE4_(BASELINE_RED|COMMITTED_TARGET_PASS)|WAVE_FOUR_AUDIT_PASS' "$log"
