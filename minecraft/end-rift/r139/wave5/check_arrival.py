from pathlib import Path
import tempfile,subprocess,os,argparse
from build import compile_java
p=Path(__file__).parent
if __name__=='__main__':
 q=argparse.ArgumentParser()
 for name in ('jar','jdk','lab'):q.add_argument('--'+name,required=True,type=Path)
 a=q.parse_args()
 libs=[z for d in ('versions','libraries','api') for z in (a.lab/d).rglob('*.jar')]
 with tempfile.TemporaryDirectory(dir=p) as temp:
  d=Path(temp);compile_java(a.jdk,[a.jar,*libs],[p/'ArrivalContract.java'],d/'cls',d/'j.args')
  args=['-Xmx250m','-XX:ActiveProcessorCount=2','-cp',os.pathsep.join(map(str,[d/'cls',a.jar,*libs])),'me.copimine.fabric.event.ArrivalContract']
  (d/'run.args').write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),'utf8')
  subprocess.run([a.jdk/'bin/java.exe','@'+str(d/'run.args')],check=True)
