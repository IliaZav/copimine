#!/usr/bin/env bash
set -euo pipefail
D="$(cd "$(dirname "$0")" && pwd)"
BASE="$(realpath "${1:?Usage: build.sh exact-0145.jar runtime out.jar}")"
R="$(realpath "${2:?Missing prepared official runtime}")"
OUT="$(realpath -m "${3:?Missing output}")"
export LANG=C.UTF-8 LC_ALL=C.UTF-8
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
EXPECTED_FINAL=54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309
printf '%s  %s\n' c5f3c7f1685cc016c98f03f8ee87df0c90a953b542afcf633bec72b467e8a663 "$BASE"|sha256sum --check
test ! -e "$OUT" && test ! -L "$OUT"
ln -s "$BASE" "$W/base.jar"
cp "$D/release-plan.json" "$W/layers.json"
CP="$(cat "$R/compile.cp")"
find "$R/libraries/fabric" -name 'fabric-loader*.jar' -print | sort > "$W/loader.paths"
mapfile -t loaders < "$W/loader.paths"
(( ${#loaders[@]} == 1 ))
unzip -p "${loaders[0]}" META-INF/jars/mixinextras-fabric-0.5.5.jar > "$W/mixinextras.jar"
python3 "$D/bank/build.py" "$BASE" "$R" "$W/bank.jar" --manifest "$W/bank-proof.json"
mapfile -t strike < <(find "$D/strike/src" -type f -name '*.java' -print | sort)
mkdir "$W/strike-classes"
python3 "$D/strike/tests/check-seams.py" "$R/jdk/bin/javap" "$BASE"
"$R/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -encoding UTF-8 -cp "$BASE:$W/mixinextras.jar:$CP" -d "$W/strike-classes" "${strike[@]}" "$D/strike/tests/StrikePoseTest.java" "$D/strike/tests/StrikeWireTest.java"
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$W/strike-classes:$BASE:$CP" me.copimine.fabric.StrikePoseTest
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$W/strike-classes:$BASE:$CP" me.copimine.fabric.StrikeWireTest
COPIMINE_LAYER_CLASSES="$W/strike-classes" python3 "$D/strike/overlay.py" "$BASE" "$W/strike.jar"
mapfile -t rig < <(find "$D/client/src" -type f -name '*.java' -print | sort)
mapfile -t rig_tests < <(find "$D/client/tests" -maxdepth 1 -type f -name '*.java' -print | sort)
mkdir "$W/client-classes"
"$R/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -encoding UTF-8 -cp "$W/strike.jar:$R/client.jar:$CP" -d "$W/client-classes" "${rig[@]}" "${rig_tests[@]}"
COPIMINE_LAYER_CLASSES="$W/client-classes" python3 "$D/client/client-overlay.py" "$W/strike.jar" "$W/client.jar"
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$W/client-classes:$W/client.jar:$R/client.jar:$CP" me.copimine.client.ArtistRigContract
python3 "$D/compose.py" --config "$W/layers.json" --output "$W/assembled.jar"
printf '%s  %s\n' "$EXPECTED_FINAL" "$W/assembled.jar"|sha256sum --check
cp --no-clobber "$W/assembled.jar" "$OUT"
printf '%s  %s\n' "$EXPECTED_FINAL" "$OUT"|sha256sum --check
