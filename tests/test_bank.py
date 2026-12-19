"""Bank contract using a disposable loopback PostgreSQL and synthetic game RPC."""
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import secrets
from uuid import uuid4

import psycopg
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict
import pytest
from fastapi import HTTPException

from web import bank
from web.core import Config,seconds

A = str(uuid4()); B = str(uuid4())
PIN = str(100000 + secrets.randbelow(900000))
NEXT_PIN = "000011" if PIN!="000011" else "000012"
A_USER = {"id":"fixture-a","name":"FixtureA","minecraft_uuid":A,"minecraft_name":"Alpha","email_verified":1}

GAME_DDL = """
CREATE TABLE cmv4_players(uuid text PRIMARY KEY,name text NOT NULL);
CREATE TABLE minecraft_account_links(minecraft_uuid text PRIMARY KEY,minecraft_name text,status text);
CREATE TABLE site_accounts(minecraft_uuid text,minecraft_name text,enabled integer);
CREATE TABLE cmv4_bank_accounts(account_id text PRIMARY KEY,owner_uuid text NOT NULL, owner_name text NOT NULL,
 account_type text NOT NULL,currency text NOT NULL,balance bigint NOT NULL CHECK(balance>=0),status text NOT NULL,
 version bigint NOT NULL,created_at bigint NOT NULL,updated_at bigint NOT NULL);
CREATE TABLE cmv4_bank_ledger(tx_id text PRIMARY KEY,account_id text,counterparty_account_id text, player_uuid text,
 tx_type text,amount bigint,balance_after bigint,idempotency_key text,status text,created_at bigint,actor text,details text);
CREATE TABLE cmv4_bank_transfers(tx_id text PRIMARY KEY,from_account_id text,to_account_id text,amount bigint,
 currency text,status text,idempotency_key text,created_at bigint,actor text,details text);
CREATE TABLE bank_pin_hashes(minecraft_uuid text PRIMARY KEY,site_account_id text,pin_hash text,must_change integer,created_at bigint,updated_at bigint);
CREATE TABLE account_lockouts(account_id text PRIMARY KEY,locked_until bigint);
CREATE TABLE temporary_pin_resets(id text PRIMARY KEY,minecraft_uuid text,site_account_id text,pin_hash text,delivery_blob text,
 expires_at bigint,used_at bigint,created_at bigint);
CREATE TABLE bank_account_pins(account_id text PRIMARY KEY,pin_hash text,must_change integer,created_at bigint,updated_at bigint,updated_by text);
CREATE TABLE artifact_items_catalog(item_id text PRIMARY KEY,category text,material text,display_name text,price_ar bigint,
 lore_json text,enabled boolean,supply_limit integer DEFAULT 0,per_player_limit integer DEFAULT 0);
CREATE TABLE artifact_purchases(purchase_id text PRIMARY KEY,unique_item_id text,player_uuid text,player_name text,
 item_id text,shop_id text,price_ar bigint,bank_tx_id text,idempotency_key text,status text,delivery_mode text,created_at bigint,updated_at bigint);
CREATE TABLE artifact_item_instances(unique_item_id text PRIMARY KEY,item_id text,owner_uuid text,purchase_id text,status text,
 repaired_count int,created_at bigint,updated_at bigint);
CREATE TABLE artifact_pending_deliveries(delivery_id text PRIMARY KEY,purchase_id text,unique_item_id text,player_uuid text,item_id text,
 status text,created_at bigint,updated_at bigint);
"""

def unready(*_args, **_kw):
    raise AssertionError("unexpected game RPC")

def test_pin_state_not_linked(monkeypatch):
    monkeypatch.setattr(bank,"economy",unready)
    assert bank.pin_state(None,{"id":"fixture","minecraft_uuid":"","email_verified":1}) == {"configured":False,"temporary":False}

@pytest.fixture
def pg(monkeypatch):
    dsn=os.environ.get("COPIMINE_TEST_DSN")
    if not dsn:pytest.skip("set COPIMINE_TEST_DSN to an empty, disposable localhost PostgreSQL")
    if conninfo_to_dict(dsn).get("host") not in {"localhost","127.0.0.1","::1"}:
        pytest.fail("Use only an explicitly supplied loopback PostgreSQL.")
    tag=secrets.token_hex(5)
    site="bank_site_"+tag;game="bank_game_"+tag
    cfg=Config(dsn=dsn,secret=secrets.token_urlsafe(48),origin="http://127.0.0.1",insecure=True,site_schema=site,game_schema=game)
    with psycopg.connect(dsn) as db:
        for schema in (site,game):
            db.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
        db.execute(sql.SQL("SET LOCAL search_path TO {}, pg_catalog").format(sql.Identifier(site)))
        db.execute((Path(__file__).parents[1]/"web/schema.sql").read_text())
        db.execute(sql.SQL("SET LOCAL search_path TO {}, pg_catalog").format(sql.Identifier(game)))
        db.execute(GAME_DDL)
        db.execute("INSERT INTO cmv4_players VALUES(%s,'Alpha'),(%s,'Beta')",(A,B))
        db.execute("INSERT INTO cmv4_bank_accounts VALUES(%s,%s,'Alpha','PLAYER','AR',10,'ACTIVE',0,0,0)",("ar:"+A,A))
        db.execute("INSERT INTO artifact_items_catalog VALUES('pickaxe','TOOLS','DIAMOND_PICKAXE','Кирка',3,%s,true,0,0)",(json.dumps(["Рабочая кирка"]),))
        db.execute("INSERT INTO artifact_items_catalog VALUES('rp_token','RP','PAPER','Пропуск',1,'[]',true,0,0)")
    calls=[]
    def authority(config,path,body=None,query=None):
        calls.append((path,body,query))
        if path=="health":return {"ok":True,"bank":True,"currency":"AR"}
        if path=="catalog":return {"items":[{"id":"pickaxe","name":"Кирка","price":3},{"id":"rp_token","name":"Пропуск","price":1}]}
        if path=="balance":
            with config.db() as db:
                row=db.execute(sql.SQL("SELECT balance FROM {} WHERE account_id=%s").format(config.game("cmv4_bank_accounts")),("ar:"+query["uuid"],)).fetchone()
            return {"uuid":query["uuid"],"balance":row["balance"] if row else 0,"currency":"AR"}
        if path=="claims":return {"uuid":query["uuid"],"claims":[{"deliveryId":"fixture-order","itemId":"pickaxe","status":"PENDING","createdAt":7}]}
        if path=="history":return {"uuid":query["uuid"],"entries":[{"txId":"DEPOSIT_fixture","type":"DEPOSIT","amount":1,"balanceAfter":10,"createdAt":7}]}
        if path=="transfer":return {"ok":True,"txId":"fixture-native","amount":body["amount"],"balance":7,"idempotent":False}
        raise AssertionError(path)
    monkeypatch.setattr(bank,"economy",authority)
    try:yield cfg,calls
    finally:
        with psycopg.connect(dsn) as db:
            for schema in (site,game):
                db.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))

def expect_error(status,operation):
    with pytest.raises(HTTPException) as exc:operation()
    assert exc.value.status_code==status

def test_pin_lifecycle_and_schema(pg):
    cfg,_=pg
    assert not bank.pin_state(cfg,A_USER)["configured"]
    bank.set_pin(cfg,A_USER,PIN,"")
    assert bank.pin_state(cfg,A_USER)=={"configured":True,"temporary":False}
    expect_error(403,lambda:bank.set_pin(cfg,A_USER,NEXT_PIN,None))
    expect_error(403,lambda:bank.set_pin(cfg,A_USER,NEXT_PIN,"000000"))
    with cfg.db() as db:
        row=db.execute(sql.SQL("SELECT pin_hash,must_change FROM {} WHERE minecraft_uuid=%s").format(cfg.game("bank_pin_hashes")),(A,)).fetchone()
        assert row["pin_hash"].startswith("pbkdf2_sha256$260000$") and row["pin_hash"]!=PIN
        db.execute("UPDATE bank_pin_hashes SET must_change=1 WHERE minecraft_uuid=%s",(A,))
        db.execute("INSERT INTO temporary_pin_resets VALUES('temp-pin-fixture',%s,%s,%s,'',%s,%s,%s)",
                   (A,A_USER["id"],row["pin_hash"],seconds()+180,seconds(),seconds()))
    expect_error(403,lambda:bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"fixture-purchase"))
    bank.set_pin(cfg,A_USER,NEXT_PIN,PIN)
    assert not bank.pin_state(cfg,A_USER)["temporary"]

def test_wallet_and_catalog_are_native(pg):
    cfg,calls=pg
    assert bank.catalog(cfg)==[{"id":"pickaxe","name":"Кирка","description":"Рабочая кирка","price":3,"category":"TOOLS","material":"DIAMOND_PICKAXE"}]
    wallet=bank.wallet(cfg,A_USER)
    assert wallet["balance"]==10 and wallet["status"]=="ACTIVE"
    assert wallet["history"][0]["txId"]=="DEPOSIT_fixture" and wallet["orders"][0]["deliveryId"]=="fixture-order"
    for path,body,query in calls:
        if path in {"balance","history","claims"}: assert query["uuid"]==A

def test_transfer_keeps_native_authority_and_key(pg):
    cfg,calls=pg
    bank.set_pin(cfg,A_USER,PIN,None)
    key="wallet-receipt-1"
    one=bank.transfer(cfg,A_USER,"beta",3,PIN,key)
    two=bank.transfer(cfg,A_USER,"Beta",3,PIN,key)
    assert one["txId"]==two["txId"]=="fixture-native"
    writes=[row for path,row,_ in calls if path=="transfer"]
    assert writes[0]==writes[1] and writes[0]["fromUuid"]==A and writes[0]["toUuid"]==B and writes[0]["amount"]==3
    assert one["idempotencyKey"]==key
    with cfg.db() as db:assert db.execute("SELECT balance FROM cmv4_bank_accounts").fetchone()["balance"]==10

def test_purchase_atomic_and_repeat_safe(pg):
    cfg,_=pg
    bank.set_pin(cfg,A_USER,PIN,None)
    expect_error(409,lambda:bank.purchase(cfg,A_USER,"pickaxe",2,PIN,"changed-price-fixture"))
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        a,b=list(pool.map(lambda _:bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"purchase-once-fixture"),range(2)))
    assert a["deliveryId"]==b["deliveryId"] and a["purchaseId"]==b["purchaseId"]
    assert sorted([a["idempotent"],b["idempotent"]])==[False,True]
    expect_error(409,lambda:bank.purchase(cfg,A_USER,"pickaxe",4,PIN,"purchase-once-fixture"))
    with cfg.db() as db:
        balances={row["account_id"]:row["balance"] for row in db.execute("SELECT account_id,balance FROM cmv4_bank_accounts")}
        assert balances=={"ar:"+A:7,"PRESIDENT_BUDGET":3}
        assert db.execute("SELECT count(*) AS n FROM artifact_pending_deliveries").fetchone()["n"]==1
        joined=db.execute("""SELECT p.player_uuid,i.owner_uuid,d.player_uuid AS delivery_owner,
            p.status AS purchase_status,i.status AS instance_status,d.status AS delivery_status
            FROM artifact_purchases p JOIN artifact_item_instances i USING(purchase_id,unique_item_id,item_id)
            JOIN artifact_pending_deliveries d USING(purchase_id,unique_item_id,item_id)""").fetchone()
        assert joined=={"player_uuid":A,"owner_uuid":A,"delivery_owner":A,"purchase_status":"PENDING_DELIVERY",
                        "instance_status":"PENDING_DELIVERY","delivery_status":"PENDING"}
        assert db.execute("SELECT count(*) AS n FROM cmv4_bank_ledger").fetchone()["n"]==2
        db.execute("UPDATE cmv4_bank_accounts SET status='FROZEN' WHERE account_id=%s",("ar:"+A,))
    expect_error(409,lambda:bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"frozen-wallet-fixture"))

def test_offline_fails_closed(pg,monkeypatch):
    cfg,_=pg
    monkeypatch.setattr(bank,"economy",lambda *_args,**_kw:{"ok":True,"bank":False,"currency":"AR"})
    expect_error(503,lambda:bank.catalog(cfg))
    expect_error(503,lambda:bank.wallet(cfg,A_USER))
    expect_error(503,lambda:bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"offline-fixture-key"))
    with cfg.db() as db:assert db.execute("SELECT count(*) AS n FROM artifact_purchases").fetchone()["n"]==0

def test_legacy_pin_migration_does_not_override_canonical(pg):
    cfg,_=pg
    salt="f"*32
    legacy="pbkdf2_sha256$260000$"+salt+"$"+hashlib.pbkdf2_hmac("sha256",PIN.encode(),salt.encode(),260_000).hex()
    with cfg.db() as db:
        db.execute("INSERT INTO bank_account_pins VALUES(%s,%s,0,0,0,'legacy')",("ar:"+A,legacy))
    assert bank.pin_state(cfg,A_USER)["configured"]
    expect_error(403,lambda:bank.set_pin(cfg,A_USER,NEXT_PIN,None))
    bank.set_pin(cfg,A_USER,NEXT_PIN,PIN)
    with cfg.db() as db:db.execute("UPDATE bank_account_pins SET pin_hash=%s WHERE account_id=%s",(legacy,"ar:"+A))
    expect_error(403,lambda:bank.transfer(cfg,A_USER,"Beta",1,PIN,"old-credential-fixture"))
    assert bank.transfer(cfg,A_USER,"Beta",1,NEXT_PIN,"new-credential-fixture")["ok"]
    with cfg.db() as db:db.execute("INSERT INTO account_lockouts VALUES(%s,%s)",("bank-pin:"+A,seconds()+120))
    expect_error(429,lambda:bank.transfer(cfg,A_USER,"Beta",1,NEXT_PIN,"locked-credential-fixture"))

def test_delivery_database_error_rolls_back_purchase(pg):
    cfg,_=pg
    bank.set_pin(cfg,A_USER,PIN,"")
    with cfg.db() as db:
        db.execute("ALTER TABLE artifact_pending_deliveries ADD CONSTRAINT fixture_disabled CHECK(status<>'PENDING')")
    expect_error(503,lambda:bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"rollback-delivery-fixture"))
    with cfg.db() as db:
        assert db.execute("SELECT balance FROM cmv4_bank_accounts WHERE account_id=%s",("ar:"+A,)).fetchone()["balance"]==10
        assert db.execute("SELECT count(*) AS n FROM cmv4_bank_ledger").fetchone()["n"]==0
        assert db.execute("SELECT count(*) AS n FROM artifact_purchases").fetchone()["n"]==0
        assert db.execute("SELECT count(*) AS n FROM cm_site_receipts").fetchone()["n"]==0
        db.execute("ALTER TABLE artifact_pending_deliveries DROP CONSTRAINT fixture_disabled")
    assert bank.purchase(cfg,A_USER,"pickaxe",3,PIN,"rollback-delivery-fixture")["balanceAfter"]==7

def test_recent_verified_link_resolves_without_old_game_census(pg):
    cfg,calls=pg
    bank.set_pin(cfg,A_USER,PIN,"")
    with cfg.db() as db:
        db.execute("DELETE FROM cmv4_players WHERE uuid=%s",(B,))
        db.execute("INSERT INTO minecraft_account_links VALUES(%s,'Beta','LINKED')",(B,))
        db.execute("INSERT INTO site_accounts VALUES(%s,'beta',1)",(B,))
    bank.transfer(cfg,A_USER,"beta",1,PIN,"verified-link-fixture")
    body=[body for method,body,_ in calls if method=="transfer"][-1]
    assert body["toUuid"]==B and body["toName"]=="Beta"
    with cfg.db() as db:db.execute("INSERT INTO cmv4_players VALUES(%s,'Beta')",(str(uuid4()),))
    expect_error(409,lambda:bank.transfer(cfg,A_USER,"Beta",1,PIN,"conflicting-name-fixture"))
    assert len([1 for method,_,_ in calls if method=="transfer"])==1

def test_online_game_identity_is_a_read_only_fallback(pg,monkeypatch):
    cfg,calls=pg
    bank.set_pin(cfg,A_USER,PIN,"")
    with cfg.db() as db:db.execute("DELETE FROM cmv4_players WHERE uuid=%s",(B,))
    monkeypatch.setattr(bank,"native",lambda _cfg,path:{"onlinePlayers":[{"name":"Beta","uuid":B}]} if path=="status" else unready())
    assert bank.transfer(cfg,A_USER,"Beta",1,PIN,"native-online-fixture")["ok"]
    assert [body for method,body,_ in calls if method=="transfer"][-1]["toUuid"]==B


def test_plain_catalog_uses_game_metadata_without_legacy_markup():
    assert bank.item_text("&6Змей Горыныч") == "Змей Горыныч"
    assert bank.item_text("§7Урон &#add6deпосле &x&1&2&3&4&5&6критического удара") == "Урон после критического удара"
    assert bank.item_text("Камень & руда") == "Камень & руда"
    assert bank.item_text("&Zне код") == "&Zне код"
