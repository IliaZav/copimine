from pathlib import Path
import tempfile,subprocess,os,sys
from build import compile_java
q=Path(__file__).parent
base,candidate,client,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:])
dep=[client/'versions/26.4/26.4.jar',*sorted((client/'libraries').rglob('*.jar')),*sorted((lab/'api').rglob('*.jar'))]
for edited,p in [(False,base),(True,candidate)]:
 with tempfile.TemporaryDirectory(dir=q) as temp:
  td=Path(temp);cp=[p,*dep];compile_java(jdk,cp,[q/'GaitTrial.java'],td/'c',td/'compile.args')
  argv=['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx512m','-Xverify:all','-cp',os.pathsep.join(map(str,[td/'c',*cp])),'me.copimine.client.GaitTrial',str(edited).lower()]
  af=td/'run.args';af.write_text(chr(10).join(chr(34)+str(a).replace(chr(92),'/')+chr(34) for a in argv),encoding='utf-8')
  subprocess.run([str(jdk/'bin/java'),'@'+str(af)],check=True)
