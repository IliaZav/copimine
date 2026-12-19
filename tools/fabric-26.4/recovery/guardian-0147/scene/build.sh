#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd)
base=$(realpath "${1:?exact 0.14.6 jar}")
runtime=$(realpath "${2:?pinned Minecraft 26.4 SDK directory}")
out=$(realpath -m "${3:?output jar path}")
expected=${4:-54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309}
printf '%s  %s\n' "$expected" "$base" | sha256sum --check
work=$(mktemp -d "${TMPDIR:-/tmp}/copimine-phase-iv.XXXXXXXX");trap 'rm -rf "$work"' EXIT
cp="$runtime/client.jar:$base:$(cat "$runtime/compile.cp")"
"$runtime/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -encoding UTF-8 -cp "$cp" -d "$work" "$here"/src/Seal{ArenaRevealRenderer,ArenaRevealMesh,CeilingRift,CollapseDebrisLease,VictoryMesh}.java
"$runtime/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -encoding UTF-8 -cp "$work:$cp" -d "$work" "$here"/tests/*.java
for c in DirectorPolishContract CollapseDebrisLeaseContract;do "$runtime/jdk/bin/java" -cp "$work:$cp" "me.copimine.client.$c";done
python3 "$here/overlay.py" "$base" "$work" "$out"
