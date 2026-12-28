"""Reproducible overlay from the byte-verified R93 user release, not a reconstruction of other modules."""
from pathlib import Path
import os,json,sys,hashlib,subprocess as S,zipfile,tempfile,shutil
r=Path(__file__).resolve().parent
lab=Path(sys.argv[1]).resolve();w=lab/'work'; old=w/'CopiMine-R93.jar'
assert hashlib.file_digest(old.open('rb'),'sha256').hexdigest()=='97179acf103fba845343f2d4934476c7f4cce817e27a63bdaef6cca8a79c61c9'
jdk=next((lab/'jdk').glob('jdk-*/bin/javac'))
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
def compile(files,out,extra=()):
 S.run([str(jdk),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,[*extra,*cp])),'-d',str(out),*map(str,files)],check=True)
def write(z,name,data):
 e=zipfile.ZipInfo(name,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;z.writestr(e,data,compresslevel=6)
with tempfile.TemporaryDirectory() as t:
 tmp=Path(t);classes=tmp/'main';qa=tmp/'tests';classes.mkdir();qa.mkdir()
 compile([r/'src/me/copimine/fabric/brew/BrewCheckpoint.java',r/'src/me/copimine/fabric/brew/BrewWork.java',r/'src/me/copimine/fabric/brew/BrewWire.java',r/'client/me/copimine/client/brew/WorkerMotion.java',*sorted((r/'client/me/copimine/client/brew/mixin').glob('Worker*.java')),r/'src/me/copimine/fabric/brew/BrewLabModule.java',r/'src/me/copimine/fabric/brew/BrewGolemManager.java',r/'client/me/copimine/client/brew/BrewLabClient.java'],classes)
 compile([r/'tests/BrewLabTrial.java',r/'tests/FactoryRegulator.java'],qa,[classes])
 changed={f.relative_to(classes).as_posix():f.read_bytes() for f in classes.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(w/'CopiMine-R96.jar','w') as o:
  meta=json.loads(i.read('fabric.mod.json')); meta.setdefault('custom',{})['copimine:factory_revision']='R96'
  mix='copimine.brew-worker.client.mixins.json'; meta.setdefault('mixins',[]).append({'config':mix,'environment':'client'}); changed[mix]=(r/'assets'/mix).read_bytes()
  changed['fabric.mod.json']=(json.dumps(meta,sort_keys=False,ensure_ascii=False,indent=2)+'\n').encode()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):write(o,k,v)
 with zipfile.ZipFile(lab/'brew96-qa-only.jar','w') as z, zipfile.ZipFile(w/'brew-only.jar') as oldqa:
  write(z,'fabric.mod.json',oldqa.read('fabric.mod.json'))
  for f in sorted(qa.rglob('*.class')):write(z,f.relative_to(qa).as_posix(),f.read_bytes())
 print('R96:',(w/'CopiMine-R96.jar').stat().st_size,hashlib.file_digest((w/'CopiMine-R96.jar').open('rb'),'sha256').hexdigest())
