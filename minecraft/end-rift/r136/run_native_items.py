import pathlib,subprocess,sys,os,zipfile,shutil,json,socket,secrets,hashlib,time,argparse
root=pathlib.Path(__file__).parent
parser=argparse.ArgumentParser()
for arg in ('jar','lab','jdk','dependencies','cloud-dir','output-dir'):parser.add_argument('--'+arg,type=lambda v:pathlib.Path(v).resolve(),required=True)
parser.add_argument('--label',required=True);a=parser.parse_args()
lab=a.lab; cloud=a.cloud_dir; jdk=a.jdk;base=a.jar;label=a.label;world=a.output_dir/label;world.mkdir(parents=True,exist_ok=False)
classes=world/'classes'; classes.mkdir(); mods=world/'mods';mods.mkdir()
libs=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
extra=[p for p in a.dependencies.glob('*.jar') if not p.name.startswith('CopiMine')]
cp=os.pathsep.join(map(str,[base,*libs,*extra])); src=[root/'tests'/'NativeItemTrial.java']
subprocess.run([str(jdk/'bin'/'javac'),'-J-Xmx384m','--release','25','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,src)],check=True)
shutil.copy(base,mods/'CopiMine.jar')
for dep in ('grim.jar','lp.jar','CopiMine-Cloud-26.4.jar','copimine-sqlite-jdbc.jar'):shutil.copy(cloud/dep,mods/dep)
shutil.copytree(cloud/'libs',mods/'luckperms/libs')
with zipfile.ZipFile(mods/'trial-only.jar','w') as z:
 z.writestr('fabric.mod.json',json.dumps(dict(schemaVersion=1,id='cm_trial_native_items',version='1.0.0',environment='server',entrypoints={'server':['me.copimine.trial.NativeItemTrial']})))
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
cmd=[str(jdk/'bin/java'),'-XX:ActiveProcessorCount=3','-Xms128m','-Xmx1152m','-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(serverlibs[0]),'-cp',os.pathsep.join(map(str,serverlibs)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
with (world/'trial.log').open('wb') as f: r=subprocess.run(cmd,cwd=world,env=env,stdout=f,stderr=subprocess.STDOUT,stdin=subprocess.PIPE,timeout=160)
s=(world/'trial.log').read_text('utf8',errors='replace')
for line in s.splitlines():
 if any(x in line for x in ('R136_','NATIVE_OVERLAY_PRESENT','Failed to encode ItemStack','COPIMINE_PE_ITEM_BRIDGE_READY')):print(line)
ok=r.returncode==0 and 'R136_NATIVE_ITEMS_PASS' in s and 'R136_FAIL' not in s and 'Failed to encode ItemStack' not in s
print('TRIAL',label,'PASS' if ok else 'FAIL','exit',r.returncode,'jar',hashlib.file_digest(base.open('rb'),'sha256').hexdigest(),flush=True)
sys.exit(0 if ok else 1)