from pathlib import Path
import tempfile,hashlib,copy,json,zipfile,subprocess,os,argparse
from build import compile_java
p=Path(__file__).parent
def sha(f):
 with open(f,'rb') as s:return hashlib.file_digest(s,'sha256').hexdigest()
bases={'22636310039f2ff08790ad631032457fb7eab879ab1a0d97074cc1dccee8722e','fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c'}
classes=['fabric/event/RiftService','fabric/event/CmEndCommands','fabric/event/EventAdminCommands','fabric/event/WaveClear','fabric/event/EchoNative','fabric/event/EchoAftermath','fabric/event/RouteGuide','endevent/domain/EndRiftObjective','fabric/platform/PlayerHubClient$HubScreen','fabric/platform/ApiModule','fabric/platform/NativeSiteModule','fabric/admin/AdminBridgeOps','fabric/admin/AdminHubServer','client/admin/AdminHubScreen','fabric/dungeon/BuilderScreen']
targets=['me/copimine/'+n+'.class' for n in classes]
new='me/copimine/fabric/event/PublicWaveRoute.class'
def build(base,out,lab,jdk,expected_sha):
 assert sha(base)==expected_sha and not out.exists()
 deps=[f for d in ('versions','libraries','api') for f in (lab/d).rglob('*.jar')]
 asm=[f for f in deps if f.name.startswith('asm') and 'org' in f.parts]
 with zipfile.ZipFile(base) as b,tempfile.TemporaryDirectory(dir=p) as temp:
  t=Path(temp);compile_java(jdk,[base,*deps],[p/'PublicWaveRoute.java'],t/'cls',t/'c.args');compile_java(jdk,asm,[p/'PatchPublicRoute.java'],t/'asm',t/'a.args')
  patch={new:(t/'cls'/new).read_bytes()}; assert new not in b.namelist()
  args=['-Xmx512m','-XX:ActiveProcessorCount=2','-cp',os.pathsep.join(map(str,[t/'asm',*asm])),'PatchPublicRoute']
  f=t/'run.args';f.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),'utf8')
  for i,name in enumerate(targets):
   x=t/f'{i}.in';y=t/f'{i}.out';x.write_bytes(b.read(name));subprocess.run([jdk/'bin/java.exe','@'+str(f),str(x),str(y)],check=True);patch[name]=y.read_bytes()
  with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
   for item in b.infolist():z.writestr(copy.copy(item),patch.get(item.filename,b.read(item)))
   item=zipfile.ZipInfo(new,(2027,1,2,0,0,0));item.compress_type=zipfile.ZIP_DEFLATED;z.writestr(item,patch[new]);z.comment=b.comment
  with zipfile.ZipFile(out) as z:
   assert z.testzip() is None and len(z.namelist())==len(set(z.namelist())) and set(z.namelist())-set(b.namelist())=={new} and not set(b.namelist())-set(z.namelist())
   assert set(n for n in b.namelist() if b.read(n)!=z.read(n))==set(targets)
 report=dict(base=sha(base),patch=sha(out),modified=sorted(targets),added=[new]);out.with_suffix('.entries.json').write_text(json.dumps(report,indent=2),'utf8');print(json.dumps(report,indent=2))
if __name__=='__main__':
 q=argparse.ArgumentParser()
 for n in ('base','out','lab','jdk'):q.add_argument('--'+n,required=True,type=Path)
 q.add_argument('--merged-sha',default=None,help='explicit checksum for independently reviewed composition')
 a=q.parse_args();current=sha(a.base);assert current in bases or a.merged_sha==current
 build(a.base,a.out,a.lab,a.jdk,current)
