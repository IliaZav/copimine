#!/usr/bin/env python3
"""Restored local web smoke: REAL FastAPI/PostgreSQL/SMTP sockets; STRICT FAKE Fabric."""
import base64, contextlib, hashlib, hmac, io, json, os, re, secrets, socket, socketserver, subprocess, sys
import tempfile, threading, time, uuid
from email import policy
from email.parser import BytesParser
from html.parser import HTMLParser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import httpx
import psycopg
import pyotp
from cryptography.fernet import Fernet
from PIL import Image
from psycopg import sql
from psycopg.rows import dict_row

ROOT=Path(__file__).resolve().parents[1]
PG=Path(os.environ.get("CPM_QA_PG_HOME","/tmp/copimine-qa-resume/pg/usr")).resolve()
MIG=Path(os.environ.get("CPM_QA_GAME_MIGRATIONS",ROOT.parent/"ar-review-0143/repo/db/migrations")).resolve()
PYQA=Path(os.environ.get("CPM_QA_PY_DEPS","/tmp/copimine-qa-resume/py")).resolve()
HOST="127.0.0.1"
LOGIN="fixture-copimine-password-496"
MAIL="player@example.invalid"
PLAYER,ADMIN,OWNER,NO_MFA="SmokePlayer","SmokeOperator","SmokeOwner","SmokeNoMfa"
A,B,C=[str(uuid.UUID(int=i)) for i in (7801,7802,7803)]
ROSTER={A:PLAYER,B:ADMIN,C:OWNER}
SESSION="cm_site_session"

def require(ok, label):
    if not ok: raise AssertionError(label)
def expect(r, status, label):
    require(r.status_code==status,f"{label}: expected {status}, got {r.status_code}")
def auth_boundary(r, label):
    expect(r,303,label)
    require(r.headers.get("location")=="/login",label+" login redirect")
def dbs(dsn):
    return psycopg.connect(dsn,connect_timeout=2,row_factory=dict_row)
def rows(dsn,q,p=()):
    with dbs(dsn) as db:return (db.execute(q,p) if p else db.execute(q)).fetchall()
def port():
    with socket.socket() as s:s.bind((HOST,0));return s.getsockname()[1]
def sha_file(path):return hashlib.sha256(path.read_bytes()).digest()

def fingerprint():
    digest=hashlib.sha256()
    for p in sorted([*(ROOT/"web").glob("*.py"),ROOT/"web/schema.sql",*(ROOT/"templates").glob("*.html")]):
        digest.update(p.relative_to(ROOT).as_posix().encode()+b"\x00"+sha_file(p))
    return digest.hexdigest()

@contextlib.contextmanager
def process(args,log,**kw):
    with log.open("wb") as fd:
        proc=subprocess.Popen([str(v) for v in args],stdout=fd,stderr=subprocess.STDOUT,**kw)
        try:yield proc
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:proc.wait(6)
                except subprocess.TimeoutExpired:proc.kill();proc.wait(6)

def ready(check,proc,label):
    end=time.monotonic()+14
    while proc.poll() is None and time.monotonic()<end:
        try:
            if check():return
        except (OSError,httpx.TransportError,psycopg.OperationalError):pass
        time.sleep(.09)
    raise RuntimeError(label+" did not become ready in the disposable fixture")

class SMTP(socketserver.StreamRequestHandler):
    def send(self,s):self.wfile.write(s+b"\r\n")
    def handle(self):
        self.request.settimeout(5);self.send(b"220 loopback.invalid SMTP sink");to=None
        while line:=self.rfile.readline(4096):
            key=line.upper()
            if key.startswith((b"EHLO ",b"HELO ")):self.send(b"250 loopback.invalid")
            elif key.startswith(b"MAIL FROM:"):self.send(b"250 sender")
            elif key.startswith(b"RCPT TO:"):
                m=re.match(rb"RCPT TO:<([a-z0-9._+-]+@example\.invalid)>",line,re.I)
                if not m:self.server.errors.append("non-fixture SMTP recipient");self.send(b"550 only fixture");continue
                to=m[1].decode();self.send(b"250 recipient")
            elif key==b"DATA\r\n" and to:
                self.send(b"354 end with dot");data=bytearray()
                while item:=self.rfile.readline(8192):
                    if item==b".\r\n":break
                    if item.startswith(b".."):item=item[1:]
                    data.extend(item)
                    if len(data)>65536:self.send(b"552 too large");return
                self.server.messages.append((to,bytes(data)));self.send(b"250 captured locally")
            elif key==b"QUIT\r\n":self.send(b"221 bye");return
            elif key==b"RSET\r\n":to=None;self.send(b"250 reset")
            else:self.send(b"500 unsupported")

class Fake(BaseHTTPRequestHandler):
    def log_message(self,*_):pass
    def reply(self,status,data):
        body=json.dumps(data).encode();self.send_response(status);self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(body)));self.end_headers();self.wfile.write(body)
    def do_GET(self):self.respond()
    def do_POST(self):self.respond()
    def respond(self):
        s=self.server;path=urlsplit(self.path)
        try:
            require(self.headers.get("Authorization")=="Bearer "+s.token,"fake auth boundary")
            size=int(self.headers.get("Content-Length","0"));require(0<=size<=8000,"fake cap")
            body=json.loads(self.rfile.read(size)) if size else None
            if path.path.startswith("/api/v1/economy/"):
                mode=path.path.rsplit("/",1)[1]
                require(self.command=="GET" and body is None,"economy read only")
                if mode=="health":return self.reply(200,{"ok":True,"bank":True,"currency":"AR"})
                if mode=="catalog":return self.reply(200,{"items":[]})
                uid=parse_qs(path.query).get("uuid",[])
                require(len(uid)==1 and uid[0] in ROSTER,"typed economy identity")
                vals={"balance":{"balance":0,"status":"ACTIVE","currency":"AR"},"history":{"entries":[]},"claims":{"claims":[]}}
                require(mode in vals,"known economy call")
                return self.reply(200,{"uuid":uid[0],**vals[mode]})
            require(not path.query,"typed site no query")
            if path.path=="/api/v1/site/status":
                require(self.command=="GET" and body is None,"status request")
                if s.mode=="tcp-dead":self.close_connection=True;return
                if s.mode=="offline":return self.reply(503,{"ok":False})
                if s.mode=="malformed":return self.reply(200,{"ok":True,"data":[]})
                return self.reply(200,{"ok":True,"data":{"version":"fixture-not-production","build":"fake-native",
                    "players":3,"maxPlayers":23,"tps":19.91,"mspt":31.7,"authRequired":True,"gameSkinSync":True,
                    "inventoryView":True,"bank":True,"actions":["heal","feed","kick","unsupported"],
                    "event":{"active":False,"wave":0,"phase":"IDLE"},
                    "onlinePlayers":[{"uuid":k,"name":v} for k,v in ROSTER.items()],
                    "worlds":[{"name":"overworld","dimension":"minecraft:overworld","loadedChunks":10}],
                    "skinIntervalSeconds":5}})
            require(self.command=="POST" and isinstance(body,dict),"typed site mutation")
            if path.path=="/api/v1/site/link":
                require(set(body)=={"player","code"} and body["player"]==PLAYER and re.fullmatch(r"[2-9A-HJ-NP-Z]{8}",body["code"]),"typed link")
                s.link=body["code"];return self.reply(200,{"ok":True,"data":{"uuid":A,"name":PLAYER}})
            if path.path=="/api/v1/site/inventory":
                require(set(body)=={"uuid","player"} and ROSTER.get(body["uuid"])==body["player"],"typed inventory")
                return self.reply(200,{"ok":True,"data":{"uuid":B if s.bad_inventory else body["uuid"],"name":body["player"],"readOnly":True,"inventory":[],"equipment":[],"ender":[]}})
            if path.path=="/api/v1/site/action":
                require(set(body)=={"operation","uuid","player","reason","key"} and body["uuid"]==A and body["player"]==PLAYER,
                        "typed action identity")
                require(body["operation"] in {"heal","feed","kick"} and re.fullmatch(r"[a-f0-9]{64}",body["key"])
                        and type(body["reason"]) is str and 4<=len(body["reason"])<=160,"bounded action payload")
                s.actions.append(body)
                if s.reject:return self.reply(503,{"ok":False})
                return self.reply(200,{"ok":True,"data":{"uuid":body["uuid"],"operation":body["operation"],"message":"fixture acknowledged"}})
            raise AssertionError("unknown fixture route")
        except (AssertionError,ValueError,TypeError,KeyError) as exc:
            s.errors.append(str(exc));self.reply(400,{"ok":False})

@contextlib.contextmanager
def serve(server):
    t=threading.Thread(target=server.serve_forever,args=(.07,),daemon=True);t.start()
    try:yield server.server_address[1]
    finally:server.shutdown();server.server_close();t.join(3)

def bootstrap(admin,password):
    with dbs(admin) as db:
        db.execute("CREATE ROLE copimine_fabric_bank NOLOGIN")
        for n in ("20260611_001_copimine_v4_postgres.sql","20260611_002_copimine_artifacts.sql",
                  "20261217_018_platform_bank_safety.sql","20261218_019_fabric_pickup.sql"):
            db.execute((MIG/n).read_text())
        db.execute(sql.SQL("CREATE ROLE web_fixture LOGIN PASSWORD {}").format(sql.Literal(password)))
        db.execute("CREATE SCHEMA web_smoke;GRANT USAGE ON SCHEMA web_smoke,copimine TO web_fixture")
        db.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA web_smoke GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO web_fixture")
        db.execute("GRANT SELECT ON ALL TABLES IN SCHEMA copimine TO web_fixture")
        db.execute("GRANT INSERT,UPDATE ON copimine.site_accounts,copimine.minecraft_account_links TO web_fixture")
        db.execute("GRANT INSERT ON copimine.cmv4_bank_accounts TO web_fixture")

class Form(HTMLParser):
    token=None
    def handle_starttag(self,tag,atts):
        a=dict(atts)
        if tag=="input" and a.get("name")=="csrf":self.token=a.get("value")

def post(c,origin,action,data=None,source="/login",token=None,origin_override=None,files=None):
    if token is None:
        page=c.get(source);expect(page,200,"HTTP form "+source)
        form=Form();form.feed(page.text);token=form.token;require(token and len(token)>=32,"server rendered CSRF")
    return c.post("/action/"+action,data={"csrf":token,**(data or {})},
                  headers={"Origin":origin_override or origin},files=files)

def mail(sink, cfg, origin):
    from web.mail_worker import pump
    prior=len(sink.messages)
    require(pump(cfg),"mail worker did not pick the test outbox")
    require(len(sink.messages)==prior+1 and sink.messages[-1][0]==MAIL,"one actual SMTP capture")
    message=BytesParser(policy=policy.default).parsebytes(sink.messages[-1][1])
    plain=message.get_body(preferencelist=("plain",)).get_content()
    code=re.search(r"Код:\s*([0-9]{6})",plain)
    address=re.search(r"https?://[^\s]+/confirm/[a-f0-9]{32}",plain)
    require(code and address,"mail includes URL and verification code")
    url=urlsplit(address[0]);require(f"{url.scheme}://{url.netloc}"==origin and not url.query and not url.fragment,
                                     "mail URL only goes to configured local origin")
    return url.path,{"challenge":url.path.rsplit("/",1)[-1],"code":code[1]}

def seed(dsn,secret,name,role,mc="",mfa=True):
    from web.account import encode
    otp=pyotp.random_base32() if mfa else ""
    key=base64.urlsafe_b64encode(hmac.new(secret.encode(),b"copimine-totp-encryption","sha256").digest())
    cipher=Fernet(key).encrypt(otp.encode()).decode() if mfa else ""
    now=int(time.time())
    with dbs(dsn) as db:
        db.execute("""INSERT INTO web_smoke.cm_site_users(id,name,name_norm,display_name,email,email_norm,password_hash,
                      email_verified,role,totp_secret,minecraft_uuid,minecraft_name,created_s,updated_s)
                      VALUES(%s,%s,%s,%s,%s,%s,%s,1,%s,%s,%s,%s,%s,%s)""",
                   (uuid.uuid4().hex,name,name.lower(),name,name.lower()+"@example.invalid",name.lower()+"@example.invalid",
                    encode(LOGIN),role,cipher,mc,name if mc else "",now,now))
    return otp

def png(width=64):
    buffer=io.BytesIO();Image.new("RGBA",(width,64),(31,87,136,255)).save(buffer,"PNG");return buffer.getvalue()

def tests(origin,admin,secret,cfg,sink,native):
    operator=seed(admin,secret,ADMIN,"admin",B);owner=seed(admin,secret,OWNER,"owner",C);seed(admin,secret,NO_MFA,"admin",mfa=False)
    open_client=lambda:httpx.Client(base_url=origin,follow_redirects=False,trust_env=False,timeout=8)
    def login(c,name,password=LOGIN,code=""):
        return post(c,origin,"login",{"login":name,"password":password,"totp":code})
    with contextlib.ExitStack() as stack:
        guest,player,op,own,nof,second=(stack.enter_context(open_client()) for _ in range(6))
        for mode in ("offline","malformed","tcp-dead"):
            native.mode=mode; r=guest.get("/api/status");expect(r,200,"offline status")
            f=r.json();require(f["online"] is False and f["players"] is None and f["tps"] is None,"truthful offline metrics")
            require(r.headers.get("cache-control")=="no-store","uncached status")
        native.mode="online";f=guest.get("/api/status").json()
        require(f["online"] is True and f["players"]==3 and not {"roster","onlinePlayers","actions","worlds"}&f.keys(),"public data minimized")
        expect(guest.get("/api/admin/live"),401,"anonymous admin denied")
        print("WEB_SMOKE_STATUS_PASS typed_fake=true tcp_failure=true offline_null_metrics=true public_privacy=true",flush=True)

        data={"email":MAIL,"name":PLAYER,"password":LOGIN,"consent":"1","role":"owner"}
        expect(post(player,origin,"register",data,source="/register",token="wrong"),403,"CSRF")
        expect(post(player,origin,"register",data,source="/register",origin_override="https://other.invalid"),403,"Origin")
        reg=post(player,origin,"register",data,source="/register");expect(reg,303,"register pending")
        require(not sink.messages and not rows(admin,"SELECT 1 FROM web_smoke.cm_site_users WHERE email=%s",(MAIL,)),"pending user/mail not implicitly authenticated")
        path,body=mail(sink,cfg,origin);require(reg.headers["location"]==path,"confirm received exact browser redirect")
        expect(player.get(path),200,"verify URL exists")
        expect(post(player,origin,"confirm",{**body,"challenge":uuid.uuid4().hex},source=path),400,"unknown proof")
        expect(post(player,origin,"confirm",{**body,"code":f"{(int(body['code'])+1)%1000000:06d}"},source=path),400,"wrong code")
        require(rows(admin,"SELECT attempts FROM web_smoke.cm_site_challenges WHERE id=%s",(body["challenge"],))[0]["attempts"]==1,"wrong verification attempt persisted")
        expect(post(player,origin,"resend",{"challenge":body["challenge"],"purpose":"register"},source=path),429,"resend cooldown")
        reg=post(player,origin,"confirm",body,source=path);expect(reg,303,"confirm one-use signup")
        expect(player.get(path),404,"used confirmation URL")
        expect(post(player,origin,"confirm",body),400,"used proof denied")
        records=rows(admin,"SELECT role,email_verified FROM web_smoke.cm_site_users WHERE email=%s",(MAIL,))
        require(records==[{"role":"player","email_verified":1}],"one verified player, not forged role")
        delivery=rows(admin,"SELECT body,html,sent_s FROM web_smoke.cm_site_mail_outbox WHERE id=%s",(body["challenge"],))[0]
        require(not delivery["body"] and not delivery["html"] and delivery["sent_s"]>0,"mail payload scrubbed")
        require(any(SESSION+"=" in h and "HttpOnly" in h and "SameSite=lax" in h for h in reg.headers.get_list("set-cookie")),"protected login cookie")
        expect(player.get("/account"),200,"confirmed cabinet")
        expect(player.get("/api/admin/live"),403,"player admin read denied")
        print("WEB_SMOKE_REGISTER_PASS actual_http_and_local_smtp=true csrf=true wrong_code=true one_use=true",flush=True)

        expect(post(player,origin,"skin",{"preset":"steve"}),409,"must link first")
        expect(post(player,origin,"link",{"player":PLAYER}),303,"typed native link")
        expect(post(player,origin,"link-confirm",{"code":native.link}),303,"validated link ownership")
        expect(post(player,origin,"link-confirm",{"code":native.link}),403,"already-linked account rejects proof replay")
        ownership=rows(admin,"""SELECT game.password_hash=site.password_hash AS copied
             FROM copimine.site_accounts game JOIN web_smoke.cm_site_users site ON site.id=game.id
             WHERE site.name=%s AND game.minecraft_uuid=%s""",(PLAYER,A))
        require(ownership==[{"copied":False}],"game identity may not retain a duplicate website password hash")
        expect(post(player,origin,"skin",files={"texture":("wrong.png",png(63),"image/png")}),400,"wrong-size PNG")
        expect(post(player,origin,"skin",{"slim":"1"},files={"texture":("actual.png",png(),"image/png")}),303,"real PNG upload")
        r=player.get("/account/skin/image");expect(r,200,"owned PNG preview")
        with Image.open(io.BytesIO(r.content)) as im:require(im.size==(96,192),"rendered preview")
        require(rows(admin,"SELECT player_uuid,slim FROM copimine.cm_site_skins")==[{"player_uuid":A,"slim":1}],"canonical game row only for actor")
        expect(guest.get("/account/skin/image"),401,"guest PNG denied")
        expect(post(player,origin,"skin-reset"),303,"reset skin")
        require(not rows(admin,"SELECT 1 FROM copimine.cm_site_skins"),"skin row deleted")
        print("WEB_SMOKE_SKIN_PASS ownership=true real_png=true canonical_game_store=true",flush=True)

        expect(login(op,ADMIN),401,"MFA mandatory when configured");once=pyotp.TOTP(operator).now()
        expect(login(op,ADMIN,code=once),303,"fresh operator");expect(login(guest,ADMIN,code=once),401,"TOTP replay denied")
        expect(login(own,OWNER,code=pyotp.TOTP(owner).now()),303,"fresh owner")
        expect(login(nof,NO_MFA),303,"read-only operator may log in")
        receiver=op.get("/api/admin/live");expect(receiver,200,"typed admin live")
        flags=receiver.json();require(flags["tps"]==19.9 and len(flags["onlinePlayers"])==3 and
            flags["actions"]==["heal","feed","kick"],"admin live contains only server-sourced, whitelisted detail")
        native.bad_inventory=True
        expect(op.get("/admin/player/"+A),503,"mismatched typed inventory owner denied")
        native.bad_inventory=False
        expect(op.get("/admin/player/"+A),200,"read-only typed inventory identity validation")
        expect(op.get("/api/admin/live",headers={"Sec-Fetch-Site":"cross-site"}),403,"cross-site admin read")
        action={"kind":"heal","uuid":A,"reason":"Fixture QA: x < y & plain text.","key":uuid.uuid4().hex,"confirmation":""}
        for c,patch,code,label in ((player,{},403,"ordinary write"),(nof,{},403,"missing MFA"),(op,{"uuid":C},403,"owner target"),
                (op,{"uuid":B},403,"self target"),(op,{"kind":"kick"},400,"kick confirmation"),(op,{"kind":"give"},400,"closed action enum")):
            expect(post(c,origin,"admin",{**action,**patch}),code,label)
        native.mode="offline";expect(post(op,origin,"admin",action),409,"offline roster is not authority");native.mode="online"
        require(not native.actions,"denied admin actions never forwarded")
        expect(post(op,origin,"admin",action),303,"approved action")
        expect(post(op,origin,"admin",action),303,"idempotent replay")
        expect(post(op,origin,"admin",{**action,"reason":"different synthetic reason"}),409,"mismatched idempotency")
        require(len(native.actions)==1,"one native action")
        native.reject=True;failed={**action,"key":uuid.uuid4().hex}
        expect(post(op,origin,"admin",failed),503,"no false success");expect(post(op,origin,"admin",failed),409,"uncertain not repeated")
        native.reject=False;require(len(native.actions)==2,"one uncertain native call")
        maint={"enabled":"1","reason":"fixture owner maintenance","message":"fixture maintenance"}
        expect(post(op,origin,"maintenance",maint),403,"owner-only setting");expect(post(own,origin,"maintenance",maint),303,"fresh owner setting")
        digest=hashlib.sha256(op.cookies.get(SESSION).encode()).hexdigest()
        with dbs(admin) as db:db.execute("UPDATE web_smoke.cm_site_sessions SET reauth_s=created_s-601 WHERE token_hash=%s",(digest,))
        expect(post(op,origin,"admin",{**action,"key":uuid.uuid4().hex}),403,"stale MFA write denied")
        require(len(native.actions)==2,"stale admin write not forwarded")
        trace=rows(admin,"SELECT actor_name,action,reason,details FROM web_smoke.cm_site_audit WHERE action LIKE 'black.game.heal.%'")
        require(sorted(x["action"].rsplit(".",1)[-1] for x in trace)==["committed","requested","requested","uncertain"],
                "honest admin audit status")
        r=op.get("/admin?view=audit");expect(r,200,"operator audit render")
        require("x &lt; y &amp; plain text." in r.text and all(x["actor_name"]==ADMIN for x in trace),"authenticated audit actor and escaping")
        require(all(x not in json.dumps(trace) for x in (LOGIN,digest,operator)),"audit contains no credentials")
        print("WEB_SMOKE_ADMIN_PASS live_typed=true rbac=true absent_stale_replayed_mfa=true owner_protected=true idempotent=true audit=true",flush=True)

        expect(post(player,origin,"logout"),303,"logout");auth_boundary(player.get("/account"),"revoked cookie")
        expect(login(player,MAIL,"known-synthetic-wrong"),401,"wrong password")
        expect(login(player,MAIL),303,"verified email password login");expect(login(second,MAIL),303,"independent second session")
        expire=post(guest,origin,"reset",{"email":MAIL,"password":"expired-fixture-password"},source="/recover")
        expect(expire,303,"reset queued");_, proof=mail(sink,cfg,origin)
        with dbs(admin) as db:db.execute("UPDATE web_smoke.cm_site_challenges SET expires_s=created_s-1 WHERE id=%s",(proof["challenge"],))
        expect(post(guest,origin,"confirm",proof),400,"expired reset denied")
        expect(player.get("/account"),200,"failed reset preserved legitimate session")
        new_password="fixture-reset-new-password"
        expect(post(guest,origin,"reset",{"email":MAIL,"password":new_password},source="/recover"),303,"fresh reset")
        path,proof=mail(sink,cfg,origin);expect(post(guest,origin,"confirm",proof,source=path),303,"consume reset")
        expect(post(guest,origin,"confirm",proof),400,"no reset replay")
        auth_boundary(player.get("/account"),"existing player session revoked");auth_boundary(second.get("/account"),"second session revoked")
        expect(login(second,MAIL),401,"old password rejected");expect(login(second,MAIL,new_password),303,"updated password accepted")
        require(not native.errors and not sink.errors,"typed native and SMTP contracts held")
        print("WEB_SMOKE_RECOVERY_PASS expired_rejected=true one_use=true old_sessions_revoked=true new_password=true",flush=True)

def main():
    before=fingerprint()
    sys.path[:0]=[str(ROOT),str(ROOT/".deps"),str(PYQA)]
    from web.core import Config
    from web.migrate import migrate
    b=PG/"lib/postgresql/17/bin"
    with tempfile.TemporaryDirectory(prefix="copimine-website-smoke-") as base:
        tmp=Path(base);home=tmp/"home";home.mkdir()
        sink=socketserver.ThreadingTCPServer((HOST,0),SMTP);sink.messages=[];sink.errors=[]
        native=ThreadingHTTPServer((HOST,0),Fake);native.mode="online";native.reject=False;native.token=secrets.token_urlsafe(42)
        native.actions=[];native.errors=[];native.link="";native.bad_inventory=False
        with serve(sink) as smtp_port,serve(native) as bridge_port:
            web_port,pg_port=port(),port()
            while pg_port==web_port:pg_port=port()
            origin=f"http://{HOST}:{web_port}"
            root_pw,web_pw,secret=secrets.token_hex(18),secrets.token_hex(18),secrets.token_urlsafe(48)
            root_dsn=f"postgresql://fixture:{root_pw}@{HOST}:{pg_port}/postgres"
            web_dsn=f"postgresql://web_fixture:{web_pw}@{HOST}:{pg_port}/postgres"
            en={"PATH":os.environ.get("PATH","/usr/bin:/bin"),"HOME":str(home),"LANG":"C.UTF-8",
                "PYTHONPATH":os.pathsep.join(map(str,(ROOT,ROOT/".deps",PYQA))),"PYTHONDONTWRITEBYTECODE":"1",
                "DATABASE_URL":web_dsn,"SITE_SECRET_KEY":secret,"SITE_PUBLIC_URL":origin,"CPM_LOCAL_INSECURE":"1","AR_PICKUP_LABEL":"Прилавок тестовой арены", "AR_BANK_LABEL":"Терминал тестовой арены",
                "SITE_SCHEMA":"web_smoke","POSTGRES_SCHEMA":"copimine","SMTP_HOST":HOST,"SMTP_PORT":str(smtp_port),
                "SMTP_FROM":"CopiMine fixture <sender@example.invalid>","SMTP_STARTTLS":"0",
                "COPIMINE_SITE_BRIDGE_PORT":str(bridge_port),"COPIMINE_SITE_BRIDGE_TOKEN":native.token,
                "COPIMINE_ECONOMY_PORT":str(bridge_port),"COPIMINE_ECONOMY_TOKEN":native.token}
            passfile=tmp/"pgpw";passfile.touch(mode=0o600);passfile.write_text(root_pw+"\n")
            data=tmp/"pg"
            subprocess.run([b/"initdb","-L",str(PG/"share/postgresql/17"),"-D",data,"-U","fixture","--auth-local=scram-sha-256",
                            "--auth-host=scram-sha-256","--pwfile",passfile,"--no-locale","-E","UTF8"],
                           check=True,stdout=subprocess.DEVNULL,timeout=25,env=en)
            passfile.unlink()
            with process([b/"postgres","-D",data,"-h",HOST,"-p",pg_port,"-c","unix_socket_directories="],tmp/"pg.log",env=en,cwd=tmp) as pg:
                ready(lambda:rows(root_dsn,"SELECT 1"),pg,"PostgreSQL")
                bootstrap(root_dsn,web_pw)
                migrate(Config(root_dsn,secret,origin,site_schema="web_smoke",insecure=True))
                with dbs(root_dsn) as db:
                    db.execute((MIG/"20261218_020_fabric_website_skins.sql").read_text())
                    db.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON copimine.cm_site_skins TO web_fixture")
                cfg=Config(web_dsn,secret,origin,site_schema="web_smoke",insecure=True,smtp_host=HOST,smtp_port=smtp_port,
                           smtp_from=en["SMTP_FROM"],smtp_tls=False,bridge_port=bridge_port,bridge_token=native.token,
                           economy_port=bridge_port,economy_token=native.token)
                with process([sys.executable,"-m","uvicorn","web.app:create_app","--factory","--host",HOST,"--port",web_port,
                              "--no-access-log","--no-proxy-headers"],tmp/"web.log",cwd=ROOT,env=en) as web:
                    def webup():
                        with httpx.Client(base_url=origin,trust_env=False,timeout=2) as c:
                            return c.get("/api/status").status_code==200
                    ready(webup,web,"FastAPI")
                    try:tests(origin,root_dsn,secret,cfg,sink,native)
                    except BaseException:
                        print((tmp/"web.log").read_text()[-6000:],file=sys.stderr);raise
                    require(before==fingerprint(),"site source changed; repeat against the immutable package")
                    print("WEB_SMOKE_PASS isolated_db_actual_http_actual_smtp_typed_fake_not_prod=true sha256="+before,flush=True)
if __name__=="__main__":main()
