#!/usr/bin/env bash
# Native disposable loopback screenshot and motion witness (not shipped as mod).
set -euo pipefail
: "${SDK:?Pinned 26.4 official SDK}" "${R1:?Exact original R1 client/server code folder}" "${PAIR:?Exact new server and launcher pair}" "${ACCEPT_MINECRAFT_EULA:?}"
[[ "$ACCEPT_MINECRAFT_EULA" = true ]] || exit 2
T="${1:?new absolute test directory}"; [[ "$T" == /* && ! -e "$T" ]] || exit 2; mode="${2:?pov|side}";[[ "$mode" == pov || "$mode" == side ]]
R="$(cd "$(dirname "$0")"&&pwd)";J="$SDK/jdk-25.0.1"; C=$(find "$SDK/server-libs" "$SDK/fabric-libs" -name '*.jar' | paste -sd:);API=$(find "$SDK/api-libs" -name '*.jar' | paste -sd:); GP=$(find "$SDK/client-libs" "$SDK/fabric-libs" -name '*.jar' | paste -sd:)
mkdir -p "$T"/{server/mods,server/config/copimine,client/mods,client/frames,builds,buildc,server/emptyHOME,client/emptyHOME}
touch "$T/server/E2-LAB-ONLY" "$T/client/E2-LAB-ONLY" "$T/server/E6-FORM";[[ "$mode" != side ]]||touch "$T/client/SIDE-VIEW" "$T/server/REAR-FEINT"
echo eula=true > "$T/server/eula.txt"
port=$(python - <<'PYPORT'
import socket
with socket.socket() as s:
 s.bind(('127.0.0.1',0));print(s.getsockname()[1])
PYPORT
)
cat > "$T/server/server.properties" <<EOF
server-ip=127.0.0.1
server-port=$port
online-mode=false
enforce-secure-profile=false
level-type=minecraft:flat
level-name=echo-cycle-disposable
level-seed=1007
spawn-protection=0
pvp=true
difficulty=normal
enable-rcon=false
white-list=true
generate-structures=false
pause-when-empty-seconds=0
view-distance=5
simulation-distance=4
EOF
python - "$T" <<'PY'
import hashlib,uuid,json,sys
from pathlib import Path
p=Path(sys.argv[1]);u=uuid.UUID(bytes=hashlib.md5(b'OfflinePlayer:EchoReview').digest(),version=3)
(p/'server/whitelist.json').write_text(json.dumps([{'uuid':str(u),'name':'EchoReview'}]))
PY
# Auth remains fully enforced offline with a fresh, empty local SQLite schema.
python - "$T" <<'PYAUTH'
from pathlib import Path
import sqlite3,sys
p=Path(sys.argv[1])/'server/config/copimine'
with sqlite3.connect(p/'visual-lab.sqlite') as db:
 db.execute("CREATE TABLE authme(username TEXT PRIMARY KEY COLLATE NOCASE, realname TEXT NOT NULL, password TEXT NOT NULL, isLogged INTEGER NOT NULL DEFAULT 0, hasSession INTEGER NOT NULL DEFAULT 0)")
(p/'auth.properties').write_text('enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:config/copimine/visual-lab.sqlite\ntable=authme\nuser=\npassword=\n')
PYAUTH
cp "$R"/resources/{wave-flow,arena}.properties "$T/server/config/copimine"
if [[ -n "${UNIVERSAL_JAR:-}" ]];then
  cp "$UNIVERSAL_JAR" "$T/server/mods/core.jar";cp "$UNIVERSAL_JAR" "$T/client/mods/core.jar"
elif [[ -f "$PAIR/CopiMine-0.15.2-vii-e7-universal-26.4.jar" ]];then
 cp "$PAIR/CopiMine-0.15.2-vii-e7-universal-26.4.jar" "$T/server/mods/core.jar";cp "$PAIR/CopiMine-0.15.2-vii-e7-universal-26.4.jar" "$T/client/mods/core.jar"
else
 cp "$PAIR"/*server-26.4.jar "$T/server/mods/core.jar";cp "$PAIR"/*launcher-26.4.jar "$T/client/mods/core.jar"
fi
cp "$R1/dungeon-v9.jar" "$T/server/mods/";cp "$SDK/fabric-api.jar" "$T/server/mods/";cp "$SDK/fabric-api.jar" "$T/client/mods/"
printf 'guiScale:2\nrenderDistance:5\nsimulationDistance:4\nmaxFps:60\nenableVsync:false\nshowSubtitles:false\nchatVisibility:2\nautoJump:false\nsoundCategory_master:0.0\n' > "$T/client/options.txt"
"$J/bin/javac" --release 25 -proc:none -cp "$R1/core-r1.jar:$C:$API" -d "$T/builds" "$R/native/ArenaR7.java" "$R/capture/EchoTakeServer.java"
"$J/bin/javac" --release 25 -proc:none -cp "$R1/client-r1.jar:$SDK/client.jar:$GP:$API" -d "$T/buildc" "$R/capture/EchoTakeClient.java" "$R/capture/ShotPose.java"
echo '{"schemaVersion":1,"id":"e2_lab_server","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.EchoTakeServer"]}}' >"$T/builds/fabric.mod.json"
echo '{"schemaVersion":1,"id":"e2_lab_camera","version":"0.1.0","environment":"client","mixins":["capture.mixins.json"]}' >"$T/buildc/fabric.mod.json"
echo '{"required":true,"minVersion":"0.8","package":"me.copimine.e2take","compatibilityLevel":"JAVA_25","client":["EchoTakeClient","EchoSideCamera"],"injectors":{"defaultRequire":1}}' >"$T/buildc/capture.mixins.json"
"$J/bin/jar" cf "$T/server/mods/capture.jar" -C "$T/builds" . -C "$R/resources" r7-blocks.tsv.gz
"$J/bin/jar" cf "$T/client/mods/capture.jar" -C "$T/buildc" .
f=(-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -Djava.net.preferIPv4Stack=true -Djava.net.useSystemProxies=false -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 '-Dhttp.nonProxyHosts=127.0.0.1|localhost' -Dminecraft.api.discovery.host=http://127.0.0.1:9 -Dcopimine.echo.test=true)
s=""; c=""; cleanup(){ if [[ -n "$s" ]];then kill "$s" 2>/dev/null||true;fi;if [[ -n "$c" ]];then kill "$c" 2>/dev/null||true;fi; };trap cleanup EXIT
(cd "$T/server";exec env -i HOME="$T/server/emptyHOME" PATH=/usr/bin:/bin LC_ALL=C COPIMINE_FEED_PORT=0 timeout 210 "$J/bin/java" "${f[@]}" -Xms200m -Xmx900m "-Dfabric.gameJarPath=$SDK/server-libs/versions/26.4/server-26.4.jar" -cp "$C" net.fabricmc.loader.impl.launch.knot.KnotServer nogui) > "$T/serverLOG" 2>&1 & s=$!
for i in {1..100};do grep -q 'E2_R7 confirmed' "$T/serverLOG"&&break; kill -0 "$s"||exit 2; sleep 1;done
port="$(grep -oE 'Starting Minecraft server on 127.0.0.1:[0-9]+' "$T/serverLOG"|tail -1|sed 's/.*://')"
[[ "$port" =~ ^[0-9]+$ && "$port" != 0 ]]||{ echo Missing port;exit 3;}
(cd "$T/client";exec env -i HOME="$T/client/emptyHOME" PATH=/usr/bin:/bin LC_ALL=C LANG=C.UTF-8 EGL_PLATFORM=surfaceless SDL_VIDEODRIVER=offscreen LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=2 ALSOFT_DRIVERS=null timeout 160 "$J/bin/java" "${f[@]}" -Xms180m -Xmx900m "-Djava.library.path=$SDK/natives" "-Dorg.lwjgl.librarypath=$SDK/natives" "-Dfabric.gameJarPath=$SDK/client.jar" -cp "$GP:$SDK/client.jar" net.fabricmc.loader.impl.launch.knot.KnotClient --username EchoReview --version 26.4 --gameDir "$T/client" --assetsDir "$SDK/assets" --assetIndex 36 --accessToken 0 --versionType release --width 768 --height 432 --quickPlayPath e2local.json --quickPlayMultiplayer "127.0.0.1:$port") >"$T/clientLOG" 2>&1 & c=$!
for i in {1..145};do
 if grep -q 'E3_RENDER ownerTexture=true' "$T/clientLOG" && [[ $(find "$T/client/frames" -name '*.png'|wc -l) -ge 120 ]];then sleep 2;exit 0;fi
 kill -0 "$c" 2>/dev/null||{ wait "$c";exit $?;};sleep 1
done
wait "$c" || true
