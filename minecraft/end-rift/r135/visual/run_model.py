from pathlib import Path
import argparse, tempfile, subprocess, os
from build import javac
p=argparse.ArgumentParser()
for arg in ('jar','jdk','lab','client-jar','client-libs'):p.add_argument('--'+arg,type=Path,required=True)
a=p.parse_args()
root=Path(__file__).parent
cp=[a.jar,a.client_jar,*[x for d in ('libraries','api') for x in (a.lab/d).rglob('*.jar')],*a.client_libs.rglob('*.jar')]
with tempfile.TemporaryDirectory(dir=root) as temp:
    tmp=Path(temp);classes=tmp/'classes'
    javac(a.jdk,cp,sorted((root/'tests').rglob('*.java')),classes,tmp,'test')
    opts=tmp/'java.args';q=lambda s:'"'+str(s).replace('\\','/')+'"'
    opts.write_text('\n'.join(['-Djava.awt.headless=true','-XX:ActiveProcessorCount=2','-Xmx512m','-cp',q(os.pathsep.join(map(str,[classes,*cp]))),'me.copimine.client.WaveOneVisualTrial']),'utf8')
    subprocess.run([str(a.jdk/'bin/java'),'@'+str(opts)],check=True)
