#!/usr/bin/env bash
set -euo pipefail
w=$(cd "$(dirname "$0")"&&pwd)
r=${COPIMINE_RUNTIME_DIR:-$(cd "$w/../runtime"&&pwd)}
j=$(realpath "${1:-$r/release.jar}")
o=$(realpath -m "${2:-$w/wave5-candidate.jar}")
mkdir -p "$w/build/classes" "$w/build/test"
cp="$j:$r/client.jar:$(cat "$r/compile.cp")"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -g:none -encoding UTF-8 -cp "$cp" -d "$w/build/classes" $(find "$w/source" -name '*.java' -print | sort)
python3 "$w/overlay.py" "$j" "$w/build/classes" "$o" | tee "$w/build/manifest.json"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -encoding UTF-8 -cp "$w/build/classes:$cp" -d "$w/build/test" "$w/tests/WaveFiveGeometryContract.java"
if "$r/jdk/bin/java" -cp "$w/build/test:$j" me.copimine.client.WaveFiveGeometryContract >"$w/build/geometry-original.log" 2>&1; then
    echo 'expected RED on the verified original mesh' >&2; exit 1
fi
grep -q 'UNSIGNALLED_NEAR_BANK' "$w/build/geometry-original.log"
"$r/jdk/bin/java" -cp "$w/build/test:$o" me.copimine.client.WaveFiveGeometryContract | tee "$w/build/geometry-candidate.log"
