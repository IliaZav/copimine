#!/usr/bin/env bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
base=$(realpath "${1:?exact 0.14.6 jar}")
runtime=$(realpath "${2:?pinned Minecraft 26.4 Java SDK + compile.cp directory}")
out=$(realpath -m "${3:?output jar path}")
expected=54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309
printf '%s  %s\n' "$expected" "$base" | sha256sum --check
[[ ! -e "$out" ]] || { echo 'Output already exists' >&2; exit 1; }
work=$(mktemp -d "${TMPDIR:-/tmp}/copimine-guardian-build.XXXXXXXX");trap 'rm -rf "$work"' EXIT
mkdir -p "$work/body" "$work/body-tests" "$work/roof"
cp -r "$src/early" "$src/composer" "$work/"
cp=$(cat "$runtime/compile.cp")
javac="$runtime/jdk/bin/javac"; java="$runtime/jdk/bin/java"
mapfile -t body < <(find "$src/body/src" -name '*.java' -print | LC_ALL=C sort)
"$javac" -J-XX:ActiveProcessorCount=2 -proc:none -g:none --release 25 -cp "$cp:$base:$runtime/client.jar" -d "$work/body" "${body[@]}"
"$javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -cp "$work/body:$cp:$base" -d "$work/body-tests" "$src/body/tests/SealBodySweepContract.java"
"$java" -cp "$work/body-tests:$work/body:$cp:$base" SealBodySweepContract
python3 "$work/composer/class_overlay.py" "$base" "$work/body" "$work/body.layer.jar"
bash "$src/scene/build.sh" "$base" "$runtime" "$work/scene.layer.jar"
"$javac" -J-XX:ActiveProcessorCount=2 -proc:none --release 25 -cp "$base:$cp" -d "$work/roof" "$src/roof/src/SealDirectorRoofSweepMixin.java"
python3 "$src/roof/overlay.py" "$base" "$work/roof/me/copimine/fabric/event/mixin/SealDirectorRoofSweepMixin.class" "$src/roof/copimine.seal-collapse.server.mixins.json" "$work/roof.layer.jar"
COPIMINE_RUNTIME_DIR="$runtime" bash "$work/early/build.sh" "$base"
python3 "$work/composer/make-plan.py" "$base" "$work/body.layer.jar" "$work/scene.layer.jar" "$work/roof.layer.jar" "$work/early/CopiMine-0.14.6-early-guardian-0147-test.jar" > "$work/composer/plan.json"
python3 "$work/composer/compose.py" --config "$work/composer/plan.json" --output "$out"
