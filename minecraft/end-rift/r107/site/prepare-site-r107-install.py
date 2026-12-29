"""Install only the SHA-pinned site overlay and two authorized owner identity bindings.
No world, player data, credentials, database role, or unrelated service changes.
Usage: python prepare-site-r107-install.py overlay.zip [--apply | --rollback BACKUP]
Default dry-run reads site sources and linked IDs locally, never prints private IDs.
"""
import argparse,hashlib,json,os,pathlib,re,shutil,sqlite3,stat,subprocess,tempfile,time,uuid,zipfile
P=pathlib.Path
SITE=P("/opt/copimine-site")
ROOT=P("/opt/copimine-backups")
GAME=P("/var/lib/copimine-fabric-test/server")
ENV=P("/etc/copimine-r107-owner-principals.env")
UNITS=[P("/etc/systemd/system/"+s+".service.d/90-copimine-r107-owners.conf") for s in ("copimine-site","copimine-fabric-test")]
NAMES={"sudokilldash9","alvarez_227"}
APPROVED={
 "backend/admin_console.py","backend/owner_policy_107.py","backend/anticheat_appeals.py",
 "backend/game_identity.py","backend/launcher.py","backend/domain.py","backend/app.py",
 "frontend/index.html","frontend/assets/js/ac-appeals-20261229.js",
 "frontend/assets/js/copimine-clean-20261229.js","frontend/assets/js/player-ux-20261222.js",
 "frontend/assets/js/game-identity-20261224.js"}
def sha(b):return hashlib.sha256(b).hexdigest()
def file_sha(p):
 if not p.exists():return None
 if p.is_symlink() or not p.is_file():raise RuntimeError("Unexpected target type")
 return sha(p.read_bytes())
def owner_key(raw):return "p_"+sha(b"copimine-site-principal-v1\x00"+raw.encode())
def offline_id(name):
 b=bytearray(hashlib.md5(("OfflinePlayer:"+name).encode()).digest());b[6]=(b[6]&15)|48;b[8]=(b[8]&63)|128
 return str(uuid.UUID(bytes=bytes(b)))
def identity_env():
 query="""SELECT coalesce(json_agg(json_build_object('id',id,'name',minecraft_name,'uuid',minecraft_uuid,'role',role,'enabled',enabled,'logged',last_login_s>0)),'[]') FROM copimine.cm_site_users WHERE lower(minecraft_name) IN ('sudokilldash9','alvarez_227');"""
 rows=json.loads(subprocess.check_output(["sudo","-n","-u","postgres","psql","-d","copimine","-Atqc","BEGIN READ ONLY; "+query+" ROLLBACK;"],text=True).splitlines()[0])
 assert len(rows)==2 and {r["name"].lower() for r in rows}==NAMES and len({r["id"] for r in rows})==2
 ops=json.loads((GAME/"ops.json").read_text());wl=json.loads((GAME/"whitelist.json").read_text())
 con=sqlite3.connect("file:"+str(GAME/"config/copimine/authme.db")+"?mode=ro",uri=True)
 for r in rows:
  assert r["enabled"]==1 and str(r["uuid"])==offline_id(r["name"]) and r["id"]
  assert sum(str(o.get("uuid","")).lower()==r["uuid"] and str(o.get("name","")).lower()==r["name"].lower() and int(o.get("level",0))==4 for o in ops)==1
  assert sum(str(o.get("uuid","")).lower()==r["uuid"] and str(o.get("name","")).lower()==r["name"].lower() for o in wl)==1
  assert con.execute("SELECT COUNT(*) FROM authme WHERE lower(username)=lower(?) AND lastlogin>0",(r["name"],)).fetchone()[0]==1
 con.close()
 assert any(r["name"].lower()=="sudokilldash9" and r["role"]=="owner" and r["logged"] for r in rows)
 # User authorized the second existing identity at owner rank. In the actual site DB
 # it is a shadow record. Do not fabricate login, reset password, grant web role, or claim it.
 # Configured pending binding cannot mint an owner proof until live DB role AND auth match.
 names=",".join(r["uuid"]+"="+r["name"] for r in sorted(rows,key=lambda x:x["name"].lower()))
 principals=",".join(owner_key(r["id"])+":"+r["uuid"]+":owner" for r in sorted(rows,key=lambda x:x["name"].lower()))
 return ("COPIMINE_VERIFIED_OWNERS="+names+"\nCOPIMINE_BRIDGE_PRINCIPALS="+principals+"\n").encode(),sum(r["role"]!="owner" or not r["logged"] for r in rows)
def atom(path,data,mode,uid,gid):
 path.parent.mkdir(parents=True,exist_ok=True)
 fd,tmp=tempfile.mkstemp(prefix=".copimine-r107-",dir=path.parent)
 try:
  with os.fdopen(fd,"wb") as f:f.write(data);f.flush();os.fsync(f.fileno())
  os.chmod(tmp,mode);os.chown(tmp,uid,gid);os.replace(tmp,path)
 finally:
  if os.path.exists(tmp):os.unlink(tmp)
def restore(backup):
 backup=backup.resolve(strict=True)
 assert backup.parent==ROOT and backup.name.startswith("site-r107-")
 m=json.loads((backup/"restore-manifest.json").read_text())
 for ix,row in enumerate(m):
  path=P(row["path"])
  assert path in {SITE/k for k in APPROVED}|{ENV,*UNITS}
  current=file_sha(path)
  if current==row["before"]:continue
  if current!=row["after"]:raise RuntimeError("Refusing rollback over a subsequent change: "+str(path))
  if row["before"] is None:path.unlink()
  else:
   data=(backup/str(ix)).read_bytes();assert sha(data)==row["before"]
   atom(path,data,row["mode"],row["uid"],row["gid"])
 subprocess.run(["systemctl","daemon-reload"],check=True)
 print("SITE_ROLLBACK_FILES_OK service restart still required")
def main():
 ap=argparse.ArgumentParser();ap.add_argument("zip",type=P);ap.add_argument("--apply",action="store_true");ap.add_argument("--rollback",type=P)
 opt=ap.parse_args()
 if opt.rollback:restore(opt.rollback);return
 changes=[]
 with zipfile.ZipFile(opt.zip) as z:
  m=json.loads(z.read("REVIEWED-SHA256.json"));assert set(m)==APPROVED
  assert set(z.namelist())==APPROVED|{"REVIEWED-SHA256.json"} and len(z.namelist())==13
  for rel in sorted(APPROVED):
   path=SITE/rel;assert path.resolve().is_relative_to(SITE)
   actual=file_sha(path);assert actual==m[rel]["before"],"site baseline changed "+rel
   data=z.read(rel);assert sha(data)==m[rel]["after"]
   if rel.endswith(".py"):compile(data,str(path),"exec")
   owner=(path.stat() if actual else path.parent.stat())
   mode=stat.S_IMODE(path.stat().st_mode) if actual else 0o640
   changes.append((path,data,mode,owner.st_uid,owner.st_gid))
 env,pending=identity_env()
 for dst,data in [(ENV,env),*((p,b"[Service]\nEnvironmentFile=/etc/copimine-r107-owner-principals.env\n") for p in UNITS)]:
  assert not dst.exists(),"Owner config already exists, operator review required"
  changes.append((dst,data,0o600 if dst==ENV else 0o644,0,0))
 print("SITE_PLAN_OK files=12 ownerBindings=2 pendingWeb="+str(pending)+" dbWrites=0 worldWrites=0")
 if not opt.apply:return
 backup=ROOT/("site-r107-"+time.strftime("%Y%m%dT%H%M%SZ",time.gmtime()))
 backup.mkdir(mode=0o700)
 rows=[]
 for ix,(p,b,mode,uid,gid) in enumerate(changes):
  before=file_sha(p)
  if before is not None:
   old=p.stat();shutil.copy2(p,backup/str(ix));(backup/str(ix)).chmod(0o600)
   row=dict(path=str(p),before=before,after=sha(b),mode=stat.S_IMODE(old.st_mode),uid=old.st_uid,gid=old.st_gid)
  else:row=dict(path=str(p),before=None,after=sha(b))
  rows.append(row)
 (backup/"restore-manifest.json").write_text(json.dumps(rows,indent=2));(backup/"restore-manifest.json").chmod(0o600)
 assert all(r["before"] is None or sha((backup/str(i)).read_bytes())==r["before"] for i,r in enumerate(rows))
 try:
  for (p,b,mode,uid,gid),r in zip(changes,rows):
   if file_sha(p)!=r["before"]:raise RuntimeError("Target changed during preflight: "+str(p))
   atom(p,b,mode,uid,gid)
   if file_sha(p)!=r["after"]:raise RuntimeError("Installed file hash mismatch")
  subprocess.run(["systemctl","daemon-reload"],check=True)
 except BaseException:
  restore(backup);raise
 print("SITE_FILES_APPLIED backup="+str(backup)+"; no services restarted")
if __name__=="__main__":main()
