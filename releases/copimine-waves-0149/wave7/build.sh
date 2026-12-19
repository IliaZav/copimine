#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rt="$(cd ../runtime && pwd)"
mkdir -p deps output
unzip -p "$rt/libraries/fabric/fabric-loader-0.20.1.jar" META-INF/jars/mixinextras-fabric-0.5.5.jar > deps/mixinextras.jar
cp="$rt/release.jar:$rt/client.jar:deps/mixinextras.jar:$(cat "$rt/compile.cp")"
"$rt/jdk/bin/javac" -proc:none -cp "$cp" -d output $(find src -name '*.java' | sort)
if [[ ${1:-} == --jar ]]; then python3 compose.py "$rt/release.jar" wave-seven-only.jar; fi
