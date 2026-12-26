from pathlib import Path
import zipfile,io,sys,subprocess,hashlib,os,json,shutil,socket
base=Path(__file__).resolve().parents[1]
os.chdir(base)
jar=next(Path('inputs').rglob('*Crowd-R72*.jar')).resolve()
assert hashlib.sha256(jar.read_bytes()).hexdigest()=='c01862f942f2dddbb0f9ba69733e90eebb2ccc628cb94deee7f6dcd3a588d227'
lab=base/'lab'
api=lab/'api'
api.mkdir(exist_ok=True)
with zipfile.ZipFile(jar) as z:
 (api/'dungeon.jar').write_bytes(z.read('META-INF/jars/copimine-dungeon-workshop-d16.jar'))
 with zipfile.ZipFile(io.BytesIO(z.read(next(n for n in z.namelist() if n.startswith('META-INF/jars/fabric-api-'))))) as a:
  for n in a.namelist():
   if n.endswith('.jar'):(api/Path(n).name).write_bytes(a.read(n))
cp=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
def compile_java(files,output,extra=[]):
 subprocess.run(['javac','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[*extra,jar,*cp])),'-d',output,*files],check=True)
out=Path('classes75')
if out.exists():shutil.rmtree(out)
out.mkdir(exist_ok=True)
compile_java(list(Path('r73/src').rglob('*.java')),out)
if 'qa' in sys.argv:
 d=Path('source/R71/event-dev/review/boss71/observer/qa/me/copimine/fabric/event')
 qa=Path('qa-classes')
 compile_java([Path('r73/tests/NativePhaseThreeTrial.java') if n=='NativePhaseThreeTrial' else d/(n+'.java') for n in ('FurnaceFixture','NativePhaseThreeTrial','PersonalWaveReviewServer')],qa,[out])
 (qa/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='boss_iii_native_fixture',version='0.1.0',environment='server',entrypoints={'server':['me.copimine.fabric.event.NativePhaseThreeTrial']})))
 subprocess.run(['jar','cf','test-only.jar','-C',qa,'.'],check=True)

tools=Path('tools-classes')
compile_java([Path('r73/DirectorySyncPatch.java')],tools)
for cls in ('FurnaceLease','OwnedSurfaces'):
 lease=f'me/copimine/fabric/event/{cls}.class'
 with zipfile.ZipFile(jar) as z:
  (tools/'lease.bin').write_bytes(z.read(lease))
 subprocess.run(['java','-cp',os.pathsep.join(map(str,[tools,*cp])),'DirectorySyncPatch',tools/'lease.bin',out/lease],check=True)
client=Path("map74/client-api.jar")
assert hashlib.sha1(client.read_bytes()).hexdigest()=="4c2bf9e253762186ec9d85a4583ace96caa2a82e"
compile_java(list(Path('r73/client').glob('*.java')),out,[out,client])
compile_java([Path("r73/MotionPatch.java")],tools)
for name in ["GuardianMotion","NativeRenderers$EchoModel","SiegeModel"]:
 entry=f"me/copimine/client/{name}.class"
 with zipfile.ZipFile(jar) as z:(tools/'input.bin').write_bytes(z.read(entry))
 subprocess.run(['java','-cp',os.pathsep.join(map(str,[tools,*cp])),'MotionPatch',tools/'input.bin',out/entry],check=True)
target=Path("CopiMine-R75.jar")
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target,'w') as dest:
 overlay={p.relative_to(out).as_posix():p for p in out.rglob('*.class')}
 assert all(n.startswith(('me/copimine/fabric/event/','me/copimine/fabric/KilnMotion','me/copimine/client/')) for n in overlay)
 for n in z.namelist()+sorted(set(overlay)-set(z.namelist())):
  data=overlay[n].read_bytes() if n in overlay else z.read(n)
  info=zipfile.ZipInfo(n,(2026,12,26,0,0,0))
  dest.writestr(info,data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=7)
with zipfile.ZipFile(jar) as z,zipfile.ZipFile(target) as d:
 assert set(z.namelist())|set(overlay)==set(d.namelist())
 changes=[n for n in z.namelist() if z.read(n)!=d.read(n)]
 assert set(changes)<=set(overlay)
 print('Changed:',changes)
print(hashlib.sha256(target.read_bytes()).hexdigest())
