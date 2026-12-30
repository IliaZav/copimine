from pathlib import Path
import os,subprocess,tempfile,sys,json,zipfile
mod,lab=map(lambda p:Path(p).resolve(strict=True),sys.argv[1:]);base=(mod.parent.parent/'CopiMine-R121-26.4.jar').resolve(strict=True)
src=Path(__file__).parent.resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin'
cp=[Path(os.environ['COPIMINE_CLIENT_API']),*[p for d in ('api','libraries','versions') for p in (lab/d).rglob('*.jar')]]
with tempfile.TemporaryDirectory() as tmp:
 tmp=Path(tmp);(tmp/'out').mkdir()
 def execute(exe,args):
  arg=tmp/'args.txt';arg.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in args),encoding='utf8')
  return subprocess.run([str(jdk/(exe+'.exe')),'@'+str(arg)],cwd=tmp,capture_output=True,encoding='utf8',errors='replace')
 def check(res):
  if res.returncode:print((res.stdout+'\n'+res.stderr)[-2300:]);res.check_returncode()
 res=execute('javac',['--release','25','-proc:none','-cp',os.pathsep.join(map(str,[mod,*cp])),'-d',tmp/'out',src/'PresentationProbe.java']);check(res)
 outputs=[];footprints=[]
 for jar in (base,mod):
  res=execute('java',['-Xverify:all','-cp',os.pathsep.join(map(str,[tmp/'out',jar,*cp])),'me.copimine.client.PresentationProbe',*(['check'] if jar==mod else [])]);check(res)
  data={line.rsplit(':',1)[0]:int(line.rsplit(':',1)[1]) for line in res.stdout.splitlines() if line.startswith('draw')}
  assert len(data)==8;outputs.append(data)
  raw=[line for line in res.stdout.splitlines() if line.startswith('footprint:')]
  assert len(raw)==8 and all(int(row.split(':')[-2])>0 for row in raw),raw
  footprints.append(raw)
  if jar==mod:assert 'R121_CLIENT_CLOCK_PASS' in res.stdout
 before,after=outputs
 assert footprints[0]==footprints[1],"hazard fill geometry, colour or light changed"
 assert all(0<a<=before[k] for k,a in after.items())
 assert all(any(after[k]<before[k] for k in after if f in k) for f in ('Cross','Implosion'))
 with zipfile.ZipFile(mod) as z:
  name='assets/copimine/models/item/kiln_lava_tongue.json';m=json.loads(z.read(name))
  assert len(m['elements'])==9 and m['elements'][0]['from'][1]==0 and m['elements'][0]['to'][1]==16
  for el in m['elements']:
   assert el['light_emission']==15 and len(el['faces'])==6 and all(m['textures'].get(f['texture'][1:]) for f in el['faces'].values())
 print('R121_CLIENT_MESH_PASS (no graphical client) outgoing faces, baseline -> candidate:',[(k,v,after[k]) for k,v in before.items()])
 print('R121_CLIENT_CLOCK_PASS; EQUAL HAZARD FOOTPRINT, redundant geometry removed; wall-lava model resources OK (not a visual approval).')
