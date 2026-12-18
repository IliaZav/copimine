#!/usr/bin/env bash
set -euo pipefail
source_dir=$(cd "$(dirname "$0")" && pwd)
release=$(cd "$source_dir/../../../build/fabric-26.4" && pwd)
: "${1:?pass a fresh empty fixture output directory}"
out=$(realpath "$1")
case "${2:-combat}" in
    combat) fixture="$source_dir/CombatFixture.java"; manifest="$source_dir" ;;
    siege|siege-stairs|siege-artillery|siege-cannon|siege-visuals) fixture="$source_dir/siege-terrain/SiegeTerrainFixture.java"; manifest="$source_dir/siege-terrain" ;;
    waves) fixture="$source_dir/waves/WavesFixture.java"; manifest="$source_dir/waves" ;;
    party-wipe) fixture="$source_dir/party-wipe/PartyWipeFixture.java"; manifest="$source_dir/party-wipe" ;;
    late-guardian) fixture="$source_dir/late-guardian/LateGuardianFixture.java"; manifest="$source_dir/late-guardian" ;;
    continuous) fixture="$source_dir/continuous/ContinuousFixture.java"; manifest="$source_dir/continuous" ;;
    *) echo "Fixture must be combat, siege, siege-stairs, siege-artillery, siege-cannon, siege-visuals, waves, party-wipe, late-guardian or continuous" >&2; exit 2 ;;
esac
jarfile="copimine-${2:-combat}-fixture.jar"
[[ "$out" != "$release" && ! -e "$out/$jarfile" ]]
mkdir -p "$out/dependencies" "$out/classes"
cd "$out/dependencies"
jar xf "$release/server.jar"
jar xf "$release/fabric-api-0.169.4+26.4.jar"
cp=$(find META-INF "$release/libraries" -name '*.jar' -printf '%p:')
extra=()
if [[ ${2:-combat} == siege* ]]; then extra+=("$manifest/ArtilleryProbe.java"); fi
javac -proc:none -cp "$cp$release/CopiMine-26.4-preview.jar" -d "$out/classes" "$fixture" "${extra[@]}"
jar cf "$out/$jarfile" -C "$out/classes" . -C "$manifest" fabric.mod.json
