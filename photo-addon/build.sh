#!/usr/bin/env bash
# Build outside the Minecraft server directory with the actual 26.4 libraries.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
runtime=$(realpath "${1:?Pass a Fabric 26.4 runtime directory}")
out=$(realpath -m "${2:-$here/build/CopiMine-Photo-Maps-0.2.0.jar}")
mkdir -p "$(dirname "$out")"
work=$(mktemp -d)
cd "$work"
mkdir classes
cp="$runtime/mods/CopiMine.jar:$runtime/versions/26.4/server-26.4.jar:$runtime/.fabric/processedMods/*:$(find "$runtime/libraries" -name '*.jar' -printf '%p:')"
mapfile -t sources < <(find "$here/src" -name '*.java' -print | sort)
javac --release 25 -proc:none -g:none -encoding UTF-8 -cp "$cp" -d classes "${sources[@]}"
jar --create --no-manifest --date=2026-12-19T00:00:00Z --file candidate.jar -C classes . -C "$here" fabric.mod.json
javac --release 25 -proc:none -encoding UTF-8 -cp "classes:$cp" -d classes "$here"/tests/*.java
java -ea -cp "classes:$cp" me.copimine.photomap.PrintPlanTest
java -ea -cp "classes:$cp" me.copimine.photomap.BundleTest
install -m 644 candidate.jar "$out"
sha256sum "$out"
