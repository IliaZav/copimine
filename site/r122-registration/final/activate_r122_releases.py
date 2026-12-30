"""Atomic coordinated activation of exact previously uploaded releases; CAS both directions. No other release kinds touched."""
import argparse,hashlib,os,json,pathlib,uuid,time,zipfile
from backend.config import Settings
from backend.db import Database
from backend.launcher import rebuild_active_mod_zip,get_active_releases
ap=argparse.ArgumentParser();ap.add_argument('action',choices=['check','apply','rollback']);a=ap.parse_args()
# Exact staged and previously active IDs; rollback keeps old SHA and avoids a new release row.
old={'launcher':('abac16d829a747b9','77de840342e62cee82580c927f472cebccb538477fb164c8b9edca391029e25a'),'mod':('4e88bc2a24324191','986f2a47c0a16fe007d41aefacf3abca615534adb35f91026267361897d109e4')}
new={'launcher':('708717d882164a8c','25ebb50f0ed0da4c17f7130005dfb000588f7b5943b9a371c324c30a140af154'),'mod':('b7022d9656724627','1c94bc09d78cb1b34cd080775fc54b386e4429658c1b4d89741814f9822d7e1e')}
voice=('26f29169d08e408d936100d74be735c5','544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7')
db=Database(Settings.from_env().database_url)
def checksum(p):
 h=hashlib.sha256()
 with pathlib.Path(p).open('rb') as f:
  for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
 return h.hexdigest()
def switch(before,after,apply):
 with db.transaction() as cx:
  # Prevent concurrent release activation while checking or switching.
  cx.execute('LOCK TABLE cm_launcher_releases IN SHARE ROW EXCLUSIVE MODE')
  active=cx.execute('SELECT id,kind,sha256 FROM cm_launcher_releases WHERE is_active=1 ORDER BY kind').fetchall()
  found={r['kind']:(r['id'],r['sha256']) for r in active};assert len(active)==len(found) and all(found.get(k)==v for k,v in {**before,'voicechat':voice}.items()),'active release changed'
  for k,(i,s) in {**after,'voicechat':voice}.items():
   r=cx.execute('SELECT * FROM cm_launcher_releases WHERE id=%s FOR UPDATE',(i,)).fetchone();assert r and r['kind']==k and r['sha256']==s and checksum(r['storage_path'])==s,'file/checksum mismatch '+k
  if apply:
   for k,(i,s) in after.items():
    n=cx.execute('UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s AND kind=%s AND is_active=1',(before[k][0],k)).rowcount;assert n==1
    n=cx.execute('UPDATE cm_launcher_releases SET is_active=1 WHERE id=%s AND kind=%s AND is_active=0',(i,k)).rowcount;assert n==1
   cx.execute('INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)',(uuid.uuid4().hex,'system','CopiMine deployment','launcher.coordinated_release','launcher+mod',a.action,json.dumps({'before':before,'after':after}),int(time.time())))
if a.action=='check':switch(old,new,False);print('CAS_CHECK_OK');raise SystemExit()
before,after=(old,new) if a.action=='apply' else (new,old)
switch(before,after,True)
def verify_pack(expected):
 pack=rebuild_active_mod_zip(db);assert pack and checksum(pack['path'])==pack['sha256'],'pack rebuild failed'
 releases=get_active_releases(db)
 with zipfile.ZipFile(pack['path']) as z:
  for k in ('mod','voicechat'):
   data=z.read('mods/'+releases[k]['filename']);assert hashlib.sha256(data).hexdigest()==releases[k]['sha256'],'pack member mismatch '+k
try:
 verify_pack(after)
except Exception:
 switch(after,before,True);verify_pack(before);raise
active=get_active_releases(db);assert all(active[k]['id']==v[0] and active[k]['sha256']==v[1] for k,v in {**after,'voicechat':voice}.items());print('EXACT_RELEASES_'+a.action.upper()+'_OK')

