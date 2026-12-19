#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")"&&pwd)"
r="$(realpath "$1")"
j="$(realpath "$2")"
pin="${EXPECTED_SHA256:?Pass the exact game JAR digest}"
printf '%s  %s\n' "$pin" "$j" | sha256sum --check
d="$(mktemp -d "$f/run.XXXXXXXX")"
mkdir -p "$d/classes" "$d/server/mods"
echo "ELECTION_OFFLINE_LOOPBACK $d"
cp="$j:$(find "$r/libraries" -name '*.jar' -printf '%p:'|sed 's/:$//')"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$cp" -d "$d/classes" "$f/ElectionOfflineFixture.java"
"$r/jdk/bin/jar" cf "$d/server/mods/election-fixture.jar" -C "$d/classes" . -C "$f" fabric.mod.json
cp "$j" "$d/server/mods/CopiMine.jar"
printf '%s  %s\n' "$pin" "$d/server/mods/CopiMine.jar" | sha256sum --check
cd "$d/server"
printf 'eula=true\n' >eula.txt
port="$(python3 - <<'PY'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0))
    print(s.getsockname()[1])
PY
)"
cat >server.properties <<PROPS
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=election-offline-disposable
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
PROPS
game="$r/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
runtimecp="$(find "$r/libraries/fabric" "$r/libraries/mojang" -name '*.jar' -printf '%p:'|sed 's/:$//')"
run(){
  local log=$1;shift
  env -u COPIMINE_WEBHOOK_URL -u COPIMINE_WEBHOOK_SECRET -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN -u COPIMINE_ECONOMY_TOKEN -u COPIMINE_ALCHEMY_TOKEN -u COPIMINE_SITE_BRIDGE_TOKEN \
    COPIMINE_FEED_PORT=0 timeout 135 "$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
    -Xms256m -Xmx1000m -Dcopimine.test.electionOffline=true "$@" \
    "-Dfabric.gameJarPath=$game" -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"$d/$log" 2>&1 || { tail -60 "$d/$log";return 1; }
  grep -E 'ELECTION_OFFLINE_(PREPARED|REVIEW_(PASS|FAIL))' "$d/$log" || tail -35 "$d/$log"
}
if [[ -n ${BASELINE_FIXTURE_STATE:-} ]]; then
  copy="$(realpath "$BASELINE_FIXTURE_STATE")"
  case "$copy" in
    "$f"/run.*/server/config/copimine/election.properties) ;;
    *) echo "Only a prior synthetic fixture state is accepted" >&2; exit 64 ;;
  esac
  [[ -f "$copy" ]]
  mkdir -p config/copimine
  cp "$copy" config/copimine/election.properties
  test "$(sha256sum "$copy"|cut -d' ' -f1)" = "$(sha256sum config/copimine/election.properties|cut -d' ' -f1)"
  echo 'ELECTION_OFFLINE_LEGACY_STATE_COPIED_EXACT'
else
  run first.log
  grep -qF ELECTION_OFFLINE_PREPARED "$d/first.log"
fi
run restart.log -Dcopimine.test.electionOffline.reload=true
grep -qF ELECTION_OFFLINE_REVIEW_PASS "$d/restart.log"
