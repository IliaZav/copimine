"""Reproducible, source-only overlay atop the verified R100; no QA mod or player data."""
from pathlib import Path
import tempfile,hashlib,zipfile,subprocess as S,sys,json,os,shutil
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R100.jar';out=w/'CopiMine-R101F.jar'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(old)=='cffe77ca900d6ac8b574ee47886d9383def5b9037df61594b3d46ca4a7483b13'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);exe='javac.exe' if os.name=='nt' else 'javac'
 choices=[*sorted((b/'jdk').glob('jdk-*/bin/'+exe)),*([Path(os.environ['JAVA_HOME'])/'bin'/exe] if os.environ.get('JAVA_HOME') else []),*([Path(shutil.which(exe))] if shutil.which(exe) else [])]
 j=next((k for k in choices if k.is_file()),None)
 if j is None:raise SystemExit('Install JDK 25; set JAVA_HOME or put it under lab/jdk.')
 sf=r/'src/me/copimine/fabric/brew';src=[sf/(name+'.java') for name in ('BrewGraph','BrewLabModule','BrewGolemManager','BrewEngineering')]
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),*map(str,src)],check=True)
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:factory_revision']='R101F';changed['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R101F',out.stat().st_size,sha(out))
