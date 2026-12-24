#!/usr/bin/env bash
# Native regression suite; creates a new dedicated loopback LAB. No feedback for live worlds.
set -euo pipefail
: "${JAVA_HOME:?JDK 25}" "${GAME_JAR:?Official MC26.4 dedicated game jar}" "${LAUNCH_CP:?Loader and server libraries}" "${COMPILE_CP:?Official MC and Fabric APIs + standalone companion ABI}" "${NEW_SERVER:?exact E7 server}" "${FABRIC_API:?0.169.4+26.4}"
MODE=${1:?solo ten wipe reconnect cold cover tactics pvp supplies splash combo ownerarrow dragon duty scythe armorBelt hammer berserk cleanse cloak totem angle}
OUT=${2:?new absolute directory}; [[ "$OUT" == /* && ! -e "$OUT" ]] || { echo "Use a NEW isolated absolute directory";exit 2; }
for f in "$GAME_JAR" "$NEW_SERVER" "$FABRIC_API";do [[ -f "$f" ]];done
case "$(sha256sum "$NEW_SERVER"|cut -d' ' -f1)" in c4086a25d3b17563c6b9a007b3d0076142cfb6ca50dd67fca7ea559d1c1f173b|c2fc0615eeb5ae6f219fd48119eb867e3d7e0201471c91e9208a461093974ddc|cc028e82b68f248bb074ad848b7b5c99ff53253d6fbc9627cc4c46dfccbf204b) :;;*) echo "Unexpected E7 input";exit 2;;esac
case "$MODE" in solo|ten|wipe|reconnect|cold) WITNESS=EchoRosterWitness;;cover) WITNESS=EchoCoverWitness;;tactics) WITNESS=EchoTacticsWitness;;pvp) WITNESS=EchoFootworkWitness;;supplies) WITNESS=EchoSuppliesWitness;;ownerarrow) WITNESS=EchoOwnerArrowWitness;;splash|combo) WITNESS=EchoComboWitness;;dragon|duty|scythe|armorBelt|hammer|berserk|cleanse|cloak|totem|angle) WITNESS=EchoArsenalWitness;;*) exit 2;;esac
HERE="$(cd "$(dirname "$0")"&&pwd)";mkdir -p "$OUT"/{mods,classes,meta,isolated-home,config/copimine}
[[ "${ACCEPT_MINECRAFT_EULA:-}" = true ]] || { echo "Confirm the Minecraft EULA locally before running: ACCEPT_MINECRAFT_EULA=true" >&2; exit 2; };
cd "$OUT";touch E2-LAB-ONLY;printf 'eula=true\n' >eula.txt
# This helper is for an operator who has already accepted the Minecraft EULA for a test server.
DIFF=normal;
printf 'server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nlevel-type=minecraft:flat\nlevel-name=echo-cycle-disposable\nlevel-seed=1007\nspawn-protection=0\npvp=true\ndifficulty=%s\nenable-rcon=false\nwhite-list=true\ngenerate-structures=false\n' "$DIFF" >server.properties
cp "$NEW_SERVER" mods/core.jar;if [[ -n "${DUNGEON:-}" ]];then cp "$DUNGEON" mods/dungeon-v9.jar;fi;cp "$FABRIC_API" mods/fabric-api.jar
if [[ "$MODE" = cover ]];then cp "$HERE/resources/"{arena,wave-flow}.properties config/copimine/;fi
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$NEW_SERVER:$COMPILE_CP" -d classes "$HERE"/native/*.java
printf '{"schemaVersion":1,"id":"copimine_echo_cycle_fixture","version":"0.1","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.%s"]}}' "$WITNESS" >meta/fabric.mod.json
"$JAVA_HOME/bin/jar" cf mods/fixture.jar -C classes . -C meta fabric.mod.json -C "$HERE/resources" r7-blocks.tsv.gz
run(){ local kind="$1";timeout 210 env -i HOME="$OUT/isolated-home" PATH=/usr/bin:/bin LC_ALL=C COPIMINE_FEED_PORT=0 "$JAVA_HOME/bin/java" -Xms192m -Xmx1000m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dcopimine.echo.test=true "-Dcopimine.e2.mode=$kind" "-Dcopimine.e4.case=$kind" "-Dfabric.gameJarPath=$GAME_JAR" -cp "$LAUNCH_CP" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"test-$kind.log" 2>&1; }
if [[ "$MODE" = cold ]];then run seed;grep 'E2_ROSTER_SEED' test-seed.log;run restore;grep 'ROSTER_PASS mode=restore' test-restore.log
else run "$MODE";grep -E 'ROSTER_PASS|COVER_PASS|TACTICS_PASS|E3_PVP_PASS|E[45]_[A-Z_]+_PASS' "test-$MODE.log";fi
