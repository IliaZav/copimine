#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd); w=$(cd "$here/.."&&pwd)
rt=${COPIMINE_RUNTIME_DIR:-$(cd "$w/../../waves-0149/runtime"&&pwd)}
jar=$(realpath "${1:?candidate}"); run=$(mktemp -d "$here/loopback.XXXXXXXX")
printf 'CIVIC_NATIVE_RUN_DIR %s\n' "$run"
mkdir -p "$run/bin" "$run/home" "$run/server/mods" "$run/server/config/copimine"
"$rt/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$(cat "$rt/compile.cp"):$jar" -d "$run/bin" "$here/ElectionCivicFixture.java"
cp "$here/fabric.mod.json" "$run/bin/fabric.mod.json"
"$rt/jdk/bin/jar" cf "$run/server/mods/fixture-only.jar" -C "$run/bin" .
cp "$jar" "$run/server/mods/copimine.jar"
cd "$run/server"
printf 'isolated-civic\n' >fixture.marker
printf 'eula=true\n' >eula.txt; printf 'enabled=false\n' >config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n' >config/copimine/worlds.properties
cat >config/copimine/election.properties <<'PROPERTIES'
phase=APPLICATIONS
cycle=9
round=1
termEnd=0
president=
presidentName=
app.00000000-0000-0392-0000-000000000001=Improve roads around local spawn.
name.00000000-0000-0392-0000-000000000001=LocalQuartz
PROPERTIES
read -r gamePort bridgePort < <(python3 - <<'PY'
import socket
with socket.socket() as a,socket.socket() as b:
    a.bind(('127.0.0.1',0));b.bind(('127.0.0.1',0))
    print(a.getsockname()[1],b.getsockname()[1])
PY
)
cat >server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$gamePort
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=disposable-civic
level-type=minecraft:flat
view-distance=6
simulation-distance=6
generate-structures=false
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":135},{"block":"minecraft:grass_block","height":2}],"structure_overrides":[]}
PROPERTIES
serverjar="$rt/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
case "${2:-civic}" in
  civic) modes=(first cold);;
  rounds) modes=(tie runoff annul expiry);;
  *) exit 2;;
esac
for mode in "${modes[@]}"; do
    if [[ $mode == annul ]]; then
        cp config/copimine/election.properties publication.fixture-copy
    fi
    if [[ $mode == expiry ]]; then
        # Independent check on the frozen synthetic post-election fixture, not a game command.
        cp publication.fixture-copy config/copimine/election.properties
        sed -i 's/^termEnd=.*/termEnd=1/' config/copimine/election.properties
    fi
    env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 \
      COPIMINE_CIVIC_BLACK_QA="${COPIMINE_CIVIC_BLACK_QA:-}" COPIMINE_CIVIC_QA_PYTHON="${COPIMINE_CIVIC_QA_PYTHON:-/usr/bin/python3}" \
      COPIMINE_SITE_BRIDGE_PORT="$bridgePort" COPIMINE_SITE_BRIDGE_TOKEN=only-disposable-civic-loopback-token-000000 \
      timeout 160 "$rt/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx1000m \
      -Dcopimine.test.civic=true "-Dcopimine.test.civic.mode=$mode" -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 \
      "-Dfabric.gameJarPath=$serverjar" -cp "$(cat "$rt/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer nogui \
      >"$run/$mode.log" 2>&1 || { tail -90 "$run/$mode.log"; exit 1; }
    if [[ $mode =~ ^(runoff|annul|expiry)$ ]]; then
      grep "CIVIC_ROUNDS_PASS $mode " "$run/$mode.log"
    fi
    grep "CIVIC_NATIVE_PASS $mode " "$run/$mode.log" || { tail -90 "$run/$mode.log"; exit 1; }
done
printf 'CIVIC_NATIVE_RUN_DIR %s\n' "$run"
