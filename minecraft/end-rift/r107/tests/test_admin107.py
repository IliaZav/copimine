"""Typed site contracts. Synthetic roles/DB/native response; world mutation itself has a separate real Fabric test."""
import asyncio, importlib, sqlite3, sys, types, uuid
from contextlib import contextmanager
from pathlib import Path
import pytest
pkg=types.ModuleType("admin107fixture");pkg.__path__=[str(Path(__file__).resolve().parents[1]/"site")];sys.modules[pkg.__name__]=pkg
security=types.ModuleType(pkg.__name__+".security")
class Refusal(Exception):
 def __init__(self,status,code,*extra):self.status,self.code=status,code
def fail(*a):raise Refusal(*a)
def check(r,permission,fresh=False):
 if permission not in security.PERMISSIONS.get(r.actor.get("role"),[]):fail(403,"role","")
 if fresh and not r.fresh:fail(401,"reauth","")
 return r.actor
security.current_user=check;security.fail=fail;security.throttle=lambda *a:None
security.PERMISSIONS={"moderator":["players.moderate"],"owner":["players.moderate","server.manage","server.monitor"]}
sys.modules[security.__name__]=security;native=types.ModuleType(pkg.__name__+".native");native.call=lambda *args:None
sys.modules[native.__name__]=native
api=importlib.import_module("admin107fixture.admin_console")
A="00000000-0000-4000-8000-000000000101";B="00000000-0000-4000-8000-000000000103"
class Req:
 def __init__(self,body=None):
  self.actor={"id":"audited","role":"owner","minecraft_uuid":A}
  self.fresh=True;self.body=body or {};self.app=types.SimpleNamespace(state=types.SimpleNamespace(database=self));self.log=[]
  self.c=sqlite3.connect(":memory:");self.c.row_factory=sqlite3.Row;self.c.execute("create table cm_site_users(id text,role text,minecraft_uuid text)")
 async def json(self):return self.body
 def audit(self,actor,verb,*arg,**kw):self.log.append(verb)
 @contextmanager
 def transaction(self):yield self
 def execute(self,q,a):return self.c.execute(q.replace("%s","?"),a)
def catalog():return {"ok":True,"operations":[{"id":"difficulty","permission":"server.manage","available":True},{"id":"warn","permission":"players.moderate","available":True}]}
def test_catalog_filtered(monkeypatch):
 r=Req();r.actor["role"]="moderator";monkeypatch.setattr(api,"_typed_call",lambda *a:catalog());assert [x["id"] for x in api.admin_action_catalog(r)["operations"]]==["warn"]
def test_no_fresh_no_operation(monkeypatch):
 r=Req();r.fresh=False;monkeypatch.setattr(api,"_typed_call",lambda *a:pytest.fail())
 with pytest.raises(Refusal) as e:asyncio.run(api.admin_action_request("apply",r))
 assert e.value.status==401
def test_typed_no_authority_from_request(monkeypatch):
 r=Req({"operation":"difficulty","role":"owner"});monkeypatch.setattr(api,"_typed_call",lambda *a:pytest.fail())
 with pytest.raises(Refusal) as e:asyncio.run(api.admin_action_request("prepare",r))
 assert e.value.status==400
def test_apply_audited_no_substitute_actor(monkeypatch):
 r=Req({"operation":"difficulty","value":"normal","confirmation":"fixture"});calls=[]
 def send(p):calls.append(p);return catalog() if p["phase"]=="catalog" else {"ok":True}
 monkeypatch.setattr(api,"_typed_call",send);asyncio.run(api.admin_action_request("apply",r))
 assert calls[-1]["siteId"]=="p_"+__import__("hashlib").sha256(b"copimine-site-principal-v1\x00audited").hexdigest() and calls[-1]["actorUuid"]==A and r.log==["console.typed.requested","console.typed.applied"]
def test_no_peer_moderation(monkeypatch):
 r=Req({"operation":"warn","targetUuid":B,"note":"test"});r.actor["role"]="moderator";r.c.execute("insert into cm_site_users values (?,?,?)",("another","moderator",B))
 monkeypatch.setattr(api,"_typed_call",lambda p:catalog() if p["phase"]=="catalog" else pytest.fail())
 with pytest.raises(Refusal) as e:asyncio.run(api.admin_action_request("prepare",r))
 assert e.value.status==403
def test_unknown_native_never_reports_online(monkeypatch):
 r=Req();monkeypatch.setattr(api,"_bridge_request",lambda *a:(503,{}));monkeypatch.setattr(api.native,"call",lambda *a:{})
 assert api.console_telemetry(r)["online"] is False
