"""Reproducible, source-only overlay atop the verified R99; no QA mod or player data."""
from pathlib import Path
import tempfile,hashlib,zipfile,subprocess as S,sys,json,os,shutil
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R99.jar';out=w/'CopiMine-R100.jar'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(old)=='9f15533ca8a6accd0ca89fc44e57b525e699f944d5a2f477acf9b16a7b0ce837'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);exe='javac.exe' if os.name=='nt' else 'javac'
 choices=[*sorted((b/'jdk').glob('jdk-*/bin/'+exe)),*([Path(os.environ['JAVA_HOME'])/'bin'/exe] if os.environ.get('JAVA_HOME') else []),*([Path(shutil.which(exe))] if shutil.which(exe) else [])]
 j=next((k for k in choices if k.is_file()),None)
 if j is None:raise SystemExit('Install JDK 25; set JAVA_HOME or put it under lab/jdk.')
 sf=r/'src/me/copimine/fabric';cf=r/'client/me/copimine/client/brew'
 src=[sf/'brew'/(x+'.java') for x in 'BrewAir BrewAirFrame BrewContracts BrewSoot BrewLabModule BrewGolemManager BrewWire'.split()]+[sf/'packmixin'/(x+'.java') for x in 'WorkshopCropMixin WorkshopAxeMixin BrewAnchorGenerationMixin'.split()]+[sf/'narcotics/NarcoticsModule.java']+[cf/(x+'.java') for x in 'BrewLabClient BrewSteamState BrewAirView mixin/LabSteamUniform'.split()]
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),*map(str,src)],check=True)
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:factory_revision']='R100';mix='copimine.brew-contract.mixins.json';m=json.loads(i.read(mix));m['mixins']=[n for n in m['mixins'] if n!='BoundBrushMixin']+['WorkshopCropMixin','WorkshopAxeMixin']
  for n,v in [('fabric.mod.json',meta),(mix,m)]:changed[n]=(json.dumps(v,ensure_ascii=False,indent=2)+'\n').encode()
  f=r/'assets/assets/copimine/textures/brew/industrial_soot.png';changed[f.relative_to(r/'assets').as_posix()]=f.read_bytes()
  changed['assets/copimine/shaders/post/lab_steam.fsh']=(r/'assets/copimine/shaders/post/lab_steam.fsh').read_bytes()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R100',out.stat().st_size,sha(out))
