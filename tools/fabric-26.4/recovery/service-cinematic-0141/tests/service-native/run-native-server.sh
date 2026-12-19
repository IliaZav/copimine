#!/bin/bash
set -euo pipefail
s=$(cd "$(dirname "$0")" && pwd); d=$(dirname "$s"); rt=$(realpath "$1"); jar=$(realpath "$2")
pgroot=$(realpath "$3"); migrations=$(realpath "$4"); jdbc=$(realpath "$5")
mkdir -p "$d/proof"
w=$(mktemp -d "$d/proof/server.XXXXXXXX"); chmod 700 "$w"
echo "Local service witness $w"
mkdir -p "$w"/{classes,game/mods,game/config/copimine}
bin="$pgroot/usr/lib/postgresql/17/bin"; share="$pgroot/usr/share/postgresql/17"
port(){ python - <<'PY'
import socket
with socket.socket() as s:
 s.bind(('127.0.0.1',0))
 print(s.getsockname()[1])
PY
}
pgport=$(port)
pw=$(python -c 'import secrets; print(secrets.token_hex(18))'); printf '%s\n' "$pw" >"$w/secret"; chmod 600 "$w/secret"
"$bin/initdb" -L "$share" -D "$w/pg" --username=fixture --auth-local=scram-sha-256 --auth-host=scram-sha-256 --pwfile="$w/secret" --locale=C.UTF-8 --encoding=UTF8 >"$w/init.log" 2>&1 || { tail -30 "$w/init.log"; exit 1; }
rm "$w/secret"
"$bin/postgres" -D "$w/pg" -h 127.0.0.1 -p "$pgport" -c unix_socket_directories= -c shared_buffers=32MB >"$w/postgres.log" 2>&1 &
pgpid=$!
trap 'kill -TERM "$pgpid" 2>/dev/null || true; wait "$pgpid" 2>/dev/null || true' EXIT
for i in {1..100}; do if "$bin/pg_isready" -h 127.0.0.1 -p "$pgport" -U fixture -d postgres >/dev/null 2>&1; then break; fi; kill -0 "$pgpid"; sleep .1; done
sql(){ PGPASSWORD="$pw" "$bin/psql" --no-psqlrc -X -h 127.0.0.1 -p "$pgport" -U fixture -d postgres -v ON_ERROR_STOP=1 -q "$@"; }
{
echo 'CREATE ROLE copimine_fabric_bank; CREATE SCHEMA copimine; SET search_path TO copimine;'
for x in 20260611_001_copimine_v4_postgres.sql 20260611_002_copimine_artifacts.sql 20261217_018_platform_bank_safety.sql 20261218_019_fabric_pickup.sql; do cat "$migrations/$x"; echo; done
cat <<'SQL'
INSERT INTO artifact_items_catalog(item_id,category,material,display_name,rarity,price_ar,enabled,updated_at)
VALUES ('zhilorez_pickaxe','FIXTURE','PICKAXE','Жилорез','RARE',17,true,1),('angel_seal','FIXTURE','PAPER','Печать ангела','RARE',31,false,1);
INSERT INTO artifact_purchases(purchase_id,player_uuid,player_name,unique_item_id,item_id,shop_id,price_ar,idempotency_key,status,created_at,updated_at)
VALUES('fixture-purchase','6b650f21-501d-4c7f-89f3-dd9100226a41','NativeAaron','fixture-instance','zhilorez_pickaxe','site',17,'fixture-idempotency','PENDING_DELIVERY',1,1);
INSERT INTO artifact_item_instances(unique_item_id,item_id,owner_uuid,purchase_id,status,created_at,updated_at)
VALUES('fixture-instance','zhilorez_pickaxe','6b650f21-501d-4c7f-89f3-dd9100226a41','fixture-purchase','PENDING_DELIVERY',1,1);
INSERT INTO artifact_pending_deliveries(delivery_id,purchase_id,unique_item_id,player_uuid,item_id,status,created_at,updated_at)
VALUES('fixture-delivery','fixture-purchase','fixture-instance','6b650f21-501d-4c7f-89f3-dd9100226a41','zhilorez_pickaxe','PENDING',1,1);
SQL
} | sql >"$w/migrations.log"
umask 077
cat >"$w/game/config/copimine/economy.properties" <<CFG
enabled=true
jdbcUrl=jdbc:postgresql://127.0.0.1:$pgport/postgres
user=fixture
password=$pw
CFG
cp="$jar:$(find "$rt/libraries/fabric" "$rt/libraries/mojang" "$rt/libraries/compile-api" -name '*.jar' | paste -sd:)"
"$rt/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$cp" -d "$w/classes" "$s/ServiceServerFixture.java"
"$rt/jdk/bin/jar" cf "$w/game/mods/test-only.jar" -C "$w/classes" . -C "$s" fabric.mod.json
cp "$jar" "$w/game/mods/CopiMine.jar"
cd "$w/game"
printf 'eula=true\n' >eula.txt
cat >server.properties <<CFG
server-ip=127.0.0.1
server-port=$(port)
online-mode=true
enforce-secure-profile=true
enable-status=false
enable-query=false
enable-rcon=false
pause-when-empty-seconds=0
level-name=service-ui-disposable
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"structure_overrides":[]}
generate-structures=false
view-distance=4
simulation-distance=4
CFG
game="$rt/libraries/mojang/META-INF/versions/26.4/server-26.4.jar"
runtimecp="$(find "$rt/libraries/fabric" "$rt/libraries/mojang" -name '*.jar' | paste -sd:):$jdbc"
env -u COPIMINE_WEBHOOK_URL -u COPIMINE_WEBHOOK_SECRET -u COPIMINE_FEED_TOKEN -u COPIMINE_PRIVATE_TOKEN -u COPIMINE_ECONOMY_TOKEN -u COPIMINE_ALCHEMY_TOKEN -u COPIMINE_SITE_BRIDGE_TOKEN \
    COPIMINE_FEED_PORT=0 timeout 210 "$rt/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
    -Xms256m -Xmx1250m -Dcopimine.service.server.fixture=true -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 "-Dfabric.gameJarPath=$game" \
    -cp "$runtimecp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui >"$w/server.log" 2>&1 || { tail -50 "$w/server.log"; exit 1; }
rm "$w/game/config/copimine/economy.properties"
if ! grep -F 'SERVICE_SERVER_PASS' "$w/server.log" || grep -Fq 'SERVICE_SERVER_FAIL' "$w/server.log"; then tail -65 "$w/server.log"; exit 1; fi
sql -At -c "SELECT status FROM copimine.artifact_pending_deliveries WHERE delivery_id='fixture-delivery'" | grep -Fx DELIVERED
