#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd)
r=$(realpath "${1:-$here/../runtime}")
b=$(realpath "${2:-$r/release.jar}")
out=$(realpath -m "${3:-$here/siege0149.witness.jar}")
sha=8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df
printf '%s  %s\n' "$sha" "$b" | sha256sum --check
work=$(mktemp -d "${TMPDIR:-/tmp}/copimine-w6-0149.XXXXXXXX");trap 'rm -rf "$work"' EXIT
cp="$b:$r/client.jar:$(cat "$r/compile.cp")"
mapfile -t sources < <(find "$here/src" -name '*.java' -print | LC_ALL=C sort)
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -encoding UTF-8 -cp "$cp" -d "$work/classes" "${sources[@]}"
mkdir -p "$work/transform"
unzip -p "$b" me/copimine/client/SiegeSpellMesh.class >"$work/stock-mesh.class"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -cp "$cp" -d "$work/transform" "$here/tools/SiegeMeshCallPatch.java"
"$r/jdk/bin/java" -cp "$work/transform:$cp" SiegeMeshCallPatch "$work/stock-mesh.class" "$work/classes/me/copimine/client/SiegeSpellMesh.class"
python3 "$here/overlay.py" "$b" "$work/classes" "$out"
python3 "$here/check-stock-mesh.py" "$r/jdk/bin/javap" "$b" "$out"
"$r/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -encoding UTF-8 -cp "$out:$cp" -d "$work/tests" \
  "$here/tests/SiegeTellMeshContract.java" "$here/tests/SiegeTellMeshPreview.java" "$here/reference/tools/fabric-26.4/SiegeSpellReadabilityTest.java"
for test in SiegeTellMeshContract SiegeSpellReadabilityTest;do
  "$r/jdk/bin/java" -cp "$work/tests:$out:$cp" "me.copimine.client.$test"
done
if [[ -n ${COPIMINE_SIEGE_PREVIEW:-} ]]; then
  "$r/jdk/bin/java" -cp "$work/tests:$out:$cp" me.copimine.client.SiegeTellMeshPreview "$COPIMINE_SIEGE_PREVIEW"
fi
