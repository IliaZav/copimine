#!/usr/bin/env bash
set -euo pipefail
w=$(cd "$(dirname "$0")"&&pwd)
r=${COPIMINE_RUNTIME_DIR:-$(cd "$w/../../waves-0149/runtime"&&pwd)}
j=$(realpath "${1:-$r/release.jar}")
o="$w/artifacts/compiled"
mkdir -p "$o"
cp="$j:$(cat "$r/compile.cp")"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -g:none -proc:none -encoding UTF-8 -cp "$cp" -d "$o" $(find "$w/src" "$w/tests" -name '*.java' -print | sort)
"$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$o:$cp" me.copimine.fabric.election.LedgerTest
