"""Disposable, loopback-only native server QA on supplied exact release JAR; no GUI."""
import argparse,os,secrets,shutil,socket,subprocess,zipfile,json,hashlib
from pathlib import Path
from build import javac,ROOT
def port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        return str(sock.getsockname()[1])
def run(a):
    root=a.out/a.name;root.mkdir(parents=True,exist_ok=False)
    mods=root/'mods';mods.mkdir()
    cfg=root/'config/copimine';cfg.mkdir(parents=True)
    libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    classes=root/'classes'
    javac(a.jdk,[a.jar,*libs],sorted((ROOT/'native-tests').rglob('*.java')),classes,root,'compile')
    with zipfile.ZipFile(mods/'trial-only.jar','w') as z:
        z.writestr('fabric.mod.json',json.dumps(dict(schemaVersion=1,id='wave1_visual_fixture',version='1.0.0',
            environment='server',entrypoints={'server':['me.copimine.fabric.event.WaveOneImpactNativeTrial']})))
        for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
    shutil.copy2(a.jar,mods/'CopiMine.jar')
    shutil.copy2(a.sqlite,mods/'copimine-sqlite-jdbc.jar')
    shutil.copy2(a.lab/'eula.txt',root)
    shutil.copy2(a.alchemy,cfg/'alchemy.json')
    (root/'loopback-fixture.marker').touch()
    (root/'fixture.bin').write_bytes(bytes(32))
    (cfg/'auth.properties').write_text('enabled=false\n')
    (cfg/'anticheat.properties').write_text('enabled=true\n')
    (cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
    (root/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nlevel-name=disposable-wave1\n'
      'enable-rcon=false\nenable-query=false\nonline-mode=true\nlevel-type=minecraft:flat\ngenerate-structures=false\n'
      'spawn-protection=0\nview-distance=4\nsimulation-distance=4\nmax-tick-time=180000\n')
    cp=[p for d in ('versions','libraries') for p in (a.lab/d).rglob('*.jar')]
    cmd=['-XX:ActiveProcessorCount=2','-Xms192m','-Xmx1800m','-Dcopimine.ac.testMode=true','-Dcopimine.test.wave1=true','-Dcopimine.test.wave2=true','-Dcopimine.test.wave2.members='+str(a.members),'-Dcopimine.test.wave1.expectedEscorts='+str(a.expected_escorts),'-Dcopimine.play.path=fixture.bin',
         '-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9',
         '-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9',
         '-Dfabric.gameJarPath='+str(cp[0]),'-cp',os.pathsep.join(map(str,cp)),
         'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
    argfile=root/'java.args';argfile.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in cmd),encoding='utf-8')
    env={k:v for k,v in os.environ.items() if not k.startswith(('COPIMINE_','CMEND_'))}
    env.update(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT=port(),
        COPIMINE_AC_APPEAL_PORT=port(),COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_hex(32))
    log=root/'trial.log'
    print('TEST',a.name,hashlib.sha256(a.jar.read_bytes()).hexdigest(),log,flush=True)
    with log.open('wb') as f:
        try:rc=subprocess.run([str(a.jdk/'bin/java.exe'),'@'+str(argfile)],cwd=root,env=env,stdout=f,
            stderr=subprocess.STDOUT,stdin=subprocess.PIPE,timeout=400).returncode
        except subprocess.TimeoutExpired:rc=-1
    data=log.read_text('utf-8',errors='replace')
    print('\n'.join(l for l in data.splitlines() if 'W1_VISUAL_NATIVE_' in l),flush=True)
    return 0 if rc==0 and 'W1_VISUAL_NATIVE_PASS' in data and 'W1_VISUAL_NATIVE_FAIL' not in data else 1
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('jar','jdk','lab','sqlite','alchemy'):p.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--name',required=True);p.add_argument('--members',type=int,required=True);p.add_argument('--expected-escorts',type=int,default=5)
    p.add_argument('--out',type=lambda s:Path(s).resolve(),default=ROOT.parent/'native-qa')
    raise SystemExit(run(p.parse_args()))
