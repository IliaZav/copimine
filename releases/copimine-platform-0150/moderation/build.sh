#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${COPIMINE_RUNTIME_DIR:-$d/../../waves-0149/runtime}")
base=$(realpath "${1:-$r/release.jar}")
out=$(realpath -m "${2:-$d/build/copimine-moderation.jar}")
mkdir -p "$d/build/classes"
"$r/jdk/bin/javac" --release 25 -proc:none -g:none -encoding UTF-8 -cp "$base:$r/client.jar:$(cat "$r/compile.cp")" -d "$d/build/classes" $(find "$d/src" -name '*.java' -print | sort)
python3 "$d/overlay.py" "$base" "$out" "$d/build/classes" "$d/resources"
