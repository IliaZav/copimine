#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rt="$(realpath ../runtime)"
./build.sh --jar
mkdir -p tests-output
cp="output:$rt/release.jar:$rt/client.jar:$(cat "$rt/compile.cp")"
"$rt/jdk/bin/javac" -proc:none -cp "$cp" -d tests-output $(find tests -name '*.java' | sort)
j="$rt/jdk/bin/java"; cp="tests-output:$cp"
if "$j" -cp "$cp" me.copimine.fabric.event.FrontContract stock > stock-red.log 2>&1; then
    echo "Expected stock direct FRONT rectangle to fail" >&2
    exit 12
fi
grep -F 'FRONT damages beyond previously signed warning' stock-red.log
"$j" -cp "$cp" me.copimine.fabric.event.FrontContract
"$j" -cp "$cp" me.copimine.client.WarningMeshContract
