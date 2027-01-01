"""Build the isolated wave clear overlay on the exact accepted R134 binary."""
from pathlib import Path
import argparse,hashlib,os,subprocess,tempfile,zipfile,json
ROOT=Path(__file__).resolve().parent
BASE_SHA='eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038'
P='me/copimine/fabric/event/'
CHANGED={P+'CmEndCommands.class',P+'RiftService.class'}
ADDED={P+'WaveClear.class'}
def sha(path):
 with Path(path).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def compile_java(jdk,cp,sources,out):
 out.mkdir(parents=True,exist_ok=True)
 subprocess.run([str(jdk/'bin/javac'),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','--release','25','-proc:none','-encoding','UTF-8',
                 '-cp',os.pathsep.join(map(str,cp)),'-d',str(out),*map(str,sources)],check=True)
def main(a):
 assert sha(a.base)==BASE_SHA,'Expected exact R134'
 assert not a.out.exists(),'Refusing overwrite'
 deps=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
 asm=[p for p in deps if p.name.startswith(('asm-9','asm-tree-9'))]
 assert len(asm)==2,asm
 with tempfile.TemporaryDirectory(prefix='wave-clear-build-',dir=ROOT) as td:
  w=Path(td);classes=w/'classes';tools=w/'tools'
  compile_java(a.jdk,[a.base,*deps],[ROOT/'src'/P/'WaveClear.java'],classes)
  compile_java(a.jdk,asm,[ROOT/'PatchWaveClear.java'],tools)
  with zipfile.ZipFile(a.base) as z:
   for key in sorted(CHANGED):
    src=w/'input'/key;src.parent.mkdir(parents=True,exist_ok=True);src.write_bytes(z.read(key))
    subprocess.run([str(a.jdk/'bin/java'),'-cp',os.pathsep.join(map(str,[tools,*asm])),'PatchWaveClear',str(src),str(classes/key)],check=True)
   updates={p.relative_to(classes).as_posix():p for p in classes.rglob('*.class')}
   assert set(updates)==CHANGED|ADDED,list(updates)
   with zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
    for info in z.infolist():out.writestr(info,updates[info.filename].read_bytes() if info.filename in updates else z.read(info))
    for k in sorted(ADDED):out.write(updates[k],k)
 with zipfile.ZipFile(a.base) as old,zipfile.ZipFile(a.out) as new:
  assert new.testzip() is None and len(set(new.namelist()))==len(new.namelist())
  assert set(new.namelist())-set(old.namelist())==ADDED
  assert set(old.namelist())<=set(new.namelist())
  changed={k for k in old.namelist() if old.read(k)!=new.read(k)}
  assert changed==CHANGED,changed
  report={'base':BASE_SHA,'candidate':sha(a.out),'changed':sorted(changed),'added':sorted(ADDED),'other_byte_identical':len(old.namelist())-len(changed)}
  print(json.dumps(report,indent=2));Path(str(a.out)+'.entries.json').write_text(json.dumps(report,indent=2)+'\n','utf-8')
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for name in ('base','lab','jdk','out'):p.add_argument('--'+name,type=lambda s:Path(s).resolve(),required=True)
 main(p.parse_args())
