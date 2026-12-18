#!/usr/bin/env bash
set -euo pipefail

src=$(cd "$(dirname "$0")" && pwd)
release=$(cd "$src/../../../build/fabric-26.4" && pwd)
mode=${1:-combat}
opt_extra=()
case "$mode" in
    combat) opt=copimine.test.runtime; marker=COPIMINE_COMBAT_FIXTURE ;;
    siege) opt=copimine.test.siege; marker=COPIMINE_SIEGE_TERRAIN ;;
    siege-visuals) opt=copimine.test.siege; marker=COPIMINE_SIEGE_VISUAL_PACKETS; opt_extra+=(-Dcopimine.test.siege.visuals=true) ;;
    siege-stairs) opt=copimine.test.siege; marker=COPIMINE_SIEGE_STAIRS; opt_extra+=(-Dcopimine.test.siege.stairs=true) ;;
    siege-artillery) opt=copimine.test.siege; marker=COPIMINE_SIEGE_ARTILLERY; opt_extra+=(-Dcopimine.test.siege.artillery=true) ;;
    siege-cannon) opt=copimine.test.siege; marker=COPIMINE_SIEGE_CANNON; opt_extra+=(-Dcopimine.test.siege.artillery=true -Dcopimine.test.siege.cannon=true) ;;
    waves) opt=copimine.test.waves; marker=COPIMINE_WAVES_FIXTURE ;;
    party-wipe) opt=copimine.test.partyWipe; marker=COPIMINE_PARTY_WIPE ;;
    late-guardian) opt=copimine.test.lateGuardian; marker=COPIMINE_LATE_GUARDIAN ;;
    continuous) opt=copimine.test.continuous; marker=COPIMINE_CONTINUOUS ;;
    *) echo "Fixture must be combat, siege, siege-stairs, siege-artillery, siege-cannon, siege-visuals, waves, party-wipe, late-guardian or continuous" >&2; exit 2 ;;
esac
# Wall-clock watchdog, independent of the test's own event-tick budget.
limit=${COPIMINE_FIXTURE_TIMEOUT:-200}
if [[ "$mode" == continuous && -z "${COPIMINE_FIXTURE_TIMEOUT:-}" ]]; then limit=720; fi
if ! [[ "$limit" =~ ^[0-9]{2,4}$ ]] || ((10#$limit<20 || 10#$limit>1200)); then
    echo "COPIMINE_FIXTURE_TIMEOUT must be 20..1200 seconds" >&2; exit 2
fi
out=$(mktemp -d "${TMPDIR:-/tmp}/copimine-$mode.XXXXXX")
echo "Fixture log: $out/runtime.log"

port=$(python3 - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PY
)

sha256sum "$release/CopiMine-26.4-preview.jar"
bash "$src/build-fixture.sh" "$out" "$mode"
mkdir -p "$out/server/mods"
cp "$release/CopiMine-26.4-preview.jar" "$out/copimine-$mode-fixture.jar" "$out/server/mods/"
ln -s "$release/libraries" "$out/server/libraries"
ln -s "$release/server.jar" "$out/server/server.jar"
cp "$release/fabric-server-launch.jar" "$out/server/"

cd "$out/server"
printf 'eula=true\n' > eula.txt
cat > server.properties <<PROPERTIES
online-mode=true
enforce-secure-profile=true
server-ip=127.0.0.1
server-port=$port
enable-status=false
pause-when-empty-seconds=0
level-name=fixture-flat
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
PROPERTIES
cap=${COPIMINE_FIXTURE_HEAP_MB:-1200}
[[ "$cap" =~ ^[0-9]{3,4}$ ]] && ((10#$cap>=512&&10#$cap<=1500)) || exit 2
siege_stages=${2:-2}
if [[ "$mode" == siege-visuals ]]; then siege_stages=7; fi
launch() {
    COPIMINE_FEED_PORT=0 timeout "$limit" java "-D$opt=true" "${opt_extra[@]}" "-Dcopimine.test.siege.stages=$siege_stages" -Xms224m "-Xmx${cap}m" \
        -jar fabric-server-launch.jar nogui > "$1" 2>&1 || { tail -80 "$1"; return 1; }
}
if [[ "$mode" == late-guardian ]]; then
    launch "$out/first-boot.log"
    if ! grep -q "$marker RESTART" "$out/first-boot.log"; then tail -80 "$out/first-boot.log"; exit 1; fi
    grep "$marker" "$out/first-boot.log"
fi
launch "$out/runtime.log"
if ! grep -q "$marker PASS" "$out/runtime.log"; then
    tail -80 "$out/runtime.log"
    exit 1
fi
grep "$marker" "$out/runtime.log"
