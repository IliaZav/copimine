#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime}")
jar=$(realpath "${2:?exact CopiMine release JAR}"); proof=$(mktemp -d "$d/prelaunch.XXXXXXXX")
loader="$r/libraries/fabric/fabric-loader-0.20.1.jar"
mkdir -p "$proof/proof" "$proof/negative/mods" "$proof/green/mods"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$loader" -d "$proof/proof" "$d/../fabric/tests/DefensePreflight.java"
printf '%s\n' '{"schemaVersion":1,"id":"copimine_defense_test_prelaunch","version":"0.0.1","entrypoints":{"preLaunch":["me.copimine.defense.fixture.DefensePreflight"]}}' >"$proof/proof/fabric.mod.json"
"$r/jdk/bin/jar" cf "$proof/fixture.jar" -C "$proof/proof" .
server="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
for mode in negative green; do
    cp "$jar" "$proof/$mode/mods/copimine.jar";cp "$proof/fixture.jar" "$proof/$mode/mods/"
    if [[ $mode == negative ]];then file="$d/../fabric/out/copimine-defense-observe-0.1.0.jar";else file="$d/CopiMine-Defense-Observe-0.1.0-for-0.15.0.jar";fi
    cp "$file" "$proof/$mode/mods/defense.jar"
    code=0
    (cd "$proof/$mode"; timeout 25s "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -Xmx280m         -Dfabric.gameJarPath="$server" -Dmixin.debug.verbose=true -cp "$(cat "$r/runtime.cp")" net.fabricmc.loader.impl.launch.knot.KnotServer) >"$proof/$mode.log" 2>&1 || code=$?
    if [[ $mode == negative ]];then
        test "$code" -ne 0
        grep -E "requires.*0.14.9|Replace mod.*0.1.0" "$proof/$mode.log"
        ! grep -q COPIMINE_MOVEMENT_AUDIT_FABRIC_LINK_PASS "$proof/$mode.log"
    else
        if [[ $code != 0 ]];then tail -75 "$proof/$mode.log";exit "$code";fi
        grep -E 'Mixing MovementGraceMixin|COPIMINE_MOVEMENT_AUDIT_FABRIC_LINK_PASS' "$proof/$mode.log"
        test "$(grep -c 'Mixing MovementGraceMixin' "$proof/$mode.log")" = 1
        grep -q COPIMINE_MOVEMENT_AUDIT_FABRIC_LINK_PASS "$proof/$mode.log"
    fi
done
printf 'DEFENSE_EXACT_0150_PREFLIGHT_PASS %s\n' "$proof"
