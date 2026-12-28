"""Reproducible, source-only overlay atop the verified R100; no QA mod or player data."""
from pathlib import Path
import tempfile,hashlib,zipfile,subprocess as S,sys,json,os,shutil
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R100.jar';out=w/'CopiMine-R101.jar'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(old)=='cffe77ca900d6ac8b574ee47886d9383def5b9037df61594b3d46ca4a7483b13'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);exe='javac.exe' if os.name=='nt' else 'javac'
 choices=[*sorted((b/'jdk').glob('jdk-*/bin/'+exe)),*([Path(os.environ['JAVA_HOME'])/'bin'/exe] if os.environ.get('JAVA_HOME') else []),*([Path(shutil.which(exe))] if shutil.which(exe) else [])]
 j=next((k for k in choices if k.is_file()),None)
 if j is None:raise SystemExit('Install JDK 25; set JAVA_HOME or put it under lab/jdk.')
 src=[r/'src/me/copimine/fabric/event/GeyserPlanBoost.java',r/'client/me/copimine/client/VolcanicGeyserOverhaul.java',r/'client/FractureClient.java',r/'client/PhaseThreeScenery.java']
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),*map(str,src)],check=True)
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:event_revision']='R101';changed['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
  # Rename ONLY exact, checked same-length UTF-8 constants so bone names and all third-party assets are untouched.
  klass='me/copimine/client/ChameleonGuardianGeometry.class';code=i.read(klass);remove=set()
  for part in ('Heat','Band','Crust'):
   name='assets/copimineclient/models/entity/rift_kiln/'+part+'.json';lower=name.lower()
   assert name in i.namelist() and lower not in i.namelist()
   oldkey=('rift_kiln/'+part+'.json').encode();newkey=oldkey.lower()
   assert code.count(oldkey)>=1 and len(oldkey)==len(newkey),name
   code=code.replace(oldkey,newkey);changed[lower]=i.read(name);remove.add(name)
  changed[klass]=code
  for f in i.infolist():
   if f.filename not in changed and f.filename not in remove:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R101',out.stat().st_size,sha(out))
