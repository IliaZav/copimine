import asyncio, time,uuid,io,os
from contextlib import contextmanager
from types import SimpleNamespace as NS
from PIL import Image
import psycopg
from psycopg.rows import dict_row
from backend import mapart as m
from fastapi import HTTPException
name=os.environ.get("COPIMINE_FIXTURE_DATABASE","")
if not name.startswith("cm_fixture_") or not name.replace("_","").isalnum():raise RuntimeError("Supply the name of an isolated cm_fixture_ database with the site and photo schema")
conn=psycopg.connect(dbname=name,row_factory=dict_row)
conn.execute("SET search_path TO copimine")
assert conn.info.dbname==name
for name in ("cm_site_users","cm_site_sessions","cm_photo_maps","cm_photo_map_review","cm_photo_projects","cm_photo_invites","cm_photo_limits","cm_photo_receipts"):
    conn.execute("CREATE TEMP TABLE "+name+" (LIKE copimine."+name+" INCLUDING ALL)")
from pathlib import Path
sql=(Path(__file__).resolve().parents[1]/"backend/mosaics.sql").read_text("utf8")
views=sql[sql.index("CREATE OR REPLACE VIEW"):]
conn.execute(views.replace("CREATE OR REPLACE VIEW","CREATE TEMP VIEW"))
conn.execute("CREATE TEMP TABLE fixture_users(id text,role text,email_verified int,minecraft_uuid text,enabled int,blocked_until_s int)")
conn.execute("CREATE TEMP TABLE fixture_sessions(user_id text,token_hash text,revoked_s int,expires_s bigint)")
conn.execute("ALTER TABLE pg_temp.cm_site_users RENAME TO unused_users")
conn.execute("ALTER TABLE pg_temp.cm_site_sessions RENAME TO unused_sessions")
conn.execute("ALTER TABLE pg_temp.fixture_users RENAME TO cm_site_users")
conn.execute("ALTER TABLE pg_temp.fixture_sessions RENAME TO cm_site_sessions")
uid=str(uuid.uuid4())
conn.execute("INSERT INTO cm_site_users VALUES ('tester','player',1,%s,1,0)",(uid,))
conn.execute("INSERT INTO cm_site_sessions VALUES ('tester','synthetic',0,%s)",(int(time.time())+600,))
@contextmanager
def tx():
    with conn.transaction():yield conn
user=dict(id="tester",role="player",minecraft_uuid=uid,email_verified=1)
request=NS(app=NS(state=NS(database=NS(transaction=tx))),state=NS(user=user,session=dict(token_hash='synthetic',reauth_s=int(time.time()))))
buf=io.BytesIO()
im=Image.new("RGB",(256,128),"red")
im.paste((50,200,30),(128,0,256,128))
im.save(buf,"PNG")
raw=buf.getvalue()
from deploy.photo_projects import projects
linked="""EXISTS(SELECT 1 FROM cm_site_users u WHERE u.minecraft_uuid=%s AND u.enabled=1 AND u.email_verified=1 AND u.blocked_until_s<=%s)"""
def game(who,code=None):
    return projects(conn,who,linked,int(time.time()),code)
a=m.store(request,user,uid,"Тест",2,1,raw)
assert not game(uid) and game(uid,a["id"]) is None
assert a["tiles"]==2
assert m.store(request,user,uid,"Тест",2,1,raw)["replay"]
assert m.gallery(request)["total"]==1
assert m.gallery(request)["stats"]==dict(waiting=1,samples=0,median_s=None)
assert not conn.execute("SELECT id FROM cm_photo_maps WHERE status='APPROVED'").fetchall()
p=Image.open(io.BytesIO(m.preview(request,a['id']).body))
assert p.width==256 and p.getpixel((1,1))!=p.getpixel((200,1))
user["minecraft_uuid"]=str(uuid.uuid4())
try:m.preview(request,a["id"]);raise AssertionError()
except HTTPException as e:assert e.status_code==403
user.update(minecraft_uuid=uid,role="owner")
async def post():return {"decision":"APPROVED"}
request.json=post
asyncio.run(m.moderate(request,a["id"]))
assert conn.execute("SELECT count(*) n FROM cm_photo_maps WHERE status='APPROVED'").fetchone()['n']==2
assert conn.execute("SELECT count(*) n FROM cm_photo_map_review").fetchone()['n']==2
print("PASS: scanner, two tiles, retry, owner isolation, gallery, palette preview, group approval, audit")
m.throttle=lambda *args:None
stats=m.gallery(request)["stats"]
assert stats["waiting"]==0 and stats["samples"]==1 and stats["median_s"]>=0
code=m.share(request,a["id"])["code"]
assert m.import_project(request,user,code)["replay"]
assert len(m.gallery(request)["photos"][0]["tiles"])==2
assert game(uid)[0]["id"]==a["id"]
assert [t["title"] for t in game(uid,a["id"])["parts"]]==["Тест · Р1 К1","Тест · Р1 К2"]
uid2=str(uuid.uuid4())
conn.execute("UPDATE cm_site_users SET minecraft_uuid=%s WHERE id='tester'",(uid2,))
user.update(minecraft_uuid=uid2,role="player")
assert game(uid2,a["id"]) is None
other=m.import_project(request,user,code)
assert other["tiles"]==2 and other["id"]==a["id"] and not other["replay"]
assert Image.open(io.BytesIO(m.preview(request,other["id"]).body)).tobytes()==p.tobytes()
gallery=m.gallery(request)
pair=game(uid2,a["id"])
assert len(pair["parts"])==2 and pair==game(uid2,gallery["photos"][0]["tiles"][1])
assert pair["parts"][0]["pixels"]!=pair["parts"][1]["pixels"]
assert gallery["total"]==0 and len(gallery["photos"])==1
assert gallery["photos"][0]["received"] and len(gallery["photos"][0]["tiles"])==2
assert conn.execute("SELECT count(*) n FROM cm_photo_maps").fetchone()["n"]==2
assert conn.execute("SELECT count(*) n FROM cm_photo_printable WHERE owner_uuid=%s AND status='APPROVED'",(uid2,)).fetchone()["n"]==2
assert not conn.execute("SELECT id FROM cm_photo_printable WHERE owner_uuid=%s",(uuid.uuid4(),)).fetchall()
try:m.share(request,a["id"]);raise AssertionError()
except HTTPException as e:assert e.status_code==404
assert m.import_project(request,user,code)["replay"]
assert conn.execute("SELECT count(*) n FROM cm_photo_receipts").fetchone()["n"]==1
conn.execute("UPDATE cm_photo_invites SET expires_s=1")
try:m.import_project(request,user,code);raise AssertionError()
except HTTPException as e:assert e.status_code==404
assert len(m.gallery(request)["photos"])==1
conn.execute("UPDATE cm_photo_maps SET status='ARCHIVED' WHERE id=%s",(gallery["photos"][0]["tiles"][1],))
assert not m.gallery(request)["photos"]
assert game(uid2,a["id"]) is None and not game(uid2)
assert not conn.execute("SELECT id FROM cm_photo_printable WHERE owner_uuid=%s",(uid2,)).fetchall()
try:m.preview(request,a["id"]);raise AssertionError()
except HTTPException as e:assert e.status_code==403
print("PASS: recipient link, game access, owner isolation, zero quota cost, retry, expiry and withdrawal")
big=m.store(request,user,uid2,"Панорама",16,16,raw)
user.update(role="owner")
asyncio.run(m.moderate(request,big["id"]))
import json
response=game(uid2,big["id"])
assert len(response["parts"])==256 and len(json.dumps(response).encode())<6*1024*1024
assert response["parts"][-1]["title"]=="Панорама · Р16 К16"
print("PASS: whole projects, fragment compatibility, access, order, 256 valid fragments in one bounded response")
conn.rollback()
