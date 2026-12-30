"""Update only the two opposite vents and legacy intro point on exact T17."""
from pathlib import Path
import hashlib,sys,os,subprocess,tempfile,zipfile
src=Path(__file__).parent.resolve()
mod,lab,out=[Path(x).resolve() for x in sys.argv[1:]]
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(mod)=='02b49f3e882b9f799e9e17ad340a81e86cefd4cb8569db7d33282980d0aac190'
assert not out.exists() and not out.with_suffix('.partial').exists()
j=Path(os.environ['JAVA_HOME'])/'bin'; client=Path(os.environ['COPIMINE_CLIENT_API']);asm=[next((lab/'libraries'/'org'/'ow2'/'asm'/p/'9.10.1').glob('*.jar')) for p in ('asm','asm-tree')]
def cp(*x):return os.pathsep.join(map(str,x))
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);c=t/'classes';c.mkdir()
 subprocess.run([j/'javac','--release','25','-encoding','UTF-8','-cp',cp(*asm),'-d',t,src/'OppositeVentsBind.java'],check=True)
 subprocess.run([j/'java','-cp',cp(t,*asm),'OppositeVentsBind',mod,c],check=True)
 deps=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
 subprocess.run([j/'javac','--release','25','-proc:none','-encoding','UTF-8','-cp',cp(c,mod,client,*deps),'-d',c,src/'SceneWhiteRing.java'],check=True)
 edits={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob('*.class')}
 work=out.with_suffix('.partial')
 with zipfile.ZipFile(mod) as a, zipfile.ZipFile(work,'x') as b:
  for i in a.infolist():b.writestr(i,edits.get(i.filename) if i.filename in edits else a.read(i))
  for n in edits.keys()-set(a.namelist()):b.writestr(n,edits[n],compress_type=zipfile.ZIP_DEFLATED)
 with zipfile.ZipFile(mod) as a,zipfile.ZipFile(work) as b:
  assert b.testzip() is None
  assert [n for n in a.namelist() if a.read(n)!=b.read(n)]==[n for n in a.namelist() if n in {'me/copimine/fabric/event/ForgeChains.class','me/copimine/fabric/event/RiftEffects.class'}]
 work.rename(out);print('TEST ONLY',out,sha(out))
