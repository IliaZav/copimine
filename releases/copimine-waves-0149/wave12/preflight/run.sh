#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime SDK directory}")
jar=$(realpath "${2:-$d/../waves12-overlay.jar}"); work=$(mktemp -d "$d/exec.XXXXXXXX")
loader="$r/libraries/fabric/fabric-loader-0.20.1.jar"
mkdir -p "$work/proof" "$work/server/mods" "$work/client/mods"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$loader" -d "$work/proof" "$d/Waves12Preflight.java"
cat > "$work/proof/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"copimine_waves12_link_fixture","version":"0.0.1","entrypoints":{"preLaunch":["com.copimine.fixture.earlywave.Waves12Preflight"]}}
JSON
"$r/jdk/bin/jar" cf "$work/fixture.jar" -C "$work/proof" .
base_cp=$(cat "$r/runtime.cp")
server_jar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
client_cp=$(find "$r/libraries/client" -type f -name '*.jar' -print | sort | paste -sd:)
echo "$work"
for env in server client; do
  cp "$jar" "$work/$env/mods/copimine.jar"; cp "$work/fixture.jar" "$work/$env/mods/"
  cp="$base_cp"; game="$server_jar"; entry=KnotServer
  if [[ $env == client ]]; then cp="${base_cp%:*}:$client_cp:$r/client.jar"; game="$r/client.jar"; entry=KnotClient; fi
  ( cd "$work/$env"; timeout 25s "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -Xmx420m \
    -Dfabric.gameJarPath="$game" -Dmixin.debug.verbose=true -cp "$cp" "net.fabricmc.loader.impl.launch.knot.$entry" ) >"$work/$env.log" 2>&1 || { tail -100 "$work/$env.log"; exit 1; }
  grep -E "Mixing (RiftEarlyWaveMixin|WatcherRuptureVisibilityMixin|CarrierThreadMixin|WatcherSceneClockMixin|WatcherRuptureClockClientMixin|WatcherAshMeshMixin)|WAVE12_(FABRIC_LINK_PASS|MIXIN_TARGET)" "$work/$env.log"
  grep -q "WAVE12_FABRIC_LINK_PASS ${env^^}" "$work/$env.log"
done
test "$(grep -hEc 'Mixing (RiftEarlyWaveMixin|WatcherRuptureVisibilityMixin)' "$work/server.log")" = 2
test "$(grep -hEc 'Mixing (CarrierThreadMixin|WatcherSceneClockMixin|WatcherRuptureClockClientMixin|WatcherAshMeshMixin)' "$work/client.log")" = 4
