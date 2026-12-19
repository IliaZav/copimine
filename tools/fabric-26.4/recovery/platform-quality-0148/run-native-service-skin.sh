#!/usr/bin/env bash
set -euo pipefail
w=$(cd "$(dirname "$0")"&&pwd)
r=${COPIMINE_RUNTIME_DIR:-/tmp/copimine-official-runtime-0146}
root=${COPIMINE_TEST_RUNS:-/workspace/scratch/5e3aedc9122c/platform-runs-0148/identity-layout}
clone=${COPIMINE_SERVICE_ROUTE_TEMPLATE:-/tmp/copimine-service-route-clone-0148/world-template}
jar=$(realpath "${1:?reviewed jar}");want=${2:?exact SHA};mode=${3:?baseline or green}
[[ $mode == baseline || $mode == green || $mode == reopen ]]
printf '%s  %s\n' "$want" "$jar" | sha256sum --check
mkdir -p "$root"
run=$(mktemp -d "$root/$mode.XXXXXXXX"); printf 'PLATFORM_NATIVE_RUN %s\n' "$run"
mkdir -p "$run/fixture-classes" "$run/home" "$run/game/mods" "$run/game/config/copimine"
if [[ $mode == reopen ]]; then
  previous=$(realpath "${4:?previous successful synthetic green run}")
  [[ $previous == "$root"/green.* ]] && grep -q 'SERVICE_LAYOUT_NATIVE_PASS mode=green' "$previous/runtime.log"
  cp -r "$previous/game/service-route-clone" "$run/game/service-route-clone"
  cp "$previous/game/config/copimine/"service-layout.*plan "$run/game/config/copimine/"
  cp "$previous/game/config/copimine/"service-layout-*.done "$run/game/config/copimine/"
else
  cp -r "$clone" "$run/game/service-route-clone"
fi
cp "$jar" "$run/game/mods/copimine.jar"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -cp "$jar:$(cat "$r/compile.cp")" -d "$run/fixture-classes" "$w/layout/tests/ServiceRouteFixture.java" "$w/skin-only/tests/SkinRosterFixture.java"
cat > "$run/fixture-classes/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"copimine_0148_surface_fixture","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.platform.ServiceRouteFixture","me.copimine.fabric.test.SkinRosterFixture"]},"depends":{"copimine_rift":"*","minecraft":"26.4"}}
JSON
"$r/jdk/bin/jar" cf "$run/game/mods/test-only.jar" -C "$run/fixture-classes" .
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PY
)
cd "$run/game"
printf 'isolated physical layout\n' >isolated-layout-fixture.marker
printf 'eula=true\n' > eula.txt
printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
cat >ops.json <<'JSON'
[{"uuid":"6b9ef402-a7bc-4fa0-a96f-3508abc2043f","name":"FixtureOpOnly","level":4,"bypassesPlayerLimit":false}]
JSON
cat > server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=service-route-clone
spawn-protection=16
view-distance=4
simulation-distance=4
generate-structures=false
PROPERTIES
runtimecp=$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 540 \
 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xms192m -Xmx1000m \
 -Djava.awt.headless=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 '-Dcopimine.test.serviceLayout=true' \
 "-Dcopimine.test.layoutMode=$mode" '-Dcopimine.test.skinRoster=true' "-Dfabric.gameJarPath=$serverjar" \
 -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$run/runtime.log" 2>&1 || { tail -100 "$run/runtime.log"; exit 1; }
log="$run/runtime.log"
if [[ $mode == baseline ]]; then
 grep -q 'SERVICE_LAYOUT_BASELINE_RED lockedEndHomeUnavailable=true physicalStationsAbsent=true' "$log" &&
 grep -q 'SITE_SKIN_ROSTER_NATIVE_RED: cached skin never reaches a late ready client: delivered=0' "$log"
else
 grep -q "SERVICE_LAYOUT_NATIVE_PASS mode=$mode clearRoute=24 nativePanels=3" "$log" &&
 grep -q 'SITE_SKIN_ROSTER_NATIVE_PASS lateNegotiation=true readyReceipt=true textureOnce=true slimPreserved=true' "$log" &&
 { [[ $mode == green ]] || { grep -q 'COPIMINE_SERVICE_LAYOUT_VERIFIED .*writes=0' "$log" && ! grep -q 'COPIMINE_SERVICE_LAYOUT_INSTALLED' "$log"; }; }
fi || { tail -110 "$log"; exit 1; }
grep -E 'SERVICE_LAYOUT_(REFUSED|READY|INSTALLED|VERIFIED|BASELINE_RED|NATIVE_PASS)|SITE_SKIN_ROSTER_NATIVE_' "$log"
