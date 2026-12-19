#!/usr/bin/env bash
set -euo pipefail
src=$(cd "$(dirname "$0")"&&pwd)
base=$(realpath "${1:?exact 0.14.7 base JAR}")
r=$(realpath "${2:?Minecraft 26.4 SDK with JDK 25.0.1, client.jar and compile.cp}")
out=$(realpath -m "${3:?output jar}")
printf '%s  %s\n' f60af84c4573a679472269482a5311e5b4151f9f55a97102d764611857df9851 "$base" | sha256sum --check
work=$(mktemp -d "${TMPDIR:-/tmp}/copimine-platform-build.XXXXXXXX");trap 'rm -rf "$work"' EXIT
mkdir -p "$work/normal" "$work/stripped"
mapfile -t sources < <(find "$src/runtime" -name '*.java' -print | LC_ALL=C sort)
cp="$base:$r/client.jar:$(cat "$r/compile.cp")"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -encoding UTF-8 -cp "$cp" -d "$work/normal" "${sources[@]}"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -encoding UTF-8 -g:none -cp "$cp" -d "$work/stripped" "${sources[@]}"
python3 "$src/pack.py" "$base" "$out" "$work/normal" "$work/stripped"
