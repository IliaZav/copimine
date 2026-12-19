"""Common boundary for explicitly configured PostgreSQL and loopback services."""
from contextlib import contextmanager
from dataclasses import dataclass
import hashlib,json,os,re,secrets,time
from urllib.parse import urlsplit
from fastapi import HTTPException
import psycopg
from psycopg import sql
from psycopg.rows import dict_row

def fail(status,message):raise HTTPException(status,message)
def digest(s):return hashlib.sha256(s.encode()).hexdigest()
def seconds():return int(time.time())
def millis():return time.time_ns()//1_000_000
def ident():return secrets.token_hex(16)

@dataclass(frozen=True)
class Config:
    dsn:str
    secret:str
    origin:str
    site_schema:str="public"
    game_schema:str="copimine"
    economy_port:int=25843
    bridge_port:int=25845
    economy_token:str=""
    bridge_token:str=""
    smtp_host:str=""
    smtp_port:int=587
    smtp_from:str="CopiMine <noreply@copimine.ru>"
    smtp_user:str=""
    smtp_password:str=""
    smtp_tls:bool=True
    insecure:bool=False
    map_url:str=""
    client_url:str=""
    client_sha256:str=""
    game_address:str="copimine.ru:25565"
    legacy_cm_url:str=""
    ar_pickup_label:str=""
    ar_bank_label:str=""
    def __post_init__(self):
        u=urlsplit(self.origin)
        if not (self.dsn and len(self.secret)>=32 and u.scheme in ("https","http") and u.hostname and not (u.username or u.password or u.path or u.query or u.fragment) and (u.port is None or u.port>0)):raise ValueError("Configure DATABASE_URL, SECRET_KEY (>=32) and SITE_PUBLIC_URL")
        if u.scheme!="https" and not(self.insecure and u.hostname in ("localhost","127.0.0.1","::1")):raise ValueError("Public site requires HTTPS")
        for value in (self.site_schema,self.game_schema):
            if not re.fullmatch(r"[a-z_][a-z0-9_]{0,62}",value):raise ValueError("Invalid PG schema")
        for link in (self.map_url,self.client_url,self.legacy_cm_url):
            if link:
                p=urlsplit(link)
                if (p.scheme and (p.scheme!="https" or not p.hostname or p.username or p.password)) or (not p.scheme and not re.fullmatch(r"/[A-Za-z0-9_/+.,-]*",link)):raise ValueError("Expected HTTPS or simple local URL")
        for label in (self.ar_pickup_label,self.ar_bank_label):
            if len(label)>160 or any(ord(c)<32 or 127<=ord(c)<160 for c in label):raise ValueError("Invalid verified game location label")
        if self.client_sha256 and not re.fullmatch(r"[a-f0-9]{64}",self.client_sha256):raise ValueError("Invalid client digest")
        if not self.smtp_tls and self.smtp_host not in {"","localhost","127.0.0.1","::1"}:raise ValueError("Remote SMTP needs TLS")
    @classmethod
    def from_env(cls):
        e=os.environ.get
        return cls(e("DATABASE_URL",""),e("SITE_SECRET_KEY",e("SECRET_KEY","")),e("SITE_PUBLIC_URL","https://copimine.ru").rstrip("/"),
            e("SITE_SCHEMA","public"),e("POSTGRES_SCHEMA","copimine"),int(e("COPIMINE_ECONOMY_PORT","25843")),int(e("COPIMINE_SITE_BRIDGE_PORT","25845")),
            e("COPIMINE_ECONOMY_TOKEN",""),e("COPIMINE_SITE_BRIDGE_TOKEN",""),e("SMTP_HOST",""),int(e("SMTP_PORT","587")),
            e("SMTP_FROM","CopiMine <noreply@copimine.ru>"),e("SMTP_USERNAME",""),e("SMTP_PASSWORD",""),e("SMTP_STARTTLS","1")=="1",
            e("CPM_LOCAL_INSECURE","0")=="1",e("MAP_PUBLIC_URL",""),e("CLIENT_RELEASE_URL",""),e("CLIENT_RELEASE_SHA256",""),e("MINECRAFT_ADDRESS","copimine.ru:25565"),e("LEGACY_CM_URL",""),
            e("AR_PICKUP_LABEL","").strip(),e("AR_BANK_LABEL","").strip())
    @contextmanager
    def db(self):
        with psycopg.connect(self.dsn,row_factory=dict_row,connect_timeout=3) as db:
            db.execute("SET LOCAL lock_timeout='3s'")
            db.execute("SET LOCAL statement_timeout='7s'")
            db.execute(sql.SQL("SET LOCAL search_path TO {}, {}, pg_catalog").format(sql.Identifier(self.site_schema),sql.Identifier(self.game_schema)))
            yield db
    def game(self,name):return sql.Identifier(self.game_schema,name)

def bounded(config,key,limit,window):
    now=seconds()
    with config.db() as db:
        db.execute("INSERT INTO cm_site_attempts(key,times) VALUES(%s,'[]') ON CONFLICT DO NOTHING",(key,))
        row=db.execute("SELECT times FROM cm_site_attempts WHERE key=%s FOR UPDATE",(key,)).fetchone()
        history=[t for t in json.loads(row["times"]) if type(t) is int and t>now-window]
        if len(history)>=limit:fail(429,"Слишком много попыток. Попробуйте позже.")
        db.execute("UPDATE cm_site_attempts SET times=%s WHERE key=%s",(json.dumps(history+[now]),key))

def audit(db,user,action,target="",reason="",details=None):
    db.execute("INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",
        (ident(),user["id"],user["name"],action,target[:120],reason[:300],json.dumps(details or {},ensure_ascii=False),seconds()))
