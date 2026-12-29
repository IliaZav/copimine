"""Install three pinned launcher route/version files only; independent rollback.
No role, env, world, player, credential, or DB write. Services are not restarted here.
"""
import argparse, hashlib, json, os, pathlib, shutil, stat, tempfile, time, zipfile
P=pathlib.Path
SITE=P("/opt/copimine-site")
ROOT=P("/opt/copimine-backups")
FILES={"backend/launcher.py","backend/domain.py","backend/release_file_108.py"}
def sha(b):return hashlib.sha256(b).hexdigest()
def file_sha(p):
 if not p.exists():return None
 if p.is_symlink() or not p.is_file():raise RuntimeError("Unexpected target type")
 return sha(p.read_bytes())
def atom(path,data,mode,uid,gid):
 fd,tmp=tempfile.mkstemp(prefix=".copimine-217-",dir=path.parent)
 try:
  with os.fdopen(fd,"wb") as f:f.write(data);f.flush();os.fsync(f.fileno())
  os.chmod(tmp,mode);os.chown(tmp,uid,gid);os.replace(tmp,path)
 finally:
  if os.path.exists(tmp):os.unlink(tmp)
def restore(backup):
 backup=backup.resolve(strict=True)
 assert backup.parent==ROOT and backup.name.startswith("site-launcher217-")
 m=json.loads((backup/"restore-manifest.json").read_text())
 for ix,row in enumerate(m):
  path=P(row["path"])
  assert path in {SITE/k for k in FILES}
  current=file_sha(path)
  if current==row["before"]:continue
  if current!=row["after"]:raise RuntimeError("Rollback would overwrite later changes")
  if row["before"] is None:path.unlink()
  else:
   data=(backup/str(ix)).read_bytes();assert sha(data)==row["before"]
   atom(path,data,row["mode"],row["uid"],row["gid"])
 print("SITE_217_ROLLBACK_FILES_OK service restart still required")
def main():
 ap=argparse.ArgumentParser();ap.add_argument("zip",type=P);ap.add_argument("--apply",action="store_true");ap.add_argument("--rollback",type=P)
 opt=ap.parse_args()
 if opt.rollback:restore(opt.rollback);return
 changes=[]
 with zipfile.ZipFile(opt.zip) as z:
  m=json.loads(z.read("REVIEWED-SHA256.json"));assert set(m)==FILES
  assert set(z.namelist())==FILES|{"REVIEWED-SHA256.json"} and len(z.namelist())==4
  for rel in sorted(FILES):
   path=SITE/rel;assert path.resolve().is_relative_to(SITE)
   actual=file_sha(path);assert actual==m[rel]["before"],"site baseline changed "+rel
   data=z.read(rel);assert sha(data)==m[rel]["after"]
   compile(data,str(path),"exec")
   owner=(path.stat() if actual else path.parent.stat())
   mode=stat.S_IMODE(path.stat().st_mode) if actual else 0o640
   changes.append((path,data,mode,owner.st_uid,owner.st_gid))
 print("SITE_217_PLAN_OK files=3 ownerConfigUnchanged=true dbWrites=0 worldWrites=0")
 if not opt.apply:return
 backup=ROOT/("site-launcher217-"+time.strftime("%Y%m%dT%H%M%SZ",time.gmtime()));backup.mkdir(mode=0o700)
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
   if file_sha(p)!=r["before"]:raise RuntimeError("Target changed during preflight")
   atom(p,b,mode,uid,gid)
   if file_sha(p)!=r["after"]:raise RuntimeError("Installed file hash mismatch")
 except BaseException:
  restore(backup);raise
 print("SITE_217_FILES_APPLIED backup="+str(backup)+"; no services restarted")
if __name__=="__main__":main()
