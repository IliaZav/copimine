#!/usr/bin/env bash
set -euo pipefail
D="$(cd "$(dirname "$0")" && pwd)"
BASE="$(realpath "${1:?Usage: build.sh exact-0144.jar runtime out.jar}")"
R="$(realpath "${2:?Missing prepared official runtime}")"
OUT="$(realpath -m "${3:?Missing output}")"
printf '%s  %s\n' 5a229a6389caa8c061a0c796153c14259ed07425619ccfb951228c2afddf28d4 "$BASE" | sha256sum --check
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
CP="$(cat "$R/compile.cp")"
find "$R/libraries/fabric" -name 'fabric-loader*.jar' -print | sort > "$W/loader.paths"
mapfile -t loaders < "$W/loader.paths"
(( ${#loaders[@]} == 1 ))
unzip -p "${loaders[0]}" META-INF/jars/mixinextras-fabric-0.5.5.jar > "$W/mixinextras-0.5.5.jar"
mapfile -t server_sources < <(find "$D/server/src" -type f -name '*.java' -print | sort)
python3 "$D/server/tests/test-seam.py" "$R/jdk/bin/javap" "$BASE"
mkdir "$W/server-classes"
"$R/jdk/bin/javac" -J-XX:ActiveProcessorCount=2 --release 25 -proc:none -cp "$BASE:$W/mixinextras-0.5.5.jar:$CP" -d "$W/server-classes" "${server_sources[@]}" "$D/server/tests/SealCollapseScheduleTest.java" "$D/server/tests/SealPresentationRoofTest.java"
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$W/server-classes:$BASE:$CP" SealCollapseScheduleTest
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$W/server-classes:$BASE:$CP" me.copimine.fabric.event.SealPresentationRoofTest
COPIMINE_ARENA_CLASSES="$W/server-classes" python3 "$D/server/overlay.py" "$BASE" "$W/server.jar"
bash "$D/client/build-visual.sh" "$BASE" "$R" "$W/client.jar"
read -r server_sha _ < <(sha256sum "$W/server.jar")
read -r client_sha _ < <(sha256sum "$W/client.jar")
python3 "$D/compose.py" "$BASE" "$W/server.jar" "$W/client.jar" "$OUT" --server-sha "$server_sha" --client-sha "$client_sha"
