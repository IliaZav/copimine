"""Disposable, loopback-only native server QA on supplied exact release JAR; no GUI."""
import argparse,os,secrets,shutil,socket,subprocess,zipfile,json,hashlib
from pathlib import Path
from build import compile_java,ROOT
def port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        return str(sock.getsockname()[1])
def run(a):
    root=ROOT/a.name;root.mkdir(exist_ok=a.cold=="resume")
    if a.physical and a.cold!="resume":shutil.copytree(ROOT/'private-surfaces',root/'private-plan')
    mods=root/'mods';mods.mkdir(exist_ok=True)
    cfg=root/'config/copimine';cfg.mkdir(parents=True,exist_ok=True)
    if a.cold!="resume":(cfg/'cmend-core.properties').write_text('enabled=true\nplayers=2\n')
    libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    classes=root/'classes'
    compile_java(a.jdk,[a.jar,*libs],[ROOT/'tests/CoreSeatTrial.java',ROOT/'native-fixture/FixturePeer.java',ROOT/'native-fixture/PersonalWaveReviewServer.java'],classes,root/'compile.args')
    with zipfile.ZipFile(mods/'trial-only.jar','w') as z:
        z.writestr('fabric.mod.json',json.dumps(dict(schemaVersion=1,id='core_seats_fixture',version='1.0.0',
            environment='server',entrypoints={'server':['me.copimine.fabric.event.CoreSeatTrial']})))
        for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
    shutil.copy2(a.jar,mods/'CopiMine.jar');shutil.copy2(next((a.lab/'api').glob('fabric-api-0*.jar')),mods/'fabric-api.jar')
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
    cmd=['-XX:ActiveProcessorCount=2','-Xms192m','-Xmx1100m','-Dcopimine.ac.testMode=true','-Dcopimine.test.corecold='+a.cold,'-Dcopimine.test.w2feedback='+str(a.feedback).lower(),'-Dcopimine.test.wave2=true','-Dcopimine.test.wave2.members='+str(a.members),'-Dcopimine.play.path=fixture.bin',
         '-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9',
         '-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9',
         '-Dfabric.gameJarPath='+str(cp[0]),'-cp',os.pathsep.join(map(str,cp)),
         'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
    argfile=root/'java.args';argfile.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in cmd),encoding='utf-8')
    env={k:v for k,v in os.environ.items() if not k.startswith(('COPIMINE_','CMEND_'))}
    env.update(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT=port(),
        COPIMINE_AC_APPEAL_PORT=port(),COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_hex(32))
    log=root/('resume.log' if a.cold=='resume' else 'trial.log')
    print('TEST',a.name,hashlib.sha256(a.jar.read_bytes()).hexdigest(),log,flush=True)
    with log.open('wb') as f:
        try:rc=subprocess.run([str(a.jdk/('bin/java.exe' if os.name=='nt' else 'bin/java')),'@'+str(argfile)],cwd=root,env=env,stdout=f,
            stderr=subprocess.STDOUT,stdin=subprocess.PIPE,timeout=680).returncode
        except subprocess.TimeoutExpired:rc=-1
    data=log.read_text('utf-8',errors='replace')
    if a.cold=='first' and 'CORE_R140_PASS' in data:
        tx=(root/'fixture-pending.marker').read_text().strip()
        assert any(('tx='+tx) in x.read_text() for x in cfg.rglob('*.properties')), 'server did not stop inside intended journal window'
        print('OFFER_COLD_DISK_PREPARE confirmed',flush=True)
    print('\n'.join(l for l in data.splitlines() if 'CORE_R140_' in l),flush=True)
    return 0 if rc==0 and 'CORE_R140_PASS' in data and 'CORE_R140_FAIL' not in data else 1
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('jar','jdk','lab','sqlite','alchemy'):p.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--cover',action='store_true');p.add_argument('--race',action='store_true');p.add_argument('--cold',choices=['','first','resume'],default='');p.add_argument('--physical',action='store_true');p.add_argument('--feedback',action='store_true');p.add_argument('--name',required=True);p.add_argument('--members',type=int,required=True)
    raise SystemExit(run(p.parse_args()))
