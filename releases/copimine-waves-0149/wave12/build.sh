#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime SDK directory}")
base=$(realpath "${2:-$r/release.jar}");out=$(realpath -m "${3:-$d/waves12-overlay.jar}")
echo "8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df  $base"|sha256sum -c
w=$(mktemp -d "$d/compile.XXXXXXXX");trap 'rm -rf "$w"' EXIT
cp="$base:$r/client.jar:$(cat "$r/compile.cp")"
mkdir -p "$w/classes" "$w/tests"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -encoding UTF-8 -cp "$cp" -d "$w/classes" $(find "$d/src" -name '*.java' -print | sort)
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -encoding UTF-8 -cp "$w/classes:$cp" -d "$w/tests" "$d/tests/"*.java
if "$r/jdk/bin/java" -cp "$w/tests:$cp" ChargeChannelRegression >"$w/baseline.log" 2>&1; then
  echo 'baseline unexpectedly passed' >&2; exit 1
fi
grep -F 'duplicate START discarded accepted centering time' "$w/baseline.log"
"$r/jdk/bin/java" -cp "$w/tests:$w/classes:$cp" ChargeChannelRegression
"$r/jdk/bin/java" -cp "$w/tests:$w/classes:$cp" me.copimine.client.EarlyWaveMeshContract
python3 "$d/overlay.py" "$base" "$w/classes" "$d/resources" "$out"
