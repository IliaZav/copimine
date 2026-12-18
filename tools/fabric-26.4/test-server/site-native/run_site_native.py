"""Fresh synthetic Fabric/PG/AuthMe/site test. No production service or database URL."""
import argparse
import base64
from hashlib import sha256
import http.client
import io
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import sqlite3
import subprocess
import sys
import tempfile
import time
import uuid
import zipfile


def port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("pg-bin", "site-tree", "fabric-build", "jar", "frontend", "scratch"):
        parser.add_argument("--"+key, type=Path, required=True)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--skin-migration", type=Path, help="Defaults to checked-in 020 migration in this tree")
    parser.add_argument("--include-legacy-registration-ip",action="store_true",
                        help="Also test the production-like optional column added historically by the legacy schema bootstrap")
    args = parser.parse_args()
    site, build = args.site_tree.resolve(), args.fabric_build.resolve()
    if (site/".env").exists() or (site/"backend/.env").exists():
        parser.error("Use a source-only website checkout")
    scratch = args.scratch.resolve()
    out = Path(tempfile.mkdtemp(dir=scratch, prefix="site-native-"))
    server = out/"server"
    fixture = server/"fixture"
    fixture.mkdir(parents=True)
    (server/"mods").mkdir()
    (server/"config/copimine").mkdir(parents=True)
    (out/"jtmp").mkdir()
    jar = server/"mods/CopiMine.jar"
    shutil.copyfile(args.jar, jar)
    assert sha256(jar.read_bytes()).hexdigest() == args.sha256
    print("SITE_NATIVE_SHA", args.sha256, out, flush=True)
    for name in ("app.py", "auth.py", "domain.py", "native_identity.py", "native.py", "site_skin.py", "game.py", "db.py"):
        print("SITE_SOURCE_SHA", name, sha256((site/"backend"/name).read_bytes()).hexdigest(), flush=True)
    jdk = Path(os.environ["JAVA_HOME"])/"bin"
    pg = args.pg_bin.resolve()
    repo = Path(__file__).resolve().parents[4]
    selfdir = Path(__file__).resolve().parent
    dbport, gameport, bridgeport, feedport = [port() for _ in range(4)]
    assert len({dbport, gameport, bridgeport, feedport})==4
    pgpass, bankpw, sitepw = [secrets.token_hex(18) for _ in range(3)]
    password, bridge, feed = secrets.token_hex(12), secrets.token_hex(24), secrets.token_hex(24)
    owner, observer = [str(uuid.uuid4()) for _ in range(2)]
    os.environ.update(COPIMINE_SITE_RUNTIME="fabric", COPIMINE_SITE_BRIDGE_PORT=str(bridgeport),
                      COPIMINE_SITE_BRIDGE_TOKEN=bridge, PSYCOPG_IMPL="python",
                      COPIMINE_GAME_ROOT=str(out/"isolated-game"),COPIMINE_ADMIN_DATA=str(out/"legacy-data"),
                      COPIMINE_STARTUP_STRICT="0", MC_PORT=str(gameport), MC_HOST="127.0.0.1")
    env = {k:v for k,v in os.environ.items() if not k.startswith(("COPIMINE_", "PG", "MC_"))}
    env.update(COPIMINE_SITE_BRIDGE_TOKEN=bridge,COPIMINE_SITE_BRIDGE_PORT=str(bridgeport),
               COPIMINE_FEED_TOKEN=feed,COPIMINE_FEED_PORT=str(feedport),
               FIXTURE_GAME_PASSWORD=password,TMPDIR=str(out/"jtmp"),
               JAVA_TOOL_OPTIONS="-XX:-UsePerfData -Djava.io.tmpdir="+str(out/"jtmp"))
    sys.path.insert(0,str(site))
    import psycopg
    from psycopg import sql
    from PIL import Image, ImageDraw
    from fastapi.testclient import TestClient
    from backend.app import create_app
    from backend.auth import create_user
    from backend.config import Settings

    def wait_file(name, seconds=45):
        deadline = time.monotonic() + seconds
        p = fixture/name
        while time.monotonic()<deadline and process.poll() is None:
            if p.is_file():
                return p.read_text()
            time.sleep(.15)
        raise AssertionError(f"server did not produce {name}; see {out/'runtime.log'}")

    def get(portno,path, token=None, payload=None):
        h=http.client.HTTPConnection("127.0.0.1",portno,timeout=4)
        try:
            headers={} if token is None else {"Authorization":"Bearer "+token}
            if payload is not None:
                headers["Content-Type"]="application/json"
            h.request("GET" if payload is None else "POST",path,headers=headers,
                      body=None if payload is None else json.dumps(payload))
            r=h.getresponse()
            return r.status,json.loads(r.read())
        finally:
            h.close()

    def read_after_quiet(client, path):
        # Retry only a read-only observation after transient CI host scheduling/PG connection delays.
        for delay in (.5, 1, None):
            try:
                return client.get(path)
            except psycopg.errors.ConnectionTimeout:
                if delay is None:
                    raise
                print("SITE_NATIVE_READ_RETRY", path, flush=True)
                time.sleep(delay)

    def expected(response, status):
        assert response.status_code==status, (response.request.url.path,response.status_code,response.text)
        return response.json()

    def password_login(client, who):
        csrf=expected(client.get("/api/v6/session"),200)["csrf"]
        signed=expected(client.post("/api/v6/auth/login",json={"name":who,"password":sitepw},
                                  headers={"Origin":"http://testserver","X-CSRF-Token":csrf}),200)
        return {"Origin":"http://testserver","X-CSRF-Token":signed["csrf"]}

    def png(height, palette):
        # A local installation-style skin with flat, opaque pixels and unique arms.
        im = Image.new("RGBA",(64,height), palette[0])
        draw=ImageDraw.Draw(im)
        draw.rectangle((8,8,15,15), fill=palette[1])
        draw.rectangle((40,16,55,min(height-1,31)), fill=palette[2])
        file=io.BytesIO()
        im.save(file,format="PNG")
        return file.getvalue()

    def upload(client,headers,raw,slim):
        state=expected(client.post("/api/v6/account/skin",json={"image":base64.b64encode(raw).decode(),"slim":slim},headers=headers),200)
        assert state["skin"]["slim"] is slim
        got=client.get(state["skin"]["texture"])
        assert got.status_code==200 and got.headers["content-type"]=="image/png"
        digest=sha256(got.content).hexdigest()
        assert Image.open(io.BytesIO(got.content)).size==(64,64 if slim else 32)
        with psycopg.connect(site_url) as conn:
            row=conn.execute("SELECT player_uuid, slim, sha256, texture FROM cm_site_skins").fetchone()
            assert row==(owner,int(slim),digest,"\\x"+got.content.hex())
        model="slim" if slim else "wide"
        assert wait_file("owner-"+model,15)==wait_file("observer-"+model,15)==digest
        for part in ("avatar","body"):
            view=client.get(state["skin"][part])
            assert view.status_code==200 and view.headers["content-type"]=="image/png", view.status_code
        print("SITE_NATIVE_SKIN",model,"matching stored/HTTP/self packet/second observer",flush=True)

    process = None
    pwfile = out/"init-password"
    pwfile.touch(mode=0o600)
    pwfile.write_text(pgpass+"\n")
    data = out/"pgdata"
    subprocess.run([pg/"initdb","-D",data,"-U","fixture_user","--auth-local=trust","--auth-host=scram-sha-256","--pwfile",pwfile,
                    "--no-locale","-E","UTF8"],check=True,env=env,stdout=subprocess.DEVNULL)
    pwfile.unlink()
    subprocess.run([pg/"pg_ctl","-D",data,"-l",out/"postgres.log","-w","-o",f"-h 127.0.0.1 -p {dbport} -c unix_socket_directories=''",
                    "start"],check=True,env=env,stdout=subprocess.DEVNULL)
    root_url=f"postgresql://fixture_user:{pgpass}@127.0.0.1:{dbport}/postgres"
    site_url=root_url+"?options=-csearch_path%3Dcopimine"
    try:
        with psycopg.connect(root_url) as conn:
            conn.execute(sql.SQL("CREATE ROLE copimine_fabric_bank LOGIN PASSWORD {}").format(sql.Literal(bankpw)))
            for name in ("20260611_001_copimine_v4_postgres.sql","20260611_002_copimine_artifacts.sql",
                         "20261217_018_platform_bank_safety.sql","20261218_019_fabric_pickup.sql"):
                conn.execute((repo/"db/migrations"/name).read_text())
            if args.include_legacy_registration_ip:
                conn.execute("ALTER TABLE copimine.site_accounts ADD COLUMN registration_ip TEXT NOT NULL DEFAULT ''")
        empty=out/"isolated-game";empty.mkdir()
        (out/"site-private").mkdir()
        settings=Settings(database_url=site_url,secret_key=secrets.token_hex(32),public_url="http://testserver",
                          secure_cookies=False,frontend=args.frontend.resolve(),
                          private=out/"site-private",game_root=empty,map_root=out/"maps")
        app=create_app(settings)
        with TestClient(app) as web, TestClient(app) as admin:
            account=create_user(app.state.database,"SiteSkinUser",sitepw)
            create_user(app.state.database,"SiteSkinAdmin",sitepw, role="owner")
            heads=password_login(web,"SiteSkinUser")
            password_login(admin,"SiteSkinAdmin")
            with psycopg.connect(root_url,autocommit=True) as prerole:
                migration=args.skin_migration or repo/"db/migrations/20261218_020_fabric_website_skins.sql"
                assert migration.name=="20261218_020_fabric_website_skins.sql"
                prerole.execute(migration.read_text())
                assert prerole.execute("SELECT count(*) FROM copimine.cmv4_schema_migrations "
                                       "WHERE version='20261218_020_fabric_website_skins'").fetchone()==(1,)
            with psycopg.connect(root_url.replace("fixture_user:"+pgpass,"copimine_fabric_bank:"+bankpw)) as restricted:
                cols = restricted.execute("""SELECT attname,has_column_privilege('copimine.cm_site_skins',attnum,'SELECT')
                FROM pg_attribute WHERE attrelid='copimine.cm_site_skins'::regclass AND attnum>0 AND NOT attisdropped""").fetchall()
                assert {k for k,can in cols if can}=={"player_uuid","texture","slim"},cols
                assert not any(restricted.execute("""SELECT has_table_privilege('copimine.cm_site_skins','SELECT'),
                    has_table_privilege('copimine.cm_site_skins','INSERT'),
                    has_any_column_privilege('copimine.cm_site_skins','UPDATE'),
                    has_table_privilege('copimine.cm_site_skins','DELETE'),
                    has_table_privilege('copimine.cm_site_users','SELECT')""").fetchone())
            print("SITE_NATIVE_PG least privilege exactly 3 skin columns, no site account access/writes",flush=True)

            authdb=server/"authme.db"
            with sqlite3.connect(authdb) as auth:
                auth.execute("CREATE TABLE authme(username TEXT PRIMARY KEY, realname TEXT, password TEXT)")
                auth.executemany("INSERT INTO authme VALUES(?,?,?)",
                    [(n.lower(),n,sha256(password.encode()).hexdigest()) for n in ("NativeSkinQA","NativeSeeQA")])
            (server/"config/copimine/auth.properties").write_text("enabled=true\nallowRegistration=false\njdbcUrl=jdbc:sqlite:authme.db\ntable=authme\n")
            econ=server/"config/copimine/economy.properties"
            econ.touch(mode=0o600)
            econ.write_text(f"enabled=true\njdbcUrl=jdbc:postgresql://127.0.0.1:{dbport}/postgres\nuser=copimine_fabric_bank\npassword={bankpw}\n")
            (server/"eula.txt").write_text("eula=true\n")
            (server/"server.properties").write_text(f"""online-mode=true
enforce-secure-profile=true
server-ip=127.0.0.1
server-port={gameport}
enable-rcon=false
enable-query=false
enable-status=true
pause-when-empty-seconds=0
level-name=native-site-fixture
level-type=minecraft:flat
generate-structures=false
view-distance=4
simulation-distance=4
""")
            for name in ("server.jar","fabric-server-launch.jar","libraries"):
                (server/name).symlink_to(build/name)
            deps=out/"deps"
            classes=out/"classes";classes.mkdir()
            for name in ("server.jar","fabric-api-0.169.4+26.4.jar"):
                with zipfile.ZipFile(build/name) as archive:
                    for part in archive.namelist():
                        if part.startswith("META-INF/") and part.endswith(".jar"):
                            archive.extract(part,deps)
            cp=os.pathsep.join(map(str,[*deps.rglob("*.jar"),*(build/"libraries").rglob("*.jar"),jar]))
            subprocess.run([jdk/"javac","-proc:none","-cp",cp,"-d",classes,selfdir/"SiteNativeFixture.java"],env=env,check=True)
            subprocess.run([jdk/"jar","cf",server/"mods/test-only-site.jar","-C",classes,".","-C",selfdir,"fabric.mod.json"],env=env,check=True)
            with (out/"runtime.log").open("wb") as stream:
                process=subprocess.Popen([jdk/"java","-XX:ActiveProcessorCount=3","-Xmx1200m","-Dcopimine.test.site=true",
                    f"-Dfixture.owner={owner}",f"-Dfixture.observer={observer}","-jar","fabric-server-launch.jar","nogui"],
                    cwd=server,env=env,stdout=stream,stderr=subprocess.STDOUT)
                wait_file("unsigned",180)
                statuspath="/api/v1/site/status"
                assert get(bridgeport,statuspath)[0]==401
                assert get(bridgeport,statuspath,"dummy-rejected-credential")[0]==401
                status,body=get(bridgeport,statuspath,bridge)
                assert status==200 and body["data"]["authRequired"] is True
                start="/api/v6/account/minecraft/request"
                confirm="/api/v6/account/minecraft/confirm"
                before=expected(web.post(start,json={"name":"NativeSkinQA"},headers=heads),409)
                assert before["error"]["code"]=="player_not_authenticated" and not (fixture/"code").exists()
                (fixture/"login").touch()
                wait_file("signed-in")
                sent=expected(web.post(start,json={"name":"NativeSkinQA"},headers=heads),200)
                assert sent["deliveredInGame"] and "code" not in sent
                code=wait_file("code")
                linked=expected(web.post(confirm,json={"code":code},headers=heads),200)
                with psycopg.connect(site_url) as conn:
                    same=(owner,"NativeSkinQA")
                    assert tuple(conn.execute("SELECT minecraft_uuid,minecraft_name FROM cm_site_users WHERE id=%s",(account["id"],)).fetchone())==same
                    assert tuple(conn.execute("SELECT minecraft_uuid,minecraft_name FROM site_accounts WHERE id=%s",(account["id"],)).fetchone())==same
                    assert tuple(conn.execute("SELECT minecraft_uuid,minecraft_name,status FROM minecraft_account_links WHERE site_account_id=%s",(account["id"],)).fetchone())==(*same,"ACTIVE")
                    assert conn.execute("SELECT status FROM one_time_link_codes WHERE site_account_id=%s",(account["id"],)).fetchone()==("USED",)
                    assert conn.execute("SELECT balance,currency FROM cmv4_bank_accounts WHERE owner_uuid=%s",(owner,)).fetchone()==(0,"AR")
                with sqlite3.connect(authdb) as auth:
                    assert auth.execute("SELECT realname FROM authme WHERE username='nativeskinqa'").fetchone()==("NativeSkinQA",)
                print("SITE_NATIVE_LINK authenticated AuthMe /login -> private chat code -> full site session + identity/link in same PG",flush=True)

                upload(web,heads,png(64,("#cc8f70","#263754","#80aaa3")),True)
                upload(web,heads,png(32,("#521c56","#ea875e","#30593d")),False)
                expected(web.delete("/api/v6/account/skin",headers=heads),200)
                assert wait_file("owner-reset",15)==wait_file("observer-reset",15)=="true"
                print("SITE_NATIVE_RESET site DELETE accepted, empty reset delivered to self and observer",flush=True)
                state=expected(read_after_quiet(web,"/api/v6/account/skin"),200)
                assert state["linked"] and state["skin"] is None and state["gameSync"]["available"]
                with psycopg.connect(site_url,connect_timeout=10) as conn:
                    assert conn.execute("SELECT count(*) FROM cm_site_skins").fetchone()==(0,)
                print("SITE_NATIVE_RESET row absent; linked identity and game sync readiness retained",flush=True)
                good_inventory="/api/v6/admin/players/"+account["id"]+"/inventory"
                assert web.get(good_inventory).status_code==403
                native_status,native_view=get(bridgeport,"/api/v1/site/inventory",bridge,{"uuid":owner})
                print("SITE_NATIVE_OPERATOR_RAW", native_status, native_view.get("code","ok"), flush=True)
                view=expected(read_after_quiet(admin,good_inventory),200)["snapshot"]
                assert view["uuid"]==owner and view["readOnly"] and view["inventory"][0]["itemId"]=="minecraft:compass"
                assert view["ender"][0]["itemId"]=="minecraft:clock"
                assert get(feedport,"/api/v1/event")[0]==401
                for _ in range(10):
                    feedstatus,snapshot=get(feedport,"/api/v1/event",feed)
                    if feedstatus!=404:
                        break
                    time.sleep(1)
                assert feedstatus==200 and snapshot.get("schema")==1 and snapshot.get("data",{}).get("type")=="end_rift", (feedstatus,snapshot)
                print("SITE_NATIVE_ADMIN live inventory read-only and owner-only; event snapshot loopback",flush=True)

                (fixture/"done").touch()
                assert process.wait(timeout=45)==0
                assert "COPIMINE_SITE_NATIVE_FIXTURE PASS" in (out/"runtime.log").read_text(errors="replace")
        print("SITE_NATIVE PASS",flush=True)
    finally:
        if process and process.poll() is None:
            process.terminate()
            try: process.wait(timeout=20)
            except subprocess.TimeoutExpired: process.kill();process.wait()
        subprocess.run([pg/"pg_ctl","-D",data,"-m","fast","-w","stop"],env=env,stdout=subprocess.DEVNULL,check=True)


if __name__=="__main__":
    main()
