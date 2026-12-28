from pathlib import Path
import subprocess as S,json,zipfile,os
base=Path(__file__).resolve().parents[1]; root=base/'work'; j=next((base/'jdk').glob('jdk-*/bin/javac'))
cp=lambda dirs: [str(p) for d in dirs for p in (root/d).rglob('*.jar')]
for f,side,n,entry,jar in [('FactoryScene','server','factory_visual_qa','me.copimine.fabric.brew.FactoryScene','factory-fixture'),('FactoryCamera','client','factory_camera_qa','review.FactoryCamera','observer-qa')]:
 out=base/'review-only'/('classes-'+side);out.mkdir(exist_ok=True)
 jars=[str(root/('CopiMine-R'+os.getenv('QA_BUILD_MOD','98')+'.jar')),str(root/'map74/client-api.jar'),*cp(['lab/libraries','lab/api','lab/versions'])]
 S.run([str(j),'--release','25','-encoding','UTF-8','-proc:none','-cp',':'.join(jars),'-d',str(out),str(base/'review-only'/(f+'.java')),*([str(base/'review-only'/k) for k in ('FactoryScene.java','FactoryGrowth.java','BuildCamera.java','RawMovie.java','EngineerScene.java','EngineerInspector.java','EngineerCamera.java','ContractScene.java','ContractCamera.java')] if side=='client' else [])],check=True)
 with zipfile.ZipFile(base/(jar+'.jar'),'w') as z:
  for p in out.rglob('*.class'):z.write(p,str(p.relative_to(out)))
  z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':n,'version':'0.1.0','environment':side,'entrypoints':{side:[entry]}}))
