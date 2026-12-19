#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime}")
jar=$(realpath "${2:?exact CopiMine release JAR}"); proof=$(mktemp -d "$d/knot-benign.XXXXXXXX")
loader="$r/libraries/fabric/fabric-loader-0.20.1.jar"
mkdir -p "$proof/proof" "$proof/server/mods"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$loader" -d "$proof/proof" "$d/tests/DefensePreflight.java"
printf '%s\n' '{"schemaVersion":1,"id":"copimine_defense_test_prelaunch","version":"0.0.1","entrypoints":{"preLaunch":["me.copimine.defense.fixture.DefensePreflight"]}}' >"$proof/proof/fabric.mod.json"
"$r/jdk/bin/jar" cf "$proof/server/mods/fixture-only.jar" -C "$proof/proof" .
cp "$jar" "$proof/server/mods/copimine.jar";cp "$d/out/copimine-defense-observe-0.1.0.jar" "$proof/server/mods/"
server_jar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
( cd "$proof/server"; timeout 25s "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -Xmx280m \
    -Dfabric.gameJarPath="$server_jar" -Dmixin.debug.verbose=true -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer ) \
    >"$proof/runtime.log" 2>&1 || { tail -100 "$proof/runtime.log"; exit 1; }
grep -E 'Mixing MovementGraceMixin|COPIMINE_MOVEMENT_AUDIT_FABRIC_LINK_PASS' "$proof/runtime.log"
test "$(grep -c 'Mixing MovementGraceMixin' "$proof/runtime.log")" = 1
