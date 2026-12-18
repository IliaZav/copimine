#!/usr/bin/env bash
set -euo pipefail
source_dir=$(cd "$(dirname "$0")" && pwd)
release=$(cd "$source_dir/../../../../build/fabric-26.4" && pwd)
out=$(mktemp -d "${TMPDIR:-/tmp}/copimine-guardian-opening.XXXXXX")
echo "Fixture log: $out/runtime.log"
mkdir -p "$out/dependencies" "$out/classes" "$out/server/mods"
cd "$out/dependencies"
jar xf "$release/server.jar"
jar xf "$release/fabric-api-0.169.4+26.4.jar"
cp=$(find META-INF "$release/libraries" -name '*.jar' -printf '%p:')
javac -proc:none -cp "$cp$release/CopiMine-26.4-preview.jar" -d "$out/classes" "$source_dir/GuardianOpeningFixture.java"
jar cf "$out/server/mods/copimine-guardian-opening-fixture.jar" -C "$out/classes" . -C "$source_dir" fabric.mod.json
sha256sum "$release/CopiMine-26.4-preview.jar"
cp "$release/CopiMine-26.4-preview.jar" "$out/server/mods/"
ln -s "$release/libraries" "$out/server/libraries"
ln -s "$release/server.jar" "$out/server/server.jar"
cp "$release/fabric-server-launch.jar" "$out/server/"
port=$(python3 - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(('127.0.0.1',0)); print(sock.getsockname()[1])
PY
)
cd "$out/server"
printf 'eula=true\n' > eula.txt
cat > server.properties <<PROPS
online-mode=true
enforce-secure-profile=true
server-ip=127.0.0.1
server-port=$port
enable-status=false
level-name=fixture-flat
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
PROPS
if ! COPIMINE_FEED_PORT=0 timeout 240 java -Dcopimine.test.guardianOpening=true -Xms384m -Xmx1200m -jar fabric-server-launch.jar nogui > "$out/runtime.log" 2>&1 ||
    ! grep -q '^.*COPIMINE_GUARDIAN_OPENING PASS' "$out/runtime.log"; then
    tail -90 "$out/runtime.log";exit 1
fi
grep COPIMINE_GUARDIAN_OPENING "$out/runtime.log"
