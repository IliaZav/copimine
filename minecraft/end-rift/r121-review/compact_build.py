"""Local-only candidate. Source hash and output names verified before any write."""
from pathlib import Path
import json,hashlib,sys,os,subprocess,tempfile,zipfile
src=Path(__file__).resolve().parent
base,lab,out=[Path(x).resolve() for x in sys.argv[1:4]]
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(base)=='a64a18ee803f8bd038131276ab81696538054c7f273e9c3dd8623fd4774fe0ef'
assert not out.exists() and not out.with_suffix('.partial').exists()
j=Path(os.environ['JAVA_HOME'])/'bin'; client=Path(os.environ['COPIMINE_CLIENT_API']);asm=[next((lab/'libraries'/'org'/'ow2'/'asm'/p/'9.10.1').glob('*.jar')) for p in ('asm','asm-tree')]
def cp(*x):return os.pathsep.join(map(str,x))
with tempfile.TemporaryDirectory() as tmp:
 t=Path(tmp); c=t/'out';c.mkdir()
 subprocess.run([j/'javac','--release','25','-encoding','UTF-8','-cp',cp(*asm),'-d',t,src/'CompactBind.java'],check=True)
 subprocess.run([j/'java','-cp',cp(t,*asm),'CompactBind',base,c],check=True)
 deps=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
 subprocess.run([j/'javac','--release','25','-proc:none','-encoding','UTF-8','-cp',cp(c,base,client,*deps),'-d',c,src/'CompactFlow.java',src/'CompactHands.java',src/'CompactHandMotion.java',src/'BakedPalm.java',src/'CompactGripPath.java',src/'CompactGripMap.java',src/'CompactLanding.java',src/'CompactRingShape.java',src/'CalderaLakes.java',src/'MeteorGuards.java',src/'MeteorChunkSave.java',src/'LongKiln.java',src/'ArenaAmbient.java',src/'AmbientBind.java',src/'KilnFlood.java',src/'VoidModels.java',src/'VoidSpeed.java'],check=True)
 edits={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob('*.class')}
 with zipfile.ZipFile(base) as orig:
  edits['assets/copimine/items/kiln_void_shard.json']=json.dumps({'model':{'type':'minecraft:model','model':'copimine:item/kiln_void_shard'}}).encode();edits['assets/copimine/models/item/kiln_void_shard.json']=orig.read('assets/copimine/models/item/rift_charge.json')
  rec=json.loads(orig.read('fabric.mod.json'));cfg='copimine.compact-pools.mixins.json';rec['mixins'].append(cfg);rec['entrypoints'].setdefault('server',[]).append('me.copimine.fabric.event.ArenaAmbient');acfg='copimine.arena-ambient.mixins.json';rec['mixins'].append(acfg);edits[acfg]=json.dumps(dict(required=True,package='me.copimine.fabric.ambient',compatibilityLevel='JAVA_25',mixins=['ScopedSpawns','AmbientOrigin'],injectors=dict(defaultRequire=1))).encode()
  edits['fabric.mod.json']=json.dumps(rec,ensure_ascii=False,indent=2).encode()
  edits[cfg]=json.dumps(dict(required=True,package='me.copimine.fabric.meteor',compatibilityLevel='JAVA_25',mixins=['PoolFluid','PoolBucket','PoolPiston','PoolMine','PoolBlast','MeteorChunkSave'],injectors=dict(defaultRequire=1))).encode()
 work=out.with_suffix('.partial')
 with zipfile.ZipFile(base) as a, zipfile.ZipFile(work,'x') as b:
  for i in a.infolist():b.writestr(i,edits.get(i.filename) if i.filename in edits else a.read(i))
  for n in edits.keys()-set(a.namelist()):b.writestr(n,edits[n],compress_type=zipfile.ZIP_DEFLATED)
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(work) as b:
  assert b.testzip() is None
  assert [n for n in a.namelist() if a.read(n)!=b.read(n)]==[n for n in a.namelist() if n in edits]
 work.rename(out);print('TEST ONLY',out,sha(out))

