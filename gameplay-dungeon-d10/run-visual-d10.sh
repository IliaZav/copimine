#!/usr/bin/env bash
set -euo pipefail
: "${SDK:?Pinned SDK}" "${CORE:?exact D10 universal}" "${ACCEPT_MINECRAFT_EULA:?}"
[[ "$ACCEPT_MINECRAFT_EULA" = true ]]||exit 2
T=${1:?new absolute path};[[ "$T" == /* && ! -e "$T" ]]
R="$(cd "$(dirname "$0")"&&pwd)";J="$SDK/jdk-25.0.1"; C=$(find "$SDK/server-libs" "$SDK/fabric-libs" -name '*.jar'|paste -sd:);API=$(find "$SDK/api-libs" -name '*.jar'|paste -sd:); GP=$(find "$SDK/client-libs" "$SDK/fabric-libs" -name '*.jar'|paste -sd:)
mkdir -p "$T"/{server/mods,server/config/copimine,client/mods,builds,buildc,server/home,client/home}
touch "$T/server/loopback-fixture.marker";echo eula=true >"$T/server/eula.txt"
port=$(python - <<'PYPORT'
import socket
with socket.socket() as s:
 s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PYPORT
)
cat >"$T/server/server.properties" <<EOFPROP
server-ip=127.0.0.1
server-port=$port
online-mode=false
enforce-secure-profile=false
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":125},{"block":"minecraft:grass_block","height":1}],"structure_overrides":[]}
level-name=disposable-dungeon
spawn-protection=0
pvp=true
difficulty=normal
enable-rcon=false
white-list=true
generate-structures=false
pause-when-empty-seconds=0
view-distance=5
simulation-distance=4
EOFPROP
python - "$T" <<'PY'
import hashlib,uuid,json,sys,sqlite3
from pathlib import Path
p=Path(sys.argv[1]);u=uuid.UUID(bytes=hashlib.md5(b'OfflinePlayer:StudioReview').digest(),version=3)
(p/'server/whitelist.json').write_text(json.dumps([{'uuid':str(u),'name':'StudioReview'}]))
q=p/'server/config/copimine'
with sqlite3.connect(q/'visual-lab.sqlite') as db:
 db.execute("CREATE TABLE authme(username TEXT PRIMARY KEY COLLATE NOCASE, realname TEXT NOT NULL, password TEXT NOT NULL, isLogged INTEGER NOT NULL DEFAULT 0, hasSession INTEGER NOT NULL DEFAULT 0)")
(q/'auth.properties').write_text('enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:config/copimine/visual-lab.sqlite\ntable=authme\nuser=\npassword=\n')
PY
mkdir -p "$T/server/disposable-dungeon/datapacks/copimine_qa/data/copimine_qa/loot_table"
echo '{"pack":{"description":"Local QA only","min_format":[94,0],"max_format":[999,0]}}' >"$T/server/disposable-dungeon/datapacks/copimine_qa/pack.mcmeta"
echo '{"type":"minecraft:chest","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:golden_apple"}]}]}' >"$T/server/disposable-dungeon/datapacks/copimine_qa/data/copimine_qa/loot_table/reward.json"
"$J/bin/javac" --release 25 -proc:none -cp "$CORE:$R/build-server:$C:$API" -d "$T/builds" "$R/tests/DungeonStudioFixture.java" "$R/visual/StudioGraphServer.java"
"$J/bin/java" -cp "$T/builds:$CORE:$C:$API" me.copimine.fabric.test.DungeonStudioFixture "$T/server/config/copimine/dungeon.layout" clone-seed
"$J/bin/javac" --release 25 -proc:none -cp "$CORE:$R/build-server:$R/build-client:$SDK/client.jar:$GP:$API" -d "$T/buildc" "$R/visual/StudioGraphClient.java"
echo '{"schemaVersion":1,"id":"d10_graph_server","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.StudioGraphServer"]}}' >"$T/builds/fabric.mod.json"
echo '{"schemaVersion":1,"id":"d10_graph_camera","version":"0.1.0","environment":"client","entrypoints":{"client":["me.copimine.review.StudioGraphClient"]}}' >"$T/buildc/fabric.mod.json"
"$J/bin/jar" cf "$T/server/mods/capture.jar" -C "$T/builds" .
"$J/bin/jar" cf "$T/client/mods/capture.jar" -C "$T/buildc" .
for q in server client;do cp "$CORE" "$T/$q/mods/CopiMine.jar";cp "$SDK/fabric-api.jar" "$T/$q/mods/";done
printf 'guiScale:2\nrenderDistance:5\nsimulationDistance:4\nmaxFps:60\nenableVsync:false\nshowSubtitles:false\nchatVisibility:2\nautoJump:false\nsoundCategory_master:0.0\n' >"$T/client/options.txt"
f=(-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -Djava.net.preferIPv4Stack=true -Djava.net.useSystemProxies=false -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 '-Dhttp.nonProxyHosts=127.0.0.1|localhost' -Dminecraft.api.discovery.host=http://127.0.0.1:9 -Dcopimine.test.dungeonProgression=true)
sp="";cpid="";trap '[[ -z "$sp" ]]||kill "$sp" 2>/dev/null||true;[[ -z "$cpid" ]]||kill "$cpid" 2>/dev/null||true' EXIT
(cd "$T/server";exec env -i HOME="$T/server/home" PATH=/usr/bin:/bin LC_ALL=C COPIMINE_FEED_PORT=0 timeout 210 "$J/bin/java" "${f[@]}" -Xms200m -Xmx1000m "-Dfabric.gameJarPath=$SDK/server-libs/versions/26.4/server-26.4.jar" -cp "$C" net.fabricmc.loader.impl.launch.knot.KnotServer nogui) >"$T/serverLOG" 2>&1 & sp=$!
for i in {1..100};do grep -q D10_GRAPH_READY "$T/serverLOG"&&break;kill -0 "$sp"||exit 2;sleep 1;done
port="$(grep -oE 'Starting Minecraft server on 127.0.0.1:[0-9]+' "$T/serverLOG"|tail -1|sed 's/.*://')"
# A port of zero is not logged as the actual bound port; choose explicit ephemeral port above if needed.
[[ "$port" =~ ^[0-9]+$ && "$port" != 0 ]]||{ echo "No explicit test port";exit 2;}
(cd "$T/client";exec env -i HOME="$T/client/home" PATH=/usr/bin:/bin LC_ALL=C LANG=C.UTF-8 EGL_PLATFORM=surfaceless SDL_VIDEODRIVER=offscreen LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=2 ALSOFT_DRIVERS=null timeout 160 "$J/bin/java" "${f[@]}" -Xms180m -Xmx1000m "-Djava.library.path=$SDK/natives" "-Dorg.lwjgl.librarypath=$SDK/natives" "-Dfabric.gameJarPath=$SDK/client.jar" -cp "$GP:$SDK/client.jar" net.fabricmc.loader.impl.launch.knot.KnotClient --username StudioReview --version 26.4 --gameDir "$T/client" --assetsDir "$SDK/assets" --assetIndex 36 --accessToken 0 --versionType release --width 768 --height 432 --quickPlayPath d10local.json --quickPlayMultiplayer "127.0.0.1:$port") >"$T/clientLOG" 2>&1 & cpid=$!
wait "$cpid"
grep 'D10_GRAPH_CLIENT_PASS' "$T/clientLOG"
