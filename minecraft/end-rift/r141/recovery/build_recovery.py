"""Scope-limited reproducible R141 source rebuild; requires exact deployed R140 transport or explicit approved rebase digest."""
from pathlib import Path
import argparse, hashlib, subprocess, zipfile, os, copy, tempfile, json
ROOT=Path(__file__).parent
BASE='5d126925a43ad62821e7f611d849ad0613a58cd948587bdf1ecb861debdb056a'
FAMILIES={'me/copimine/fabric/moderation/GriefRollbackEngine','me/copimine/client/moderation/GriefZoneScreen'}
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def compile_java(jdk,cp,src,output,argfile):
 output.mkdir(exist_ok=True,parents=True)
 args=['--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',str(output),*map(str,src)]
 argfile.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),encoding='utf-8')
 exe='javac.exe' if os.name=='nt' else 'javac'
 subprocess.run([str(jdk/'bin'/exe),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','@'+str(argfile)],check=True)
def main(a):
 assert sha(a.base)==a.sha and a.out!=a.base and not a.out.exists(), 'parent digest or destination mismatch'
 libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
 with tempfile.TemporaryDirectory(dir=ROOT) as td:
  tmp=Path(td);cls=tmp/'classes';
  compile_java(a.jdk,[a.base,*libs],[ROOT/'src/me/copimine/fabric/moderation/GriefRollbackEngine.java'],cls,tmp/'server.args')
  compile_java(a.jdk,[cls,a.base,a.lab/'client-api.jar',*libs],[ROOT/'client/me/copimine/client/moderation/GriefZoneScreen.java'],cls,tmp/'client.args')
  new={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')}
  assert all(k[:-6].split('$')[0] in FAMILIES for k in new),list(new)
  with zipfile.ZipFile(a.base) as z,zipfile.ZipFile(a.out,'x') as out:
   for i in z.infolist():out.writestr(copy.copy(i),new.get(i.filename,z.read(i)))
   added=sorted(set(new)-set(z.namelist()))
   for k in added:
    info=zipfile.ZipInfo(k,(2027,1,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;out.writestr(info,new[k])
   out.comment=z.comment
  with zipfile.ZipFile(a.base) as z,zipfile.ZipFile(a.out) as out:
   assert out.testzip() is None and len(out.namelist())==len(set(out.namelist())) and set(z.namelist())<=set(out.namelist())
   changed=sorted(k for k in z.namelist() if z.read(k)!=out.read(k)); assert all(k[:-6].split('$')[0] in FAMILIES for k in changed)
  result={'base':a.sha,'jar':sha(a.out),'added':added,'changed':changed};a.out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(result)
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for arg in ('base','out','lab','jdk'):p.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
 p.add_argument('--sha',default=BASE);main(p.parse_args())
