"""Fresh local-only PostgreSQL + exact Fabric JAR + Website fixture; no production DB argument."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import zipfile


def port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pg-bin", required=True, type=Path)
    parser.add_argument("--site-tree", required=True, type=Path)
    parser.add_argument("--jar", type=Path, help="Defaults to the built copimine release JAR")
    args = parser.parse_args()
    pg_bin, site = args.pg_bin.resolve(), args.site_tree.resolve()
    if (site / ".env").exists():
        parser.error("Use a clean site source snapshot without .env or production configuration")
    repo = Path(__file__).resolve().parents[4]
    build = repo / "build/fabric-26.4"
    self_dir = Path(__file__).resolve().parent
    jdk = Path(os.environ["JAVA_HOME"]).resolve() / "bin"
    release = (args.jar or build / "CopiMine-26.4-preview.jar").resolve()
    out = Path(tempfile.mkdtemp(prefix="copimine-physical-shop-"))
    print(f"PHYSICAL_SHOP_SHA {hashlib.sha256(release.read_bytes()).hexdigest()} {out}", flush=True)

    dbport, gameport = port(), port()
    pw, bank_pw = secrets.token_hex(18), secrets.token_hex(18)
    password = out / "init.password"
    password.touch(mode=0o600)
    password.write_text(pw + "\n")
    data = out / "data"
    env = os.environ | {"COPIMINE_FEED_PORT": "0"}
    for key in ["COPIMINE_WEBHOOK_URL", "COPIMINE_WEBHOOK_SECRET", "COPIMINE_PRIVATE_TOKEN",
                "COPIMINE_ECONOMY_TOKEN", "COPIMINE_ECONOMY_PORT"]:
        env.pop(key, None)
    root_url = f"postgresql://fixture_user:{pw}@127.0.0.1:{dbport}/postgres"
    env["TEST_POSTGRES_URL"] = root_url
    os.environ["TEST_POSTGRES_URL"] = root_url
    os.environ["COPIMINE_ADMIN_DATA"] = str(out / "website-data")
    os.environ["COPIMINE_GAME_ROOT"] = str(out / "synthetic-project")
    os.environ.setdefault("PSYCOPG_IMPL", "python")
    sys.path[:0] = [str(site), str(site / "tests"), str(site / "fixture_deps")]
    import psycopg
    from psycopg import sql
    import pytest
    from test_postgres_economy import pg, checkout, make_player, fund, transfer

    subprocess.run([pg_bin / "initdb", "-D", data, "-U", "fixture_user", "--auth-local=trust",
                    "--auth-host=scram-sha-256", "--pwfile", password, "--no-locale", "-E", "UTF8"],
                   check=True, stdout=subprocess.DEVNULL, env=env)
    password.unlink()
    subprocess.run([pg_bin / "pg_ctl", "-D", data, "-l", out / "postgres.log", "-w",
                    "-o", f"-h 127.0.0.1 -p {dbport} -c unix_socket_directories=''", "start"],
                   check=True, stdout=subprocess.DEVNULL, env=env)

    def verify(pg_site, who, other, bought, note_serial):
        with pg_site.auth_conn() as db:
            row = db.execute("SELECT d.status AS delivery,p.status AS purchase,p.delivery_mode,i.status AS item FROM artifact_pending_deliveries d "
                             "JOIN artifact_purchases p ON p.purchase_id=d.purchase_id AND p.unique_item_id=d.unique_item_id "
                             "JOIN artifact_item_instances i ON i.unique_item_id=d.unique_item_id AND i.purchase_id=d.purchase_id "
                             "WHERE d.delivery_id=%s", (bought["deliveryId"],)).fetchone()
            assert tuple(row.values()) == ("DELIVERED", "DELIVERED", "INVENTORY", "ACTIVE"), row
            note = db.execute("SELECT holder,amount,status FROM cmv4_ar_notes WHERE serial=%s", (note_serial,)).fetchone()
            assert note["holder"] == who["minecraft_uuid"] and int(note["amount"]) == 1 and note["status"] == "SPENT", note
            entries = db.execute("SELECT count(*) AS n FROM cmv4_bank_ledger WHERE tx_id=%s",
                                 ("deposit:" + note_serial,)).fetchone()
            assert entries["n"] == 1, entries
        account = pg_site.ar_shop_account_sync(who)
        assert account["balance"] == 461 and account["orders"][0]["status"] == "DELIVERED"
        assert not account["orders"][0]["claimable"] and not pg_site.ar_shop_account_sync(other)["orders"]
        replay = checkout(pg_site, who, ["miner_pickaxe"], 40, "physical-shop-checkout")
        assert replay["idempotent"] and replay["items"][0]["purchaseId"] == bought["purchaseId"]
        transfer(pg_site, who, other["minecraft_name"], 1, "physical-shop-transfer")
        assert pg_site.ar_shop_account_sync(who)["balance"] == 460
        assert pg_site.ar_shop_account_sync(other)["balance"] == 1
        print("PHYSICAL_SHOP_SQL_SITE PASS DELIVERED/ACTIVE, SPENT 1 AR, checkout reused original serial, transfer balances 460/1", flush=True)

    try:
        version = subprocess.run([pg_bin / "postgres", "--version"], check=True, capture_output=True, text=True)
        print(version.stdout.strip(), flush=True)
        with psycopg.connect(root_url) as db:
            db.execute(sql.SQL("CREATE ROLE copimine_fabric_bank LOGIN PASSWORD {}").format(sql.Literal(bank_pw)))
            for migration in ["20260611_001_copimine_v4_postgres.sql", "20260611_002_copimine_artifacts.sql",
                              "20261217_018_platform_bank_safety.sql", "20261218_019_fabric_pickup.sql"]:
                db.execute((repo / "db/migrations" / migration).read_text(encoding="utf-8"))
            db.commit()

        with pytest.MonkeyPatch.context() as monkeypatch:
            gen = pg.__wrapped__(out, monkeypatch)
            pg_site = next(gen)
            try:
                owner = make_player(pg_site, "FixtureShopBuy")
                other = make_player(pg_site, "FixtureShopOther")
                fund(pg_site, owner, 500)
                fund(pg_site, other, 0)
                canonical = "miner_pickaxe"
                monkeypatch.setattr(pg_site, "ar_catalog_snapshot_sync", lambda: {
                    "byId": {canonical: {"item_id": canonical, "display_name": "Fixture Pickaxe",
                                           "price_ar": 40, "enabled": True, "category": "TOOLS"}}})
                bought, = checkout(pg_site, owner, [canonical], 40, "physical-shop-checkout")["items"]
                assert pg_site.ar_shop_account_sync(owner)["orders"][0]["claimable"]
                print("PHYSICAL_SHOP_WEBSITE checkout committed, one claimable miner_pickaxe", flush=True)

                server = out / "server"
                classes = out / "classes"
                classes.mkdir()
                mods = server / "mods"
                mods.mkdir(parents=True)
                config = server / "config/copimine"
                config.mkdir(parents=True)
                secret = config / "economy.properties"
                secret.touch(mode=0o600)
                secret.write_text(f"enabled=true\njdbcUrl=jdbc:postgresql://127.0.0.1:{dbport}/postgres\n"
                                  f"user=copimine_fabric_bank\npassword={bank_pw}\n")
                with psycopg.connect(f"postgresql://copimine_fabric_bank:{bank_pw}@127.0.0.1:{dbport}/postgres") as restricted:
                    role = restricted.execute("SELECT rolsuper,rolcreatedb,rolcreaterole FROM pg_roles WHERE rolname=current_user").fetchone()
                    assert role == (False, False, False), role
                    assert not restricted.execute("SELECT has_table_privilege('copimine.site_accounts','SELECT')").fetchone()[0]

                for name in ("server.jar", "fabric-server-launch.jar", "libraries"):
                    (server / name).symlink_to(build / name)
                shutil.copyfile(release, mods / "CopiMine.jar")
                deps = out / "deps"
                deps.mkdir()
                for path in (build / "server.jar", build / "fabric-api-0.169.4+26.4.jar"):
                    with zipfile.ZipFile(path) as archive:
                        for item in archive.namelist():
                            if item.startswith("META-INF/") and item.endswith(".jar"):
                                archive.extract(item, deps)
                cp = os.pathsep.join(map(str, [*deps.rglob("*.jar"), *(build / "libraries").rglob("*.jar"), release]))
                subprocess.run([jdk / "javac", "-proc:none", "-cp", cp, "-d", classes, self_dir / "ShopFixture.java"], check=True)
                subprocess.run([jdk / "jar", "cf", mods / "test-only-shop.jar", "-C", classes, ".",
                                "-C", self_dir, "fabric.mod.json"], check=True)
                (server / "eula.txt").write_text("eula=true\n")
                (server / "server.properties").write_text(f"""online-mode=true
enforce-secure-profile=true
server-ip=127.0.0.1
server-port={gameport}
enable-rcon=false
enable-query=false
enable-status=false
level-name=fixture-flat
level-type=minecraft:flat
generate-structures=false
view-distance=5
simulation-distance=5
""")
                properties = {"owner": owner["minecraft_uuid"], "other": other["minecraft_uuid"],
                              "purchase": bought["purchaseId"], "delivery": bought["deliveryId"],
                              "serial": bought["uniqueItemId"]}
                log = out / "runtime.log"
                with log.open("wb") as stream:
                    subprocess.run([jdk / "java", "-Xmx1500m", "-Dcopimine.test.shop=true",
                                    *[f"-Dfixture.{k}={v}" for k, v in properties.items()],
                                    "-jar", "fabric-server-launch.jar", "nogui"],
                                   cwd=server, env=env, stdout=stream, stderr=subprocess.STDOUT, timeout=160, check=True)
                result = log.read_text(errors="replace")
                marker = re.search(r"COPIMINE_SHOP_FIXTURE PASS .*noteSerial=([a-f0-9-]{36})", result)
                assert marker, result[-9500:]
                for line in result.splitlines():
                    if "COPIMINE_SHOP_FIXTURE" in line:print(line)
                verify(pg_site, owner, other, bought, marker.group(1))
            finally:
                gen.close()
    finally:
        subprocess.run([pg_bin / "pg_ctl", "-D", data, "-m", "fast", "-w", "stop"],
                       stdout=subprocess.DEVNULL, env=env, check=False)

if __name__ == "__main__":
    main()
