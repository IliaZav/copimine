"""Build the W4 overlay from the exact published R138 base; use only supplied dependencies."""
from pathlib import Path
import copy,json,os,zipfile,subprocess,hashlib,argparse,tempfile
ROOT=Path(__file__).resolve().parent
BASE="751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398"
PATCHED=["me/copimine/fabric/WaveFourRules","me/copimine/fabric/WaveFourFrame","me/copimine/fabric/event/RunState","me/copimine/fabric/event/WaveFourObeliskTerrain","me/copimine/fabric/event/WaveFourEncounter","me/copimine/client/WaveFourObeliskMesh","me/copimine/fabric/event/ObeliskBall","me/copimine/fabric/event/OwnedSurfaces","me/copimine/fabric/RiftMobs$Riftling"]
def invoke(bin,args,wd):
 f=wd/(bin.stem+".args");f.write_text("\n".join('"'+str(a).replace('\\','/')+'"' for a in args),encoding="utf-8")
 subprocess.run([bin,"@"+str(f)],check=True)
def digest(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def build(a):
 if digest(a.base)!=BASE:raise ValueError("Wrong baseline")
 jdk=a.jdk/'bin'; deps=[a.base,*[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')],a.client,*a.clientlibs.rglob('*.jar')]
 with tempfile.TemporaryDirectory(dir=ROOT) as td,zipfile.ZipFile(a.base) as z:
  w=Path(td);out=w/'out';out.mkdir();pc=w/'patch';pc.mkdir()
  cp=os.pathsep.join(map(str,deps))
  invoke(jdk/'javac.exe',['--release','25','-encoding','UTF-8','-proc:none','-cp',cp,'-d',out,*sorted((ROOT/'src').glob('*.java'))],w)
  invoke(jdk/'javac.exe',['--release','25','-proc:none','-cp',cp,'-d',pc,ROOT/'tools/PatchFour.java'],w)
  for n in PATCHED:
   f=out/(n+'.class');f.parent.mkdir(exist_ok=True,parents=True);f.write_bytes(z.read(n+'.class'))
  invoke(jdk/'java.exe',['-XX:ActiveProcessorCount=2','-Xmx650m','-cp',str(pc)+os.pathsep+str(out)+os.pathsep+cp,'PatchFour',out,*PATCHED],w)
  meta=json.loads(z.read('fabric.mod.json'));name='copimine.w4-linear.client.mixins.json'
  meta['mixins'].append({'config':name,'environment':'client'})
  delta={p.relative_to(out).as_posix():p.read_bytes() for p in out.rglob('*.class')}
  delta['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
  delta[name]=(json.dumps(dict(required=True,package="me.copimine.w4.clientmixin",compatibilityLevel="JAVA_25",client=["W4LinearOrbMixin","W4FireballSpriteMixin"],injectors={"defaultRequire":1}),indent=2)+'\n').encode()
  with zipfile.ZipFile(a.out,'w') as dst:
   for item in z.infolist():dst.writestr(copy.copy(item),delta.get(item.filename,z.read(item)))
   for n in sorted(set(delta)-set(z.namelist())):
    item=zipfile.ZipInfo(n,(2027,1,2,0,0,0));item.compress_type=zipfile.ZIP_DEFLATED;dst.writestr(item,delta[n])
   dst.comment=z.comment
  with zipfile.ZipFile(a.out) as new:
   assert new.testzip() is None and not set(z.namelist())-set(new.namelist())
   assert {n for n in new.namelist() if n not in z.namelist() or z.read(n)!=new.read(n)}==set(delta)
  report=dict(sha256=digest(a.out),base=BASE,entries=sorted(delta));a.out.with_suffix('.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for n in ('base','jdk','lab','client','clientlibs','out'):p.add_argument('--'+n,type=Path,required=True)
 build(p.parse_args())
