"""R97: deterministic visual-only release on the exact R96 tested factory. No engineering prototype or QA code in mod."""
from pathlib import Path
import hashlib,json,os,subprocess as S,sys,tempfile,zipfile
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R97.jar';out=w/'CopiMine-R97.1.jar'
def sha(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
assert sha(old)=='e7f2c5d95bd44a6af0b9511be3d377538f66923f8e1485c3b92d74691a576afd'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);j=next((b/'jdk').glob('jdk-*/bin/javac'))
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),str(r/'client/me/copimine/client/brew/BrewLabClient.java')],check=True)
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')};changed['assets/copimine/textures/brew/pressure_scale.png']=(r/'assets/copimine/textures/brew/pressure_scale.png').read_bytes()
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:factory_revision']='R97.1';changed['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R97.1:',out.stat().st_size,sha(out))
