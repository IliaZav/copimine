from pathlib import Path
import tempfile,subprocess as S,sys,json,zipfile,os
r=Path(__file__).absolute().parent;b=Path(sys.argv[1]).resolve();rev=sys.argv[2];w=b/'work';cp=[w/('CopiMine-R'+rev+'.jar'),w/'map74/client-api.jar',*[f for k in ('libraries','api','versions') for f in (w/'lab'/k).rglob('*.jar')]];out=b/('factory-matrix-qa-'+rev+'.jar')
with tempfile.TemporaryDirectory() as td:
 cls=Path(td);j=next((b/'jdk').glob('jdk-*/bin/javac'));S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(cls),*[str(f) for f in r.glob('*.java')]],check=True)
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
  for f in sorted(cls.rglob('*.class')):z.write(f,f.relative_to(cls))
  z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'copimine_factory_matrix_graph_qa','version':'1.0','environment':'client','entrypoints':{'client':['review.MatrixCamera']}}))
print('Matrix repro fixture built; separate from gameplay JAR')
