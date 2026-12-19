#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rt="$(realpath ../runtime)"; jar="$(realpath ${1:-wave-seven-only.jar})"
run=$(mktemp -d "$PWD/knot-check.XXXXXXXX")
mkdir -p "$run/bin" "$run/mods" "$run/home"
cp "$jar" "$run/mods/CopiMine.jar"
base=$(cat "$rt/runtime.cp")
"$rt/jdk/bin/javac" -proc:none -cp "$base" -d "$run/bin" KnotLoadContract.java
cd "$run"
for side in SERVER CLIENT; do
    args=()
    if [[ $side == SERVER ]]; then
        game="$rt/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
        cp="$base"
    else
        game="$rt/client.jar"
        cp=$(tr : '\n' < "$rt/compile.cp" | grep -vE 'server-26\.4\.jar|fabric-api-0\.169\.4|META-INF/jars/fabric-'|paste -sd:)
        args=(--gameDir "$run")
    fi
    echo "$side knots in $run"
    env -i HOME="$run/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 timeout 95 \
        "$rt/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx224m \
        -Djava.awt.headless=true "-Dfabric.gameJarPath=$game" "-Dfabric.modsFolder=$run/mods" \
        -cp "$run/bin:$game:$cp" KnotLoadContract "$side" "${args[@]}" > "$run/$side.log" 2>&1 || { tail -65 "$run/$side.log"; exit 1; }
    grep 'W7_KNOT_' "$run/$side.log"
done
