#!/usr/bin/env bash
set -euo pipefail
: "${SDK:?Pinned local MC26.4 SDK}" "${CORE:?Exact E8-based D10 universal candidate}" "${ACCEPT_MINECRAFT_EULA:?}"
[[ "$ACCEPT_MINECRAFT_EULA" = true ]] || exit 2
MODE=${1:?mode}; RUN=${2:?new absolute path}; [[ "$RUN" == /* ]]
RESTORE=false
if [[ "$MODE" == clone-restore ]];then [[ -f "$RUN/server/loopback-fixture.marker" ]]&&grep -q DUN_STUDIO_CLONE_SEED_PASS "$RUN/log";RESTORE=true;else [[ ! -e "$RUN" ]];fi
R="$(cd "$(dirname "$0")"&&pwd)"
WITNESS=${3:-DungeonProgressionFixture}
J="$SDK/jdk-25.0.1"
CP=$(find "$SDK/server-libs" "$SDK/fabric-libs" -name '*.jar'|paste -sd:)
API=$(find "$SDK/api-libs" -name '*.jar'|paste -sd:)
mkdir -p "$RUN/server/mods" "$RUN/server/config/copimine" "$RUN/classes" "$RUN/home"
"$J/bin/javac" --release 25 -proc:none -cp "$CORE:$R/build-server:$CP:$API" -d "$RUN/classes" "$R/tests/$WITNESS.java"
printf '{"schemaVersion":1,"id":"copimine_dungeon_studio_qa","version":"1.0.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.%s"]}}' "$WITNESS" >"$RUN/classes/fabric.mod.json"
"$J/bin/jar" cf "$RUN/server/mods/fixture-only.jar" -C "$RUN/classes" .
cp "$CORE" "$RUN/server/mods/CopiMine.jar";cp "$SDK/fabric-api.jar" "$RUN/server/mods/fabric-api.jar"
cd "$RUN/server"
if [[ "$RESTORE" != true ]];then
printf 'true\n'>loopback-fixture.marker
printf 'eula=true\n'>eula.txt
printf 'enabled=false\n'>config/copimine/auth.properties
printf 'end=false\nnether=false\nradius=10000\n'>config/copimine/worlds.properties
mkdir -p disposable-dungeon/datapacks/copimine_qa/data/copimine_qa/loot_table
printf '%s\n' '{"pack":{"description":"Local QA only","min_format":[94,0],"max_format":[999,0]}}' >disposable-dungeon/datapacks/copimine_qa/pack.mcmeta
printf '%s\n' '{"type":"minecraft:chest","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:golden_apple"}]}]}' >disposable-dungeon/datapacks/copimine_qa/data/copimine_qa/loot_table/reward.json
"$J/bin/java" -cp "$RUN/classes:$CORE:$CP:$API" me.copimine.fabric.test."$WITNESS" "$RUN/server/config/copimine/dungeon.layout" "$MODE"
cat >server.properties <<'EOFPROP'
server-ip=127.0.0.1
server-port=0
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=disposable-dungeon
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=4
simulation-distance=4
spawn-protection=0
EOFPROP
fi
LOG="$RUN/log";[[ "$RESTORE" != true ]]||LOG="$RUN/restore.log"
env -i HOME="$RUN/home" PATH=/usr/bin:/bin LC_ALL=C.UTF-8 COPIMINE_FEED_PORT=0 timeout 210 "$J/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xms192m -Xmx1000m \
 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 \
 -Dcopimine.test.dungeonProgression=true "-Dcopimine.test.dungeonProgression.mode=$MODE" \
 "-Dfabric.gameJarPath=$SDK/server-libs/versions/26.4/server-26.4.jar" -cp "$CP" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"$LOG" 2>&1
grep 'DUN_.*PASS' "$LOG"
