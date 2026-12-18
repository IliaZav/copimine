#!/usr/bin/env bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
release=$(cd "$src/../../../../build/fabric-26.4" && pwd)
artifact=${1:-$release/CopiMine-26.4-preview.jar}
artifact=$(realpath "$artifact")
out=$(mktemp -d "${TMPDIR:-/tmp}/copimine-flight.XXXXXX")
echo "Flight fixture: $out"
sha256sum "$artifact"
mkdir -p "$out/deps" "$out/classes" "$out/server/mods"
cd "$out/deps"
jar xf "$release/server.jar"
jar xf "$release/fabric-api-0.169.4+26.4.jar"
deps=$(find META-INF "$release/libraries" -name '*.jar' -printf '%p:')
javac -proc:none -cp "$deps$artifact" -d "$out/classes" "$src/FlightFixture.java"
jar cf "$out/server/mods/test-only.jar" -C "$out/classes" . -C "$src" fabric.mod.json
cp "$artifact" "$out/server/mods/CopiMine.jar"
for name in server.jar fabric-server-launch.jar libraries; do ln -s "$release/$name" "$out/server/$name"; done
cd "$out/server"
printf 'eula=true\n' >eula.txt
port=$(python3 - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PY
)
cat >server.properties <<PROPERTIES
online-mode=true
enforce-secure-profile=true
server-ip=127.0.0.1
server-port=$port
enable-status=false
level-name=flight-flat
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
PROPERTIES
for phase in capture reload; do
    COPIMINE_FEED_PORT=0 timeout 100 java -Dcopimine.test.flight=true "-Dcopimine.test.flight.mode=$phase" \
      -Xmx1500m -jar fabric-server-launch.jar nogui > "$out/$phase.log" 2>&1
    grep -q 'COPIMINE_FLIGHT_FIXTURE DONE' "$out/$phase.log" || { tail -70 "$out/$phase.log"; exit 1; }
    grep 'COPIMINE_FLIGHT_' "$out/$phase.log"
    if [[ "$phase" == capture ]]; then
        for saved in fixture-capture-*.dat; do
            cp "$saved" "flight-flat/players/data/${saved#fixture-capture-}"
        done
    fi
done
