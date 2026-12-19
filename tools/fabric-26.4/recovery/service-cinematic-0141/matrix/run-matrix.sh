#!/usr/bin/env bash
set -euo pipefail
D=$(cd "$(dirname "$0")"&&pwd); M=$(realpath "$1"); J=$(realpath "$2"); RT=$(realpath "$3")
echo "${EXPECTED_SHA256:?Pass the exact game JAR digest}  $J" | sha256sum --check
RUN=$(mktemp -d "$D/run.XXXXXXXX"); mkdir -p "$RUN"/{classes,mods,tmp}
chmod 0700 "$RUN/tmp"
sed 's/^tutorialStep:.*/tutorialStep:none/' "$M/game/options.txt" >"$RUN/options.txt"
grep -qx 'tutorialStep:none' "$RUN/options.txt"
cp "$J" "$RUN/mods/CopiMine.jar"
echo "$EXPECTED_SHA256  $RUN/mods/CopiMine.jar" | sha256sum --check
CP=$(cat "$M/work/classpath")
A=$(find "$RT/libraries/compile-api" -name "*.jar" -printf '%p:'|sed 's/:$//')
K="$M/deps/jdk/bin"
"$K/javac" --release 25 -proc:none -encoding UTF-8 -cp "$J:$CP:$A" -d "$RUN/classes" "$D/capture/ExactMenuMatrix.java"
"$K/jar" cf "$RUN/mods/capture-fixture.jar" -C "$RUN/classes" . -C "$D" fabric.mod.json
cd "$RUN"
export SDL_VIDEODRIVER=offscreen SDL_VIDEO_DRIVER=offscreen SDL_AUDIODRIVER=dummy SDL_AUDIO_DRIVER=dummy LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=2 ALSOFT_DRIVERS=null XDG_RUNTIME_DIR="$RUN/tmp"
printf 'Exact GUI matrix in %s\n' "$RUN"
timeout 270 "$K/java" --enable-native-access=ALL-UNNAMED -Xmx1250m -XX:ActiveProcessorCount=4 -Djava.io.tmpdir="$RUN/tmp" -Djava.net.preferIPv4Stack=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dcopimine.capture.exact0141=true -cp "$CP" net.fabricmc.loader.impl.launch.knot.KnotClient --username CapturePlayer --uuid b59ffb2b-4fac-3fca-9fb0-bee1dc01b91d --accessToken 0 --version 26.4 --gameDir "$RUN" --assetsDir "$M/game/assets" --assetIndex 36 --versionType release --width 1280 --height 720 >"$RUN/native.log" 2>&1 || { tail -50 "$RUN/native.log"; exit 1; }
grep -E 'NATIVE_FRAME|COPIMINE_EXACT_MENU_MATRIX_PASS' "$RUN/native.log"
! grep -Eq 'SETUP_ERROR|CAPTURE_ERROR|Game crashed' "$RUN/native.log"
test "$(find screenshots -maxdepth 1 -type f -name '*.png'|wc -l)" = 30
grep -Fq 'COPIMINE_EXACT_MENU_MATRIX_PASS 30' "$RUN/native.log"
