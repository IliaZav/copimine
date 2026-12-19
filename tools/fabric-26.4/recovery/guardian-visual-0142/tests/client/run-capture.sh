#!/usr/bin/env bash
set -euo pipefail
D=$(cd "$(dirname "$0")"&&pwd); M=$(realpath "$1"); J=$(realpath "$2"); RT=$(realpath "$3")
echo "${EXPECTED_SHA256:?Pass the exact game JAR digest}  $J" | sha256sum --check
RUN=$(mktemp -d "$D/run.XXXXXXXX"); mkdir -p "$RUN"/{classes,mods,tmp}
chmod 0700 "$RUN/tmp"
sed -e 's/^tutorialStep:.*/tutorialStep:none/' -e 's/^gamma:.*/gamma:0.22/' -e 's/^guiScale:.*/guiScale:2/' -e 's/^renderDistance:.*/renderDistance:5/' -e 's/^simulationDistance:.*/simulationDistance:5/' "$M/game/options.txt" >"$RUN/options.txt"
flags=()
if [[ $# -ge 4 ]]; then
  src=$(realpath "$4")
  test "$(basename "$src")" = guardian-hud-capture
  test -s "$src/level.dat" && mkdir -p "$RUN/saves"
  cp -R "$src" "$RUN/saves/guardian-hud-capture"
  rm -f "$RUN/saves/guardian-hud-capture/session.lock"
  flags+=(-Dcopimine.test.reuseGuardianWorld=true)
fi
cp "$J" "$RUN/mods/CopiMine.jar"
echo "$EXPECTED_SHA256  $RUN/mods/CopiMine.jar" | sha256sum --check
CP=$(cat "$M/work/classpath")
A=$(find "$RT/libraries/compile-api" -name "*.jar" -printf '%p:'|sed 's/:$//')
K="$M/deps/jdk/bin"
"$K/javac" --release 25 -proc:none -encoding UTF-8 -cp "$J:$CP:$A" -d "$RUN/classes" "$D/capture/GuardianBarCapture.java"
"$K/jar" cf "$RUN/mods/capture-fixture.jar" -C "$RUN/classes" . -C "$D" fabric.mod.json
cd "$RUN"
export SDL_VIDEODRIVER=offscreen SDL_VIDEO_DRIVER=offscreen SDL_AUDIODRIVER=dummy SDL_AUDIO_DRIVER=dummy LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=2 ALSOFT_DRIVERS=null XDG_RUNTIME_DIR="$RUN/tmp"
echo "Guardian HUD capture in $RUN"
timeout 270 "$K/java" --enable-native-access=ALL-UNNAMED -Xmx1250m -XX:ActiveProcessorCount=4 -Djava.io.tmpdir="$RUN/tmp" -Djava.net.preferIPv4Stack=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dcopimine.test.guardianBarCapture=true "${flags[@]}" -cp "$CP" net.fabricmc.loader.impl.launch.knot.KnotClient --username GuardianBarQA --uuid b59ffb2b-4fac-3fca-9fb0-bee1dc01b91d --accessToken 0 --version 26.4 --gameDir "$RUN" --assetsDir "$M/game/assets" --assetIndex 36 --versionType release --width 854 --height 480 >"$RUN/native.log" 2>&1 || { tail -60 "$RUN/native.log"; exit 1; }
grep -E 'GUARDIAN_HUD_NATIVE_PNG|GUARDIAN_HUD_CAPTURE_PASS' "$RUN/native.log"
! grep -Eq 'Game crashed|Mixin apply.*failed|InjectionError' "$RUN/native.log"
test "$(find screenshots -maxdepth 1 -type f -name '*.png'|wc -l)" = 11
grep -Fq 'GUARDIAN_HUD_CAPTURE_PASS shots=11' "$RUN/native.log"
