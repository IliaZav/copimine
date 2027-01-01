import pathlib,subprocess,sys,os,zipfile,shutil,json,socket,secrets,hashlib,time
root=pathlib.Path(__file__).parent
prev=pathlib.Path(r'D:\Desktop\Copimine\dot-grim-noslow-20270102')
lab=pathlib.Path(r'D:\Desktop\Copimine\event-2612\lab')
cloud=pathlib.Path(r'D:\Desktop\Copimine\dot-grim-cloud-20270101')
jdk=pathlib.Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot')
base=pathlib.Path(sys.argv[1]).resolve(); label=sys.argv[2]; world=root/label; world.mkdir(exist_ok=False)
classes=world/'classes'; classes.mkdir(); mods=world/'mods';mods.mkdir()
libs=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
extra=[p for p in prev.glob('*.jar') if not p.name.startswith('CopiMine')]
cp=os.pathsep.join(map(str,[base,*libs,*extra])); src=[root/'tests'/'DamageRegistryTrial.java']
subprocess.run([str(jdk/'bin'/'javac'),'-J-Xmx384m','--release','25','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,src)],check=True)
shutil.copy(base,mods/'CopiMine.jar')
for dep in ('grim.jar','lp.jar','CopiMine-Cloud-26.4.jar','copimine-sqlite-jdbc.jar'):shutil.copy(cloud/dep,mods/dep)
shutil.copytree(cloud/'libs',mods/'luckperms/libs')
with zipfile.ZipFile(mods/'trial-only.jar','w') as z:
 z.writestr('fabric.mod.json',json.dumps(dict(schemaVersion=1,id='cm_trial_damage_registry',version='1.0.0',environment='server',entrypoints={'server':['qa.DamageRegistryTrial']})))
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
shutil.copy(lab/'eula.txt',world)
(world/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nlevel-name=disposable\nenable-rcon=false\nenable-query=false\nonline-mode=true\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nmax-tick-time=180000\n')
(world/'loopback-fixture.marker').touch(); (world/'fixture.bin').write_bytes(bytes(32)); cfg=world/'config/copimine';cfg.mkdir(parents=True);shutil.copy(cloud/'alchemy.json',cfg/'alchemy.json')
(cfg/'auth.properties').write_text('enabled=false\n'); (cfg/'anticheat.properties').write_text('enabled=true\nattestTimeoutTicks=260\n'); (cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
def port():
 with socket.socket() as sock:
  sock.bind(('127.0.0.1',0));return str(sock.getsockname()[1])
env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')};env.update(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT=port(),COPIMINE_AC_APPEAL_PORT=port(),COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_hex(32))
serverlibs=[p for d in ('versions','libraries') for p in (lab/d).rglob('*.jar')]
cmd=[str(jdk/'bin/java'),'-XX:ActiveProcessorCount=2','-Xms128m','-Xmx1152m','-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(serverlibs[0]),'-cp',os.pathsep.join(map(str,serverlibs)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
with (world/'trial.log').open('wb') as f: r=subprocess.run(cmd,cwd=world,env=env,stdout=f,stderr=subprocess.STDOUT,stdin=subprocess.PIPE,timeout=160)
s=(world/'trial.log').read_text('utf8',errors='replace')
for line in s.splitlines():
 if any(x in line for x in ('R137_DAMAGE_','Unknown registry entry','COPIMINE_PE_DAMAGE','Mixin apply failed','Exception','Caused by:')):print(line)
ok=r.returncode==0 and 'R137_DAMAGE_PASS' in s and 'R137_DAMAGE_FAIL' not in s
print('TRIAL',label,'PASS' if ok else 'FAIL','exit',r.returncode,'jar',hashlib.file_digest(base.open('rb'),'sha256').hexdigest(),flush=True)
sys.exit(0 if ok else 1)
