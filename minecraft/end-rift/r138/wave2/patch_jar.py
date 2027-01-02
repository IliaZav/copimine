from pathlib import Path
import copy,argparse,hashlib,json,os,subprocess,tempfile,zipfile
from build import compile_java,ROOT
BASE='130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd'
hashfile=lambda p: hashlib.file_digest(open(p,'rb'),'sha256').hexdigest()
def patch(a):
 assert hashfile(a.reference)==BASE and not a.out.exists()
 deps=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
 asm=[p for p in deps if p.name.startswith('asm') and 'org' in p.parts]
 assert asm
 with tempfile.TemporaryDirectory(dir=ROOT) as td,zipfile.ZipFile(a.reference) as ref,zipfile.ZipFile(a.base) as z:
  t=Path(td);cls=t/'c';pc=t/'p';assert z.testzip() is None
  compile_java(a.jdk,[a.base,*deps],[ROOT/'src/WaveTwoProgressWire.java',ROOT/'src/WaveTwoProgressServer.java'],cls,t/'server.args')
  compile_java(a.jdk,[cls,a.base,a.client_jar,*deps,*a.client_libs.rglob('*.jar')],[ROOT/'src/WaveTwoProgressHud.java'],cls,t/'client.args')
  compile_java(a.jdk,asm,[ROOT/'tools/PatchW2.java'],pc,t/'asm.args')
  delta={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')};new=set(delta)
  assert len(new)==3 and not new.intersection(z.namelist())
  changed={'personal':'me/copimine/fabric/event/WaveTwoPersonal.class','broadcast':'me/copimine/fabric/event/RiftService.class','server':'me/copimine/fabric/event/CheckpointServer.class','hud':'me/copimine/client/EventHud.class'}
  for op,n in changed.items():
   assert ref.read(n)==z.read(n),f'overlapping edit in {n}'
   s=t/(op+'.in');d=t/(op+'.out');s.write_bytes(z.read(n))
   subprocess.run([a.jdk/'bin/java.exe','-cp',os.pathsep.join(map(str,[pc,*asm])),'PatchW2',op,s,d],check=True)
   delta[n]=d.read_bytes()
  with zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
   for item in z.infolist():out.writestr(copy.copy(item),delta.get(item.filename,z.read(item)))
   for n in sorted(new):
    i=zipfile.ZipInfo(n,(2027,1,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;out.writestr(i,delta[n])
   out.comment=z.comment
  with zipfile.ZipFile(a.out) as out:
   assert out.testzip() is None
   before,after=set(z.namelist()),set(out.namelist());assert len(after)==len(out.namelist())
   assert after-before==new and not before-after and {n for n in before if z.read(n)!=out.read(n)}==set(changed.values())
  report={'base':hashfile(a.base),'candidate':hashfile(a.out),'modified':sorted(changed.values()),'added':sorted(new)}
  print(json.dumps(report,indent=2));a.out.with_suffix('.entries.json').write_text(json.dumps(report,indent=2),'utf8')
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for name in ('base','reference','out','lab','jdk','client-jar','client-libs'):p.add_argument('--'+name,required=True,type=Path)
 patch(p.parse_args())
