"""Build the isolated admin-only R134 overlay from exact published R133."""
from pathlib import Path
import argparse,hashlib,os,subprocess,tempfile,zipfile
ROOT=Path(__file__).resolve().parent
BASE_SHA='42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f'
def digest(path):
 with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def compile_java(jdk,cp,sources,out):
 out.mkdir(parents=True,exist_ok=True)
 subprocess.run([str(jdk/'bin/javac'),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',str(out),*map(str,sources)],check=True)
def main(a):
 assert digest(a.base)==BASE_SHA,'Expected exact deployed R133'
 assert not a.out.exists() and a.out.resolve()!=a.base.resolve(),'refuse overwrite'
 deps=[p for d in ('versions','libraries','api') for p in sorted((a.lab/d).rglob('*.jar'))]
 server_src=[ROOT/'src/me/copimine/fabric/admin'/name for name in ('DeskServer.java','AdminHubRoute.java')]
 client_src=[ROOT/'src/me/copimine/client/DeskReceiver.java',ROOT/'src/me/copimine/client/admin/AdminHubScreen.java']
 asm=[p for p in deps if p.name.startswith(('asm-9','asm-tree-9'))]
 assert len(asm)==2,asm
 with tempfile.TemporaryDirectory(prefix='admin-build-',dir=ROOT) as temp:
  work=Path(temp);classes=work/'classes';tools=work/'tools'
  compile_java(a.jdk,[a.base,*deps],server_src,classes)
  compile_java(a.jdk,[a.client,a.base,*deps],client_src,classes)
  compile_java(a.jdk,asm,[ROOT/'PatchLegacyRoutes.java'],tools)
  with zipfile.ZipFile(a.base) as z:
   for key in ('me/copimine/fabric/admin/AdminModule.class','me/copimine/fabric/RiftClient.class'):
    src=work/'input'/key;src.parent.mkdir(parents=True,exist_ok=True);src.write_bytes(z.read(key))
    subprocess.run([str(a.jdk/'bin/java'),'-cp',os.pathsep.join(map(str,[tools,*asm])),'PatchLegacyRoutes',str(src),str(classes/key)],check=True)
  updates={p.relative_to(classes).as_posix():p for p in classes.rglob('*.class')}
  allowed={'me/copimine/fabric/admin/DeskServer','me/copimine/fabric/admin/AdminHubRoute','me/copimine/client/DeskReceiver','me/copimine/client/admin/AdminHubScreen','me/copimine/fabric/admin/AdminModule','me/copimine/fabric/RiftClient'}
  assert set(k[:-6].split('$')[0] for k in updates)==allowed, list(updates)
  with zipfile.ZipFile(a.base) as old,zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as new:
   assert {k for k in old.namelist() if k.endswith('.class') and k[:-6].split('$')[0] in allowed}==set(updates)-{'me/copimine/fabric/admin/AdminHubRoute.class'}
   for item in old.infolist():
    new.writestr(item,updates[item.filename].read_bytes() if item.filename in updates else old.read(item))
   for key,path in updates.items():
    if key not in old.namelist():new.write(path,key)
  with zipfile.ZipFile(a.base) as old,zipfile.ZipFile(a.out) as new:
   assert new.testzip() is None and len(set(new.namelist()))==len(new.namelist())
   assert set(old.namelist()).issubset(new.namelist())
   changed={k for k in old.namelist() if old.read(k)!=new.read(k)}
   assert changed.issubset(updates),changed-set(updates)
   assert set(new.namelist())-set(old.namelist())=={'me/copimine/fabric/admin/AdminHubRoute.class'}
   print('CHANGED',*sorted(changed),sep='\n')
   print('UNCHANGED', len(old.namelist())-len(changed))
 print('ADMIN_OVERLAY',a.out.name,digest(a.out))
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for name in ('base','lab','jdk','client','out'):p.add_argument('--'+name,type=lambda s:Path(s).resolve(),required=True)
 main(p.parse_args())

