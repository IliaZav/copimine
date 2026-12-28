"""Server-leased admin factory diagnostic; overlay exact R97.1 and never include observer/test classes."""
from pathlib import Path
import hashlib,json,os,subprocess as S,sys,tempfile,zipfile
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();w=b/'work';old=w/'CopiMine-R97.1.jar';out=w/'CopiMine-R98.jar'
def sha(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
assert sha(old)=='06d36c53af928d92b288359eb25784708ddde07f5efaafa13c055a474ff027b8'
cp=[old,w/'map74/client-api.jar',*(w/'lab/libraries').rglob('*.jar'),*(w/'lab/api').rglob('*.jar'),*(w/'lab/versions').rglob('*.jar')]
with tempfile.TemporaryDirectory() as td:
 t=Path(td);j=next((b/'jdk').glob('jdk-*/bin/javac'));sf=r/'src/me/copimine/fabric/brew';cf=r/'client/me/copimine/client/brew';src=[sf/'BrewGolemManager.java',sf/'BrewEngineering.java',sf/'BrewBlueprintModule.java',cf/'BrewBlueprintClient.java',cf/'BrewEngineerClient.java',cf/'EngineerScreen.java',cf/'mixin/AdminEngineerMenuMixin.java'];cmd=[str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(t),*map(str,src)];proc=S.run(cmd,capture_output=True,text=True);print(proc.stderr);assert proc.returncode==0,'javac failed'
 changed={f.relative_to(t).as_posix():f.read_bytes() for f in t.rglob('*.class')}
 with zipfile.ZipFile(old) as i,zipfile.ZipFile(out,'w') as o:
  meta=json.loads(i.read('fabric.mod.json'));meta['custom']['copimine:factory_revision']='R98';meta['entrypoints']['main'].append('me.copimine.fabric.brew.BrewEngineering');meta['entrypoints']['client']=[('me.copimine.client.brew.BrewEngineerClient' if x=='me.copimine.client.brew.BrewBlueprintClient' else x) for x in meta['entrypoints']['client']];changed['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode();mix='copimine.brew-worker.client.mixins.json';m=json.loads(i.read(mix));m['client'].append('AdminEngineerMenuMixin');changed[mix]=(json.dumps(m,separators=(',',':'))+'\n').encode()
  for f in i.infolist():
   if f.filename not in changed:o.writestr(f,i.read(f))
  for k,v in sorted(changed.items()):
   e=zipfile.ZipInfo(k,(1980,1,1,0,0,0));e.external_attr=0o644<<16;e.compress_type=zipfile.ZIP_DEFLATED;o.writestr(e,v,compresslevel=6)
 print('R98:',out.stat().st_size,sha(out))
