#!/usr/bin/env bash
set -euo pipefail
D=$(cd "$(dirname "$0")"&&pwd); J=$(realpath "$1"); R=$(realpath "$2"); expected=${3:?exact CopiMine SHA required}
echo "$expected  $J"|sha256sum --check
W=$(mktemp -d "$D/capture.XXXXXXXX"); mkdir -p "$W"/{classes,mods,tmp};chmod 700 "$W"/tmp
cp "$J" "$W/mods/CopiMine.jar"; echo "$expected  $W/mods/CopiMine.jar"|sha256sum --check
cat > "$W/options.txt" <<'OPTIONS'
lang:ru_ru
tutorialStep:none
gamma:0.22
guiScale:3
renderDistance:5
simulationDistance:5
showSubtitles:false
advancedItemTooltips:false
fullscreen:false
pauseOnLostFocus:false
enableVsync:false
maxFps:30
OPTIONS
CP="$R/client.jar:$(find "$R/libraries/fabric" "$R/libraries/client" -name '*.jar' | paste -sd:)"
A=$(find "$R/libraries/compile-api" -name '*.jar' | paste -sd:)
"$R/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$J:$CP:$A" -d "$W/classes" "$D/ArRendererCapture.java"
"$R/jdk/bin/jar" cf "$W/mods/ar-capture-fixture.jar" -C "$W/classes" . -C "$D" fabric.mod.json
cd "$W"
export SDL_VIDEODRIVER=offscreen SDL_VIDEO_DRIVER=offscreen SDL_AUDIODRIVER=dummy SDL_AUDIO_DRIVER=dummy LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=1 ALSOFT_DRIVERS=null XDG_RUNTIME_DIR="$W/tmp"
echo "AR native inventory render in $W"
timeout 520 "$R/jdk/bin/java" --enable-native-access=ALL-UNNAMED -Xmx1400m -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Djava.io.tmpdir="$W/tmp" -Djava.library.path="$R/native" -Djava.net.preferIPv4Stack=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dcopimine.ar.appearance.capture=true -cp "$CP" net.fabricmc.loader.impl.launch.knot.KnotClient --username ARCaptureQA --uuid 319b124c-2aa7-46e7-9e03-151330ff2b0d --accessToken 0 --version 26.4 --gameDir "$W" --assetsDir "$R/assets" --assetIndex 36 --versionType release --width 1152 --height 768 >"$W/native.log" 2>&1 || { tail -80 "$W/native.log"; exit 1; }
grep -E 'NATIVE_AR_RENDER_PNG|NATIVE_AR_RENDER_CAPTURE_PASS' "$W/native.log"
! grep -Eq 'Game crashed|Mixin apply.*failed|InjectionError' "$W/native.log"
test "$(find screenshots -maxdepth 1 -type f -name '*.png' | wc -l)" = 2
grep -q 'NATIVE_AR_RENDER_CAPTURE_PASS' "$W/native.log"
