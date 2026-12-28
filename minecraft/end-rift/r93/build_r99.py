"""Explicit factory appointment and brushable soot; package only production files atop the verified R98."""
from pathlib import Path
import hashlib,json,os,subprocess as S,sys,tempfile,zipfile
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R98.jar';out=w/'CopiMine-R99.jar'
def sha(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
assert sha(old)=='0a5b07376557d51063e2ce4f5a8d97f94377003388866690e1e0a4bc1b15f152'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);j=next((b/'jdk').glob('jdk-*/bin/javac'));sf=r/'src/me/copimine/fabric/brew';cf=r/'client/me/copimine/client/brew';src=[sf/(n+'.java') for n in ('BrewContracts','BrewSoot','BrewGolemManager','BrewEngineering')]+[r/'src/me/copimine/fabric/packmixin'/(n+'.java') for n in ('BrewAnchorGenerationMixin','BoundBrushMixin')]+[cf/(n+'.java') for n in ('WorkerSootLayer','BrewEngineerClient')]+[cf/'mixin'/(n+'.java') for n in ('WorkerLayerAccess','WorkerRenderMixin')];cmd=[str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),*map(str,src)];proc=S.run(cmd,capture_output=True,text=True);print(proc.stderr);assert proc.returncode==0,'javac failed'
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:factory_revision']='R99';meta['entrypoints']['main'].append('me.copimine.fabric.brew.BrewContracts')
  base='copimine.pack.server.mixins.json';servermix=json.loads(i.read(base));servermix['server'].remove('WorkerBrainMixin')
  mix='copimine.brew-contract.mixins.json';meta['mixins'].append(mix);newmix={'required':True,'minVersion':'0.8','package':'me.copimine.fabric.packmixin','compatibilityLevel':'JAVA_25','mixins':['WorkerBrainMixin','BrewAnchorGenerationMixin','BoundBrushMixin'],'injectors':{'defaultRequire':1}}
  cm='copimine.brew-worker.client.mixins.json';clientmix=json.loads(i.read(cm));clientmix['client'].append('WorkerLayerAccess')
  for name,value in [('fabric.mod.json',meta),(base,servermix),(mix,newmix),(cm,clientmix)]:changed[name]=(json.dumps(value,ensure_ascii=False,indent=2)+'\n').encode()
  for f in (r/'assets/assets/copimine/textures/entity/worker').glob('soot_*.png'):changed[f.relative_to(r/'assets').as_posix()]=f.read_bytes()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R99:',out.stat().st_size,sha(out))
