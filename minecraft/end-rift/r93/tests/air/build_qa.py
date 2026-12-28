"""Compile a separate, local observer mod; accepts only the caller's existing MC26.4 libraries and R100 candidate.
This is never inside the distributable mod and never changes production auth or deployment."""
from pathlib import Path
import tempfile,subprocess as S,sys,json,zipfile
here=Path(__file__).resolve().parent;base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();w=base/'work';prev=here.parent/'contracts';client=w/'map74/client-api.jar';candidate=w/'CopiMine-R100.jar'
assert client.is_file() and candidate.is_file();cp=[candidate,client,*[f for k in ('libraries','api','versions') for f in (w/'lab'/k).rglob('*.jar')]]
sources=[here/(n+'.java') for n in ('AirScene','AirCamera','FactoryCamera')]+[prev/(n+'.java') for n in ('FactoryScene','FactoryGrowth','BuildCamera','RawMovie','EngineerScene','EngineerInspector','EngineerCamera','ContractScene','ContractCamera')]
with tempfile.TemporaryDirectory() as td:
 cls=Path(td);j=next((base/'jdk').glob('jdk-*/bin/javac'))
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',':'.join(map(str,cp)),'-d',str(cls),*sources],check=True)
 with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED) as z:
  for f in sorted(cls.rglob('*.class')):z.write(f,f.relative_to(cls))
  z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'factory_camera_qa','version':'100.0.0','environment':'client','entrypoints':{'client':['review.FactoryCamera']}}))
