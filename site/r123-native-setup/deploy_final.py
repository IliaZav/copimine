#!/usr/bin/env python3
"""Install reviewed overlay only. Does not publish launcher or change Minecraft/world."""
import argparse,datetime,hashlib,json,os,pathlib,shutil,subprocess,time,urllib.request
P=pathlib.Path; root=P('/opt/copimine-site'); helper=P('/usr/local/sbin/copimine-identity-helper'); source=P(__file__).resolve().parent
sha=lambda p: hashlib.sha256(p.read_bytes()).hexdigest() if p.is_file() else None
files=[x.strip() for x in (source/'site-files.txt').read_text().splitlines() if x.strip()]
assert all(x.startswith(('backend/','frontend/')) and '..' not in P(x).parts for x in files)
rows=[(root/x,source/x,x) for x in files]+[(helper,source/'identity-helper.py','identity-helper.py')]
manifest=source/'deployment-manifest.json'
a=argparse.ArgumentParser();a.add_argument('action',choices=['plan','apply']);args=a.parse_args()
if args.action=='plan':
 manifest.write_text(json.dumps([{'path':x,'before':sha(p),'after':sha(s)} for p,s,x in rows],indent=2));print('PLAN',len(rows));raise SystemExit()
expected=json.loads(manifest.read_text());assert len(expected)==len(rows)
for (p,s,x),r in zip(rows,expected):
 if x!=r['path'] or sha(p)!=r['before'] or sha(s)!=r['after']:raise SystemExit('CAS mismatch '+x)
b=P('/opt/copimine-backups/site-r123-final-'+datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ'));b.mkdir(mode=0o700)
for p,s,x in rows:
 if p.is_file():
  dest=b/x;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,dest);os.chown(dest,p.stat().st_uid,p.stat().st_gid)
(b/'manifest.json').write_text(manifest.read_text())
def install(p,s,st):
 t=p.with_name(p.name+'.r123tmp');shutil.copyfile(s,t);os.chown(t,st.st_uid,st.st_gid);os.chmod(t,st.st_mode&0o777);os.replace(t,p)
def health():
 for _ in range(35):
  try:
   with urllib.request.urlopen('http://127.0.0.1:8001/api/v6/session',timeout=2) as r:
    if r.status==200 and json.load(r).get('production') is True:return True
  except Exception:time.sleep(.4)
 return False
try:
 for p,s,x in rows:
  old=p.stat() if p.exists() else (root/('frontend/index.html' if x.startswith('frontend/') else 'backend/auth.py')).stat();install(p,s,old)
  if p==helper:os.chmod(p,0o755)
  if sha(p)!=sha(s):raise RuntimeError('sha mismatch '+x)
  if p.suffix=='.py' or p==helper:compile(p.read_text(),str(p),'exec')
 subprocess.run(['systemctl','restart','copimine-site.service'],check=True)
 if not health():raise RuntimeError('health failed')
 print('DEPLOYED',b)
except Exception:
 for p,s,x in rows:
  old=b/x
  if old.exists():install(p,old,old.stat())
  elif p.exists():p.unlink()
 subprocess.run(['systemctl','restart','copimine-site.service'],check=False);print('ROLLBACK',b,health());raise
