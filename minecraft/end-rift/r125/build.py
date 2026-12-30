from pathlib import Path
import sys,hashlib,zipfile,subprocess,os,json,tempfile
d=Path(__file__).parent.resolve()
jar,lab,client,jdk,rig,audio,out=map(lambda s:Path(s).resolve(),sys.argv[1:])
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
if sha(jar)!='ac5649be44f4f14fb0ac7778eb9a711d5a950a5cdaf3743d2e72482584e5009b':raise ValueError('R124 SHA mismatch')
cp=[jar,client,*[p for sub in ('api','libraries','versions') for p in (lab/sub).rglob('*.jar')]]
out.mkdir(exist_ok=True)
def run(tool,args):
 f=out/(tool+'.args')
 f.write_text('\n'.join('"'+str(a).replace(chr(92),'/')+'"' for a in args),encoding='utf8')
 subprocess.run([jdk/(tool+'.exe'),'@'+str(f)],check=True)
with tempfile.TemporaryDirectory(dir=out) as tmp:
 cls=Path(tmp)
 run('javac',['--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',cls,*d.glob('src/*.java'),*d.glob('bind/*.java'),*d.glob('tests/*.java')])
 classpath=os.pathsep.join(map(str,[cls,*cp]))
 with zipfile.ZipFile(jar) as base:
  def collect():
   return {f.relative_to(cls).as_posix():f.read_bytes() for f in (cls/'me').rglob('*.class') if not f.name.startswith('QA125')}
  for hook in ['VictoryConsumePatch','SCross','TPatch','FinishBind']:
   patch=cls/'inputs.zip'
   with zipfile.ZipFile(patch,'w') as z:
    edited=collect()
    for name in base.namelist():
     if name.startswith('me/copimine/') and name.endswith('.class'):z.writestr(name,edited.get(name) or base.read(name))
   run('java',['-cp',classpath,hook,patch,cls])
  edited=collect()
  edited.update({p.relative_to(d/'resources').as_posix():p.read_bytes() for p in (d/'resources').rglob('*') if p.is_file()})
  with zipfile.ZipFile(rig) as r:
   for name in r.namelist():
    if name.endswith(('/neutral.png','/rapture_reflection.fsh')):edited[name]=r.read(name)
  assert len([n for n in edited if n.endswith(('/neutral.png','/rapture_reflection.fsh'))])==2
  # R10 submits its own shoulder rig. Remove the superseded R6 submit hook only.
  sockets='copimine.arenaiv.client.mixins.json'
  arena=json.loads(base.read(sockets))
  arena['client'].remove('SealAscensionSocketMixin')
  edited[sockets]=json.dumps(arena).encode()
  f=json.loads(base.read('fabric.mod.json'))
  mix='copimine.r125.material.mixins.json'
  f['mixins'].append(dict(config=mix,environment='client'))
  edited['fabric.mod.json']=json.dumps(f,ensure_ascii=False).encode()
  edited[mix]=json.dumps(dict(required=True,minVersion='0.8',package='me.copimine.r6rig.mixin',compatibilityLevel='JAVA_25',client=['RenderTypeFactory','SceneHud'],injectors=dict(defaultRequire=1))).encode()
  if sha(audio)!='13b6e74e9a8d90c9a06290806a45120232eb513e12617a2ac3ee338dbfd3eb97':raise ValueError("R10 cue mismatch")
  edited['assets/copimine/sounds/end_rift/r10_transition.ogg']=audio.read_bytes()
  sounds='assets/copimine/sounds.json'
  entries=json.loads(base.read(sounds))
  entries['end_rift/r10_transition']=dict(sounds=[dict(name='copimine:end_rift/r10_transition',stream=True)])
  edited[sounds]=json.dumps(entries,ensure_ascii=False).encode()
  dest=out/'CopiMine-R125-REVIEW-26.4.jar'
  with zipfile.ZipFile(dest,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=2) as z:
   for n in sorted(set(base.namelist())|set(edited)):
    info=zipfile.ZipInfo(n,(2026,12,30,12,0,0));info.compress_type=zipfile.ZIP_DEFLATED
    z.writestr(info,edited.get(n) or base.read(n),compresslevel=2)
  with zipfile.ZipFile(dest) as z:
   assert z.testzip() is None
   for n in base.namelist():
    if n not in edited or any(k in n.lower() for k in ('anticheat','auth','grimlive','cheatguard','watchlist','blacklist','boss_last_seal.ogg','portal','reward')): assert z.read(n)==base.read(n),n
  print(sha(dest),len(edited))
  (out/'delta.txt').write_text('\n'.join(sorted(edited)))
  for name in ['me.copimine.fabric.event.QA125Server','me.copimine.client.QA125Client']:
   if (cls/(name.replace('.','/')+'.class')).exists():run('java',['-Xverify:all','-cp',os.pathsep.join(map(str,[dest,cls,*cp[1:]])),name])

