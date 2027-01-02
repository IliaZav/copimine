from pathlib import Path
import tempfile,hashlib,copy,json,zipfile,subprocess,os
from build import compile_java
p=Path(__file__).parent
def sha(f):
 with open(f,'rb') as s:return hashlib.file_digest(s,'sha256').hexdigest()
def build(base,out,lab,jdk):
 assert sha(base)=='751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398'
 assert not out.exists()
 deps=[f for d in ('versions','libraries','api') for f in (lab/d).rglob('*.jar')]
 assembly=[f for f in deps if f.name.startswith('asm') and 'org' in f.parts]
 mod='me/copimine/fabric/event/WaveFiveEncounter.class';new='me/copimine/fabric/event/WaveFivePresence.class'
 with zipfile.ZipFile(base) as b,tempfile.TemporaryDirectory(dir=p) as temp:
  t=Path(temp);compile_java(jdk,[base,*deps],[p/'src/WaveFivePresence.java'],t/'cls',t/'c.args')
  compile_java(jdk,assembly,[p/'PatchFive.java'],t/'asm',t/'a.args')
  i=t/'in';o=t/'out';i.write_bytes(b.read(mod))
  args=['-Xmx512m','-XX:ActiveProcessorCount=2','-cp',os.pathsep.join(map(str,[t/'asm',t/'cls',base,*deps])),'PatchFive',str(i),str(o)]
  f=t/'run.args';f.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),'utf8')
  subprocess.run([jdk/'bin/java.exe','@'+str(f)],check=True)
  assert new not in b.namelist()
  with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
   for item in b.infolist():z.writestr(copy.copy(item),o.read_bytes() if item.filename==mod else b.read(item))
   item=zipfile.ZipInfo(new,(2027,1,2,0,0,0));item.compress_type=zipfile.ZIP_DEFLATED;z.writestr(item,(t/'cls'/new).read_bytes());z.comment=b.comment
  with zipfile.ZipFile(out) as z:
   assert z.testzip() is None and len(z.namelist())==len(set(z.namelist())) and set(z.namelist())-set(b.namelist())=={new} and not set(b.namelist())-set(z.namelist())
   assert [n for n in b.namelist() if b.read(n)!=z.read(n)]==[mod]
 print(json.dumps(dict(base=sha(base),patch=sha(out),modified=[mod],added=[new]),indent=2))
if __name__=='__main__':
 import argparse
 q=argparse.ArgumentParser()
 for n in ('base','out','lab','jdk'):q.add_argument('--'+n,required=True,type=Path)
 a=q.parse_args();build(a.base,a.out,a.lab,a.jdk)
