from pathlib import Path
import argparse,tempfile,subprocess,os
from build import compile_java,ROOT
p=argparse.ArgumentParser()
for arg in ('jar','jdk','lab','client-jar','client-libs'):p.add_argument('--'+arg,type=Path,required=True)
a=p.parse_args()
cp=[a.jar,a.client_jar,*[x for d in ('libraries','api') for x in (a.lab/d).rglob('*.jar')],*a.client_libs.rglob('*.jar')]
with tempfile.TemporaryDirectory(dir=ROOT) as temp:
    tmp=Path(temp);classes=tmp/'classes'
    compile_java(a.jdk,cp,[ROOT/'HudWireTrial.java'],classes,tmp/'compile.args')
    opt=tmp/'java.args';q=lambda s:'"'+str(s).replace('\\','/')+'"'
    opt.write_text('\n'.join(['-Djava.awt.headless=true','-Xverify:all','-XX:ActiveProcessorCount=2','-Xmx512m','-cp',q(os.pathsep.join(map(str,[classes,*cp]))),'HudWireTrial']),'utf8')
    subprocess.run([str(a.jdk/'bin/java.exe'),'@'+str(opt)],check=True)
