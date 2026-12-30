"""Transactional R41 world/config reset migration. Prepared for root release coordination.
No deployment by default. Exact native reset output only; no secrets or account data.
Production execution requires a root-approved maintenance stop, fresh SHA proof, zero online check
performed immediately before stop, and explicit manifest digest. Service starting/stopping is
deliberately outside this tool; launcher, website and final JAR are handled by coordinated release.
"""
from pathlib import Path
import argparse,hashlib,json,os,shutil,subprocess,tempfile,stat,time,sys
os.umask(0o077)
def sha(f):
 with f.open('rb') as s:return hashlib.file_digest(s,'sha256').hexdigest()
def state(f):return sha(f) if f.is_file() else None
def fsync_dir(d):
 if os.name=='posix':
  fd=os.open(d,os.O_RDONLY)
  try:os.fsync(fd)
  finally:os.close(fd)
def atomic_json(path,o):
 tmp=path.with_name(path.name+'.tmp')
 with tmp.open('w') as f:json.dump(o,f,indent=2);f.flush();os.fsync(f.fileno())
 os.replace(tmp,path);fsync_dir(path.parent)
ap=argparse.ArgumentParser()
ap.add_argument('stage',type=Path);ap.add_argument('backup',type=Path)
ap.add_argument('manifest_sha')
ap.add_argument('--apply',action='store_true');ap.add_argument('--rollback',action='store_true')
ap.add_argument('--lab-root',type=Path);ap.add_argument('--lab-fail-after',type=int)
ap.add_argument('--maintenance-online-zero',action='store_true')
ns=ap.parse_args()
assert not(ns.apply and ns.rollback)
lab=bool(ns.lab_root)
stage=ns.stage.resolve(strict=True);backup=ns.backup.resolve(strict=True)
base=ns.lab_root.resolve(strict=True) if lab else Path('/var/lib/copimine-fabric-test/server').resolve(strict=True)
if lab:
 assert (base/'R41-TRANSACTION-LAB-ONLY').read_text()=='isolated transaction test\n'
 assert not base.is_relative_to(Path('/var/lib/copimine-fabric-test').resolve())
else:
 assert os.name=='posix' and os.geteuid()==0
 assert stage.is_relative_to(Path('/opt/copimine-staging').resolve(strict=True))
 assert backup.is_relative_to(Path('/opt/copimine-backups').resolve(strict=True))
 assert ns.lab_fail_after is None
manifest=stage/'R41-RELEASE.json';assert sha(manifest)==ns.manifest_sha
m=json.loads(manifest.read_text())
assert m['schema']==1 and m['requiresNoPlayers'] and m['requiresStoppedServer']
assert m['eventBefore']=={'generation':'1798376326507','phase':'RECOVERY_REQUIRED','wave':'1','official':'false','bossPhase':'0'}
assert m['eventAfter']=='UNCONFIGURED' and m['resetAction']=='native AuthMe-admin /cmend stop, cold proof'
bp=backup/'BACKUP-PROOF.json';assert sha(bp)==m['backupProofSha256']
b=json.loads(bp.read_text())
assert b['backupSha256']==m['expectedSourceHashes'] and b['state']==m['eventBefore']
assert b['onlineBefore']==0 and b['onlineAfter']==0
ops=m['operations'];assert len(ops)==19
event='config/copimine/event.properties'
assert ops[event]=={'before':'9345353a01845dae568b5316028c42da1e0e40b58df212a08b6f409e1c8fe25b','after':None}
fixed=(
 'config/copimine/arena.properties',
 'config/copimine/arena-phase-bridge/phase-bridge.properties',
 'config/copimine/compact-arena/compact.properties',
 'config/copimine/compact-arena/shell.tsv',
 'config/copimine/event-surfaces/mask.tsv',
 'config/copimine/event-surfaces/plan.properties',
 'config/copimine/iv-abyss/iv-victory-gate.properties',
 'config/copimine/iv-abyss/iv-victory-gate.tsv',
 'config/copimine/phase-three-furnace/furnace-cells.tsv',
 'config/copimine/phase-three-furnace/furnace-preserve.tsv',
 'config/copimine/phase-three-furnace/furnace.properties',
 'config/copimine/phase-three-furnace/upper-forge-41.properties',
 'config/copimine/phase-three-furnace/upper-forge-41.tsv',
 'CopiMine/data/copimine-dungeon-route/route.properties',
 event
)
regions=['CopiMine/dimensions/minecraft/overworld/region/r.'+n+'.mca' for n in ('3.3','3.4','4.3','4.4')]
assert set(ops)==set(fixed+tuple(regions))
merge=stage/'CAS-PROOF.json';assert sha(merge)==m['mergeProofSha256']
mp=json.loads(merge.read_text())
assert (mp['cells']==45918 and mp['planSha256']=='16d34df43d53144b4c28f856b97882fec2f512b39875b2807decdc255d1fc8f2') or (mp['cells']==45919 and mp['planSha256']=='684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840' and mp['ownerApprovedCenterClear'] is True)
def path(root,name):
 assert name and '..' not in Path(name).parts and not Path(name).is_absolute()
 f=root/name;assert f.resolve().is_relative_to(root)
 for a in (f,*f.parents):
  if a==root:break
  assert not a.is_symlink(),'symlink forbidden'
 return f
for name,before in m['expectedSourceHashes'].items():assert state(path(backup,name))==before,'backup checksum mismatch '+name
for name,v in ops.items():
 assert m['expectedSourceHashes'].get(name)==v['before']
 if v['after'] is not None:assert state(path(stage,name))==v['after'],'stage checksum mismatch '+name
# Native reset proof: no active lease or actual explicit core config
if not lab and (ns.apply or ns.rollback):
 assert ns.maintenance_online_zero,'confirm maintenance online=0 pre-stop'
 service=subprocess.run(['systemctl','is-active','copimine-fabric-test.service'],capture_output=True,text=True)
 assert service.stdout.strip()=='inactive','server must be cleanly stopped'
for f in (base/'config/copimine/cmend-core.properties',):assert not f.exists(),'core config changed'
for folder in (base/'config/copimine',base/'CopiMine/data/copimine-caldera'):
 if folder.is_dir():
  for f in folder.rglob('*'):
   if f.is_file() and (f.name.endswith(('.receipt','.wal','.journal')) or f.name=='phase-bridge-receipt.tsv'):
    raise AssertionError('pending lease '+f.name)
journal=backup/('R41-TRANSACTION-'+ns.manifest_sha[:16]+('.lab.json' if lab else '.json'))
def preflight():
 for name,v in m['expectedSourceHashes'].items():assert state(path(base,name))==v,'live CAS before mismatch '+name
 for name,v in ops.items():
  if v['before'] is None:assert not path(base,name).exists(),'new file occupied '+name
 print('R41_RELEASE_PREFLIGHT_PASS files='+str(len(m['expectedSourceHashes']))+' operations='+str(len(ops)),flush=True)
def temp_for(dst,source):
 if not dst.parent.exists():
  ancestor=dst.parent.parent;assert ancestor.is_dir() and not ancestor.is_symlink()
  dst.parent.mkdir(mode=stat.S_IMODE(ancestor.stat().st_mode))
  if os.name=='posix':os.chown(dst.parent,ancestor.stat().st_uid,ancestor.stat().st_gid)
 fd,name=tempfile.mkstemp(prefix='.r41-stage-',dir=dst.parent)
 tmp=Path(name)
 try:
  with os.fdopen(fd,'wb') as out,source.open('rb') as inp:
   shutil.copyfileobj(inp,out);out.flush();os.fsync(out.fileno())
  metadata=dst.stat() if dst.exists() else (base/'config/copimine/arena.properties').stat()
  os.chmod(tmp,stat.S_IMODE(metadata.st_mode))
  if os.name=='posix':os.chown(tmp,metadata.st_uid,metadata.st_gid)
  assert sha(tmp)==sha(source)
 except BaseException:
  tmp.unlink(missing_ok=True);raise
 return tmp
def verify_result(which):
 for name,v in m['expectedSourceHashes'].items():
  if name not in ops:assert state(path(base,name))==v,'unrelated source drift '+name
 for name,v in ops.items():assert state(path(base,name))==v[which],which+' mismatch '+name
def rollback(j):
 # Accept only original or installed values; never overwrite a later foreign change.
 for name,v in ops.items():assert state(path(base,name)) in (v['before'],v['after']),'foreign drift prevents rollback '+name
 for name,v in m['expectedSourceHashes'].items():
  if name not in ops:assert state(path(base,name))==v,'foreign drift unrelated '+name
 for name,v in reversed(list(ops.items())):
  dst=path(base,name)
  if state(dst)==v['before']:continue
  if v['before'] is None:
   dst.unlink();fsync_dir(dst.parent)
  else:
   tmp=temp_for(dst,path(backup,name));os.replace(tmp,dst);fsync_dir(dst.parent)
 # Delete only the newly created empty compact-arena directory, not any other data.
 new=base/'config/copimine/compact-arena'
 if new.exists() and new.is_dir() and not any(new.iterdir()):new.rmdir();fsync_dir(new.parent)
 verify_result('before');j['phase']='ROLLED_BACK';atomic_json(journal,j);print('R41_RELEASE_ROLLBACK_PASS',flush=True)
if ns.rollback:
 assert journal.is_file(),'no transaction receipt'
 j=json.loads(journal.read_text());assert j['manifestSha256']==ns.manifest_sha
 rollback(j);sys.exit(0)
preflight()
if not ns.apply:sys.exit(0)
assert not journal.exists(),'transaction receipt already exists'
j={'manifestSha256':ns.manifest_sha,'phase':'PREPARING','applied':[],'epoch':int(time.time())}
atomic_json(journal,j)
temps={}
try:
 # Prepare and verify every replacement on its destination filesystem before first write.
 for name,v in ops.items():
  if v['after'] is not None:
   dst=path(base,name);temps[name]=temp_for(dst,path(stage,name));assert sha(temps[name])==v['after']
 preflight()
 j['phase']='APPLYING';atomic_json(journal,j)
 # Reset is last, after all region and signed-config CAS replacements.
 ordered=[n for n in ops if n!=event]+[event]
 for name in ordered:
  v=ops[name];dst=path(base,name);assert state(dst)==v['before']
  if v['after'] is None:dst.unlink()
  else:os.replace(temps[name],dst)
  fsync_dir(dst.parent);assert state(dst)==v['after']
  j['applied'].append(name);atomic_json(journal,j)
  if ns.lab_fail_after is not None and len(j['applied'])==ns.lab_fail_after:raise RuntimeError('LAB simulated partial failure')
 verify_result('after')
 j['phase']='COMMITTED';atomic_json(journal,j)
 print('R41_RELEASE_APPLY_PASS changed='+str(len(ops))+' eventNativeReset=true',flush=True)
except BaseException:
 for tmp in temps.values():tmp.unlink(missing_ok=True)
 rollback(j);raise
