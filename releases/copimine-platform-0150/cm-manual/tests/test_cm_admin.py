"""Real disposable loopback PostgreSQL; no payment-provider calls or live account data."""
from concurrent.futures import ThreadPoolExecutor
from dataclasses import replace
from getpass import getuser
from os import environ
from uuid import uuid4
import base64,hashlib,hmac,re

import psycopg
from cryptography.fernet import Fernet
from fastapi import HTTPException
from fastapi.testclient import TestClient
from psycopg import sql,errors
import pyotp
import pytest

from web.app import create_app
from web.cm_admin import Adjustments,Settings
from web.core import Config,digest,seconds
from web.migrate import migrate

KEY="a"*32
ORIGIN="http://localhost"
MAX=(1<<63)-1
AUDIT_SECRET="isolated-manual-cm-test-key-special-9876"
REASON="Локальная подтверждённая причина"


def code(status,operation):
    with pytest.raises(HTTPException) as e:
        operation()
    assert e.value.status_code==status,e.value


@pytest.fixture
def lab():
    port=environ.get("COPIMINE_CM_LOCAL_TEST_PORT","")
    if not re.fullmatch(r"[0-9]{5}",port):pytest.skip("require a disposable loopback test postgres")
    dsn=psycopg.conninfo.make_conninfo(host="127.0.0.1",port=port,dbname="postgres",user=getuser(),connect_timeout=3)
    suffix=uuid4().hex[:8]
    cfg=Config(dsn,"local-auth-secret-x"*3,ORIGIN,site_schema="cm_site_test_"+suffix,game_schema="cm_game_test_"+suffix,insecure=True)
    schema="cm_wallet_test_"+suffix
    now=seconds()
    get_id=lambda:str(uuid4())
    people=[]
    with psycopg.connect(dsn) as db:
        assert db.execute("SHOW listen_addresses").fetchone()[0]=="127.0.0.1"
        for name in (cfg.site_schema,cfg.game_schema,schema):
            db.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(name)))
    try:
        # Exact legacy table types/keys, including the legacy partial unique index.
        migrate(cfg)
        migrate(cfg)
        with cfg.db() as db:
            db.execute(sql.SQL("""CREATE TABLE {}(player_uuid TEXT PRIMARY KEY,player_name TEXT NOT NULL DEFAULT '',
                balance BIGINT NOT NULL DEFAULT 0 CHECK(balance>=0),created_at BIGINT NOT NULL DEFAULT 0,updated_at BIGINT NOT NULL DEFAULT 0)""").format(
                sql.Identifier(schema,"donation_accounts")))
            db.execute(sql.SQL("""CREATE TABLE {}(id TEXT PRIMARY KEY,player_uuid TEXT NOT NULL,delta BIGINT NOT NULL,
                balance_after BIGINT NOT NULL DEFAULT 0,reason TEXT NOT NULL DEFAULT '',actor TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT '',idempotency_key TEXT NOT NULL DEFAULT '',created_at BIGINT NOT NULL DEFAULT 0)""").format(
                sql.Identifier(schema,"donation_balance_ledger")))
            db.execute(sql.SQL("CREATE UNIQUE INDEX ux_donation_balance_ledger_idempotency ON {}(idempotency_key) WHERE idempotency_key<>''").format(
                sql.Identifier(schema,"donation_balance_ledger")))
            db.execute(sql.SQL("CREATE TABLE {}(sentinel integer NOT NULL)").format(sql.Identifier(cfg.game_schema,"cmv4_bank_accounts")))
            db.execute(sql.SQL("INSERT INTO {} VALUES(700)").format(sql.Identifier(cfg.game_schema,"cmv4_bank_accounts")))
            encryption=Fernet(base64.urlsafe_b64encode(hmac.new(cfg.secret.encode(),b"copimine-totp-encryption","sha256").digest()))
            for i,role in enumerate(("owner","admin","player","player")):
                token="synthetic_wallet_session_"+uuid4().hex
                p=dict(id=uuid4().hex,role=role,enabled=1,name=f"Fixture{i}",token_hash=digest(token),
                       minecraft_uuid=get_id(),minecraft_name=f"Player{i}",token=token,csrf=f"cm-csrf-{i}",otp=pyotp.random_base32())
                db.execute("""INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,role,created_s,updated_s,
                           minecraft_uuid,minecraft_name,email_verified,totp_secret) VALUES(%s,%s,%s,%s,'test-fixture',%s,%s,%s,%s,%s,1,%s)""",
                           (p["id"],p["name"],p["name"].lower(),p["name"],role,now,now,p["minecraft_uuid"],
                            p["minecraft_name"],encryption.encrypt(p["otp"].encode()).decode()))
                db.execute("""INSERT INTO cm_site_sessions(token_hash,user_id,csrf,created_s,expires_s,reauth_s)
                           VALUES(%s,%s,%s,%s,%s,%s)""",(p["token_hash"],p["id"],p["csrf"],now,now+3600,now))
                if i==2:
                    db.execute(sql.SQL("INSERT INTO {} VALUES(%s,%s,100,0,0)").format(sql.Identifier(schema,"donation_accounts")),
                               (p["minecraft_uuid"],p["minecraft_name"]))
                people.append(p)
        yield cfg,Settings(True,schema,"test-v1",AUDIT_SECRET),*people
    finally:
        with psycopg.connect(dsn) as db:
            for name in (cfg.site_schema,cfg.game_schema,schema):
                db.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(name)))


def apply(svc,staff,player,delta=20,key=KEY,reason=REASON,otp=None):
    return svc.adjust(staff,target_id=player["id"],target_uuid=player["minecraft_uuid"],target_name=player["minecraft_name"],
                      delta=delta,reason=reason,code=otp if otp is not None else pyotp.TOTP(staff["otp"]).now(),request_key=key)


def inspect(svc,player):
    with svc.cfg.db() as db:
        ledger=db.execute(sql.SQL("SELECT id,delta,balance_after,reason,source,idempotency_key FROM {} WHERE player_uuid=%s ORDER BY created_at,id").format(
            svc.wallet("donation_balance_ledger")),(player["minecraft_uuid"],)).fetchall()
        assert db.execute(sql.SQL("SELECT sentinel FROM {}").format(sql.Identifier(svc.cfg.game_schema,"cmv4_bank_accounts"))).fetchone()["sentinel"]==700
        return svc._balance(db,player["minecraft_uuid"],False),ledger


def test_parallel_retry_signed_immutable(lab):
    cfg,settings,owner,_,player,_=lab
    cm=Adjustments(cfg,settings)
    otp=pyotp.TOTP(owner["otp"]).now()
    with ThreadPoolExecutor(2) as ex:done=list(ex.map(lambda _:apply(cm,owner,player,otp=otp),range(2)))
    assert done[0]==done[1] and done[0]["balance_before"]==100 and done[0]["balance_after"]==120
    assert len(done[0]["signature"])==64 and "otp" not in done[0]
    value,ledger=inspect(cm,player)
    assert value==120 and len(ledger)==1 and ledger[0]["idempotency_key"]==done[0]["ledger_id"]
    assert cm.view(owner,"player2")[0]["balance"]==120
    code(409,lambda:apply(cm,owner,player,delta=21,otp=otp))
    code(409,lambda:apply(cm,owner,player,reason=REASON+" изменена",otp=otp))
    for stmt in ("UPDATE {} SET reason='synthetic altered reason'","DELETE FROM {}","TRUNCATE {}"):
        with pytest.raises(errors.InsufficientPrivilege):
            with cfg.db() as db:db.execute(sql.SQL(stmt).format(cm.journal))
    assert cm.view(owner)[1]==[done[0]]
    code(503,lambda:cm._verified(dict(done[0],balance_after=121)))


def test_roles_no_self_fresh_totp(lab):
    cfg,settings,owner,admin,player,_=lab
    cm=Adjustments(cfg,settings)
    code(403,lambda:apply(cm,player,player))
    code(403,lambda:apply(cm,admin,admin))
    code(403,lambda:apply(cm,admin,owner))
    invalid=("0" if pyotp.TOTP(admin["otp"]).now()[0]!="0" else "1")+pyotp.TOTP(admin["otp"]).now()[1:]
    code(403,lambda:apply(cm,admin,player,otp=invalid))
    with cfg.db() as db:db.execute("UPDATE cm_site_sessions SET reauth_s=0 WHERE user_id=%s",(owner["id"],))
    code(403,lambda:apply(cm,owner,player))
    assert inspect(cm,player)==(100,[])


def test_debit_insufficient_overflow_and_create_wallet(lab):
    cfg,settings,owner,admin,player,new=lab
    cm=Adjustments(cfg,settings)
    code(409,lambda:apply(cm,owner,player,delta=-101))
    code(409,lambda:apply(cm,owner,player,delta=MAX))
    d=apply(cm,owner,player,delta=-30)
    assert d["balance_after"]==70 and inspect(cm,player)[1][0]["delta"]==-30
    d=apply(cm,admin,new,delta=50)
    assert d["balance_after"]==50 and inspect(cm,new)[1][0]["delta"]==50


def test_fee_race_serializes_same_row_as_legacy_purchase(lab):
    cfg,settings,owner,_,player,_=lab
    cm=Adjustments(cfg,settings)
    def synthetic_existing_purchase():
        with cfg.db() as db:
            initial=cm._balance(db,player["minecraft_uuid"],True)
            db.execute(sql.SQL("UPDATE {} SET balance=%s WHERE player_uuid=%s").format(cm.wallet("donation_accounts")),
                       (initial-40,player["minecraft_uuid"]))
            db.execute(sql.SQL("""INSERT INTO {}
                (id,player_uuid,delta,balance_after,idempotency_key,reason,source) VALUES('fixture-order',%s,-40,%s,
                 'fixture-order','Synthetic legacy purchase','fixture')""").format(cm.wallet("donation_balance_ledger")),
                (player["minecraft_uuid"],initial-40))
    with ThreadPoolExecutor(2) as ex:
        fee=ex.submit(synthetic_existing_purchase)
        adjustment=ex.submit(apply,cm,owner,player,-30)
        fee.result()
        adjustment.result()
    current,ledger=inspect(cm,player)
    assert current==30 and sorted(row["delta"] for row in ledger)==[-40,-30]


def test_schema_proof_and_ledger_failure_block_money(lab):
    cfg,settings,owner,_,player,_=lab
    cm=Adjustments(cfg,settings)
    missing=Adjustments(cfg,replace(settings,schema="wrong_test_schema"))
    code(503,lambda:apply(missing,owner,player))
    with cfg.db() as db:
        db.execute(sql.SQL("DROP INDEX {}").format(sql.Identifier(settings.schema,"ux_donation_balance_ledger_idempotency")))
    code(503,lambda:apply(cm,owner,player))
    assert inspect(cm,player)==(100,[])
    with cfg.db() as db:
        db.execute(sql.SQL("CREATE UNIQUE INDEX ux_donation_balance_ledger_idempotency ON {}(idempotency_key) WHERE idempotency_key<>''").format(
            cm.wallet("donation_balance_ledger")))
        db.execute(sql.SQL("ALTER TABLE {} ADD CONSTRAINT fixture_reject_transaction CHECK (delta<0)").format(cm.wallet("donation_balance_ledger")))
    with pytest.raises(errors.CheckViolation):apply(cm,owner,player)
    assert inspect(cm,player)==(100,[]) and not cm.view(owner)[1]
    with cfg.db() as db:db.execute(sql.SQL("ALTER TABLE {} DROP CONSTRAINT fixture_reject_transaction").format(cm.wallet("donation_balance_ledger")))
    assert apply(cm,owner,player)["balance_after"]==120


def test_http_staff_ui_and_ar_stay_separate(lab):
    cfg,settings,owner,_,player,_=lab
    app=create_app(cfg,settings)
    client=TestClient(app,base_url=ORIGIN)
    assert client.get("/admin/cm").status_code in (401,403)
    client.cookies.set("cm_site_session",player["token"])
    assert client.get("/admin/cm").status_code==403
    client.cookies.set("cm_site_session",owner["token"])
    assert "Текущий баланс:" in client.get("/admin/cm?q="+player["minecraft_name"]).text
    fields=dict(csrf=owner["csrf"],key=KEY,target_id=player["id"],target_uuid=player["minecraft_uuid"],
        target_name=player["minecraft_name"],direction="add",amount="9",reason=REASON,totp=pyotp.TOTP(owner["otp"]).now())
    h={"Origin":ORIGIN}
    assert client.post("/action/cm-adjust",headers=h,data={**fields,"currency":"AR"}).status_code==400
    assert client.post("/action/cm-adjust",headers=h,data={**fields,"csrf":"bad"}).status_code==403
    ar={"csrf":owner["csrf"],"item_id":"apple","expected_price":"1","key":"b"*32,"pin":"1234"}
    assert "точка выдачи" in client.post("/action/purchase",headers=h,data=ar).text
    assert client.get("/api/player/donation/packs").status_code==404
    assert client.post("/action/cm-adjust",headers=h,data=fields,follow_redirects=False).status_code==303
    assert "109" in client.get("/admin/cm?q="+player["minecraft_name"]).text
    disabled=TestClient(create_app(cfg,Settings()),base_url=ORIGIN)
    disabled.cookies.set("cm_site_session",owner["token"])
    assert disabled.get("/admin/cm").status_code==503
