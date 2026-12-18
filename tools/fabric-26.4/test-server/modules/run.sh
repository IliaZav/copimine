#!/usr/bin/env bash
set -euo pipefail

src=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$src/../../../.." && pwd)
release=${COPIMINE_BUILD_DIR:-$repo/build/fabric-26.4}
release=$(cd "$release" && pwd)
candidate="$release/CopiMine-26.4-preview.jar"
expected=${EXPECTED_SHA256:-b31f2fbd4518bbe58245223507aed4f060f8eb60adb7a2ccf8ccb5a26330cd9b}
[[ $expected =~ ^[a-f0-9]{64}$ ]]
printf '%s  %s\n' "$expected" "$candidate" | sha256sum --check
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}
"${java_bin}java" -version 2>&1 | grep -E ' version "25([."+-])'
qa=${COPIMINE_QA_DIR:-$repo/../qa-evidence}
mkdir -p "$qa"
export TMPDIR=$(cd "$qa" && pwd)
out=$(mktemp -d "$TMPDIR/copimine-modules.XXXXXX")
printf 'Evidence: %s\n' "$out"

mkdir -p "$out/dependencies" "$out/classes" "$out/server/mods"
(
  cd "$out/dependencies"
  "${java_bin}jar" xf "$release/server.jar"
  "${java_bin}jar" xf "$release/fabric-api-0.169.4+26.4.jar"
  cp=$(find META-INF "$release/libraries" -name '*.jar' -printf '%p:')
  "${java_bin}javac" -proc:none -cp "$cp$candidate" -d "$out/classes" "$src/ModulesFixture.java"
)
"${java_bin}jar" cf "$out/server/mods/modules-fixture.jar" -C "$out/classes" . -C "$src" fabric.mod.json
cp "$candidate" "$out/server/mods/CopiMine.jar"
printf '%s  %s\n' "$expected" "$out/server/mods/CopiMine.jar" | sha256sum --check

cd "$out/server"
ln -s "$release/libraries" libraries
ln -s "$release/server.jar" server.jar
cp "$release/fabric-server-launch.jar" .
printf 'eula=true\n' > eula.txt
port=$(python3 -B - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PY
)
cat > server.properties <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
enforce-secure-profile=true
enable-status=false
enable-rcon=false
level-name=modules-qa
level-type=minecraft:flat
generate-structures=false
view-distance=4
simulation-distance=4
PROPERTIES

if [[ ${MODERN_SERVICE_MENUS:-false} == true ]]; then
  # Synthetic cookbook for local QA only. Never read or package the private production formulas.
  mkdir -p config/copimine
  python3 -B - <<'PYCOOK' > config/copimine/alchemy.json
from itertools import combinations
import json
names = "borshevik chups drun feta girion kola sbp sos ashveil soulfire voidtear".split()
materials = "stick sand cobblestone dirt gravel wheat paper string leather coal charcoal flint".split()
print(json.dumps({"revision":1,"recipes":{
    name:{"ingredients":list(selected),"seconds":60,"yieldLimit":3,"nether":name in names[-3:],"enabled":True}
    for name,selected in zip(names,combinations(materials,3))}}))
PYCOOK
fi

run() {
  local mode=$1
  shift
  if ! env -u COPIMINE_WEBHOOK_URL -u COPIMINE_WEBHOOK_SECRET \
      -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN \
      -u COPIMINE_ECONOMY_TOKEN -u COPIMINE_ALCHEMY_TOKEN \
      COPIMINE_FEED_PORT=0 timeout 100s "${java_bin}java" \
      "-Djava.io.tmpdir=$TMPDIR" -Dcopimine.test.modules=true "-Dfixture.modernServiceMenus=${MODERN_SERVICE_MENUS:-false}" "$@" \
      -Xms384m -Xmx1000m -jar fabric-server-launch.jar nogui > "$out/$mode.log" 2>&1; then
    tail -60 "$out/$mode.log" >&2
    return 1
  fi
  if grep -Fq 'COPIMINE_MODULES_FIXTURE FAIL' "$out/$mode.log"; then
    tail -60 "$out/$mode.log" >&2
    return 1
  fi
}
run run
grep -F 'COPIMINE_ELECTION_USER_FIXTURE PASS' "$out/run.log"
grep -F 'COPIMINE_DUNGEON_USER_FIXTURE PASS' "$out/run.log"
if [[ ${MODERN_SERVICE_MENUS:-false} == true ]]; then
  grep -F 'COPIMINE_NATIVE_ADMIN_UI PASS' "$out/run.log"
  grep -F 'COPIMINE_NATIVE_ALCHEMY_UI PASS' "$out/run.log"
fi
run reload -Dcopimine.test.modules.reload=true
grep -F 'COPIMINE_MODULES_RELOAD PASS' "$out/reload.log"
