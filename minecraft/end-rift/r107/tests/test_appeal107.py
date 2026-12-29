"""Functional tests for the appeal form / contract; SQLite adapter is fixture-only."""
import asyncio, json, sqlite3, sys, types, uuid
from contextlib import contextmanager
from pathlib import Path
import pytest
SITE=Path(__file__).resolve().parents[1]/"site"
pkg=types.ModuleType("appeal107fixture");pkg.__path__=[str(SITE)];sys.modules[pkg.__name__]=pkg
security=types.ModuleType(pkg.__name__+".security")
class Refusal(Exception):
    def __init__(self,status,code,*extra):self.status,self.code=status,code
def fail(*a):raise Refusal(*a)
security.fail=fail;security.current_user=lambda r,*a,**k:r.state.user;security.throttle=lambda *a,**k:None
sys.modules[security.__name__]=security
from appeal107fixture import anticheat_appeals as api
class DB:
    sqlite=True
    def __init__(self):
        self.con=sqlite3.connect(":memory:");self.con.row_factory=sqlite3.Row
        self.con.execute("CREATE TABLE cm_launcher_bans(id TEXT PRIMARY KEY, source TEXT, mc_uuid TEXT, reason TEXT, active INTEGER)")
    @contextmanager
    def transaction(self):
        with self.con: yield self
    def execute(self,q,a=()):return self.con.execute(q.replace("%s","?"),a)
    def audit(self,*a,**kw): pass
U="c825f0f8-084e-4f2e-9166-cdccad9731f3"
class Request:
    def __init__(self,body):
        self.db=DB();self.app=types.SimpleNamespace(state=types.SimpleNamespace(database=self.db));self.body={"appealCode":"CM-AC-ABC654","comment":"Please review this test event",**body};self.state=types.SimpleNamespace(user={"id":"user-test","minecraft_name":"TestUser","minecraft_uuid":U,"name":"OtherDisplay"})
    async def json(self):return self.body
@pytest.mark.parametrize("consent,stored",[(None,0),(False,0),("true",0),(True,1)])
def test_submission(monkeypatch,consent,stored):
    api._SCHEMA_READY=False;r=Request({} if consent is None else {"consentTransferData":consent})
    def bridge(path,body):
        assert path.endswith("/fetch-scoped") and body["playerUuid"]==U and body["consentTransferData"] is bool(stored)
        return 200,{"ok":True,"schemaVersion":2,"scope":"diagnostics" if stored else "incident","dossier":{"appealCode":"CM-AC-ABC654","playerName":"TestUser","playerUuid":U,"createdAt":"2026-12-29T08:01:00Z","ruleCode":"test","reason":"test event","dimension":"overworld","posX":10,"posY":70,"posZ":20,"reportedMods":["example"],"unknownPrivateField":"never-copy"}}
    monkeypatch.setattr(api,"_bridge_call",bridge)
    out=asyncio.run(api.submit_appeal(r))
    row=r.db.execute("select * from cm_anticheat_appeals").fetchone();dto=json.loads(row["dossier_json"])
    assert out["ok"] and row["consent_transfer_data"]==stored and bool(row["consent_at_s"])==bool(stored)
    assert ("reportedMods" in dto)==bool(stored) and "unknownPrivateField" not in dto and dto["posX"]==10
def test_unlinked_not_fetched(monkeypatch):
    api._SCHEMA_READY=False;r=Request({});r.state.user["minecraft_uuid"]=""
    monkeypatch.setattr(api,"_bridge_call",lambda *a:pytest.fail("unlinked game account must not fetch"))
    with pytest.raises(Refusal):asyncio.run(api.submit_appeal(r))
def test_legacy_or_wrong_response_not_stored(monkeypatch):
    for response in [{"ok":True,"dossier":{}},{"ok":True,"schemaVersion":2,"scope":"incident","dossier":{"playerUuid":str(uuid.uuid4()),"appealCode":"CM-AC-ABC654"}}]:
        api._SCHEMA_READY=False;r=Request({});monkeypatch.setattr(api,"_bridge_call",lambda *a:(200,response))
        with pytest.raises(Refusal):asyncio.run(api.submit_appeal(r))
        assert not r.db.execute("select 1 from cm_anticheat_appeals").fetchone()
def test_form_optional():
    js=(SITE/"ac-appeals-20261229.js").read_text(encoding="utf-8")
    assert 'name="consentTransferData" required' not in js and 'consentTransferData: consent' in js and 'if (!consent)' not in js

@pytest.mark.parametrize("decision",["approved","rejected"])
def test_decision_is_idempotent_and_concurrent_safe(monkeypatch,decision):
    api._SCHEMA_READY=False;r=Request({});api.ensure_schema(r.db)
    r.db.execute("insert into cm_anticheat_appeals (id,appeal_code,user_id,player_name,player_uuid,comment,consent_transfer_data,consent_at_s,created_at_s) values (%s,%s,%s,%s,%s,'sample incident',0,0,1)",("t","CM-AC-ABC654","user-test","TestUser",U))
    calls=[];r.body={"decision":decision}
    def bridge(*args):calls.append(args);return (200,{"ok":True,"pardoned":True,"wasBanned":True})
    monkeypatch.setattr(api,"_bridge_call",bridge)
    for i in range(2): assert asyncio.run(api.admin_decide_appeal(r,"t"))["item"]["status"]==decision
    assert len(calls)==(1 if decision=="approved" else 0)
    r.body={"decision":"approved" if decision=="rejected" else "rejected"}
    with pytest.raises(Refusal) as e:asyncio.run(api.admin_decide_appeal(r,"t"))
    assert e.value.status==409

def test_record_only_contains_needed_incident_data():
    java=(SITE.parent/"src/me/copimine/fabric/anticheat/AppealDossier.java").read_text(encoding="utf-8-sig")
    assert '"posX"' in java and '"ruleCode"' in java and '"createdAt"' in java
    for private in [ 'root.add("behaviorTimeline60s"', 'root.add("recentFlags"', 'root.add("reportedMods"', 'setReadable(true, false)' ]: assert private not in java

def test_consent_data_from_user_is_bounded_and_opt_in(monkeypatch):
    for consent in [False,True]:
        api._SCHEMA_READY=False;r=Request({"consentTransferData":consent,"diagnostics":{"launcherVersion":"2.0.15","modIds":["example-mod","example-mod"],"unrequested":"never"}})
        monkeypatch.setattr(api,"_bridge_call",lambda *a:(200,{"ok":True,"schemaVersion":2,"scope":"diagnostics" if consent else "incident","dossier":{"appealCode":"CM-AC-ABC654","playerUuid":U,"ruleCode":"test","createdAt":"2026-12-29T08:01:00Z","dimension":"overworld","reason":"test","posX":0,"posY":70,"posZ":2}}))
        asyncio.run(api.submit_appeal(r))
        dossier=json.loads(r.db.execute("select dossier_json from cm_anticheat_appeals").fetchone()[0])
        if consent:assert dossier.get("playerProvided")=={"launcherVersion":"2.0.15","modIds":["example-mod"]}
        else:assert "playerProvided" not in dossier

def test_exact_case_launcher_id_only(monkeypatch):
    api._SCHEMA_READY=False;r=Request({});api.ensure_schema(r.db)
    r.db.execute("insert into cm_anticheat_appeals (id,appeal_code,user_id,player_name,player_uuid,comment,consent_transfer_data,consent_at_s,created_at_s) values (%s,%s,%s,%s,%s,'sample incident',0,0,1)",("t","CM-AC-ABC654","user-test","TestUser",U))
    marks=[("covered","game",U,"Foo [Код апелляции: CM-AC-ABC654]",1),("other","game",U,"Other [Код апелляции: CM-AC-DEF123]",1),("other-id","game",str(uuid.uuid4()),"Foo [Код апелляции: CM-AC-ABC654]",1),("other-source","site",U,"Foo [Код апелляции: CM-AC-ABC654]",1)]
    for row in marks:r.db.execute("INSERT INTO cm_launcher_bans VALUES(%s,%s,%s,%s,%s)",row)
    monkeypatch.setattr(api,"_bridge_call",lambda *a:(200,{"ok":True,"pardoned":True}))
    r.body={"decision":"approved"};res=asyncio.run(api.admin_decide_appeal(r,"t"))
    assert res["pardon"]["launcherBanId"]=="covered"
    assert dict(r.db.execute("SELECT id,active FROM cm_launcher_bans").fetchall())=={"covered":0,"other":1,"other-id":1,"other-source":1}
