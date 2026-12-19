#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"
cfg="$(printenv COPIMINE_RUNTIME_DIR || true)"
if [ -z "$cfg" ]; then cfg="$f/../../runtime"; fi
r="$(cd "$cfg" && pwd)"
if [ "$#" -gt 0 ]; then release="$(realpath "$1")"; else release="$r/release.jar"; fi
[ -f "$release" ]
mode=forms
if [ "$#" -ge 2 ]; then mode="$2"; fi
case "$mode" in
  forms) fixture=GuardianFourFormsReplay; src="$f/$fixture.java"; opt=copimine.test.guardianFourForms; expect=GUARDIAN_FOUR_NATIVE_PASS ;;
  ring) fixture=SealRingContactFixture; src="$f/ring/$fixture.java"; opt=copimine.test.sealBattleTempo; expect=COPIMINE_SEAL_RING_NATIVE_PASS ;;
  beam) fixture=SealBeamWorldEndFixture; src="$f/beam/$fixture.java"; opt=copimine.test.sealBattleTempo; expect=COPIMINE_SEAL_BEAM_NATIVE_PASS ;;
  bait) fixture=SealBeamDepartingBaitFixture; src="$f/beam/$fixture.java"; opt=copimine.test.sealBattleTempo; expect=COPIMINE_SEAL_BEAM_BAIT_NATIVE_PASS ;;
  grab) fixture=SealGrabThrowFixture; src="$f/grab/$fixture.java"; opt=copimine.test.sealBattleTempo; expect=COPIMINE_SEAL_GRAB_NATIVE_PASS ;;
  tempo) fixture=SealBattleTempoFixture; src="$f/tempo/$fixture.java"; opt=copimine.test.sealBattleTempo; expect='COPIMINE_SEAL_BATTLE_TEMPO PASS' ;;
  *) printf 'Use forms, ring, beam, bait, grab, or tempo\n' >&2; exit 2 ;;
esac
w="$(mktemp -d "$f/run.XXXXXXXX")"
mkdir -p "$w/classes" "$w/server/mods"
printf 'Practice fixture directory: %s\n' "$w"
sha256sum "$release"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:' | sed 's/:$//')"
apicp="$(find "$r/libraries/compile-api" -name '*.jar' -printf '%p:' | sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$runtimecp:$apicp:$release" -d "$w/classes" "$src"
sed "s/GuardianFourFormsReplay/$fixture/g" "$f/fabric.mod.json" > "$w/fabric.mod.json"
"$r/jdk/bin/jar" cf "$w/server/mods/copimine-guardian-fixture.jar" -C "$w/classes" . -C "$w" fabric.mod.json
cp "$release" "$w/server/mods/copimine.jar"
port=$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(("127.0.0.1",0)); print(s.getsockname()[1])
PY
)
cd "$w/server"
printf 'eula=true\n' > eula.txt
cat > server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=guardian-practice
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
PROPERTIES
serverjar="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
[[ -s "$serverjar" ]]
COPIMINE_FEED_PORT=0 timeout 145 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
  -Xms256m -Xmx1250m "-D$opt=true" "-Dfabric.gameJarPath=$serverjar" \
  -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$w/runtime.log" 2>&1 || { tail -100 "$w/runtime.log"; exit 1; }
if ! grep -q "$expect" "$w/runtime.log"; then tail -85 "$w/runtime.log"; exit 1; fi
grep -E 'GUARDIAN_(NATIVE|FOUR_NATIVE_PASS)|COPIMINE_SEAL_(RING|BEAM|GRAB)_NATIVE|COPIMINE_SEAL_(BEAM_BAIT_NATIVE|BATTLE_TEMPO)' "$w/runtime.log"
