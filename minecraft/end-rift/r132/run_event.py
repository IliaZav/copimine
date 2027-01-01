"""Replay the private R41 pre-battle fixture in a new loopback-only server directory."""
import argparse, hashlib, json, os, secrets, shutil, subprocess, zipfile
from pathlib import Path
from build import ROOT, compile_java
from run_trials import port

def replay(args):
    trial=args.out/('event-'+secrets.token_hex(5))
    print(trial, flush=True)
    mods=trial/'mods'
    mods.mkdir(parents=True)
    classes=trial/'fixture-classes'
    shutil.copytree(args.fixture,classes)
    test_jar=mods/'test-only.jar'
    classpath = os.pathsep.join(map(str,[args.jar,classes]))
    compile_java(args.jdk,args.lab,classpath,sorted((ROOT/'tests/event').glob('*.java')),classes)
    (classes/'r106.lane.json').write_text(json.dumps({
        'required':True,'package':'qa.copimine.r104','compatibilityLevel':'JAVA_25','mixins':['LaneWalker']}))
    fmj=classes/'fabric.mod.json'
    meta=json.loads(fmj.read_text().replace('FullBridgeTrial','CmEndTrial115'))
    if 'r106.lane.json' not in meta['mixins']:
        meta['mixins'].append('r106.lane.json')
    fmj.write_text(json.dumps(meta))
    with zipfile.ZipFile(test_jar,'w') as archive:
        for f in classes.rglob('*'):
            if f.is_file(): archive.write(f, f.relative_to(classes).as_posix())
    world=trial/'CopiMine'
    shutil.copytree(args.snapshot,world,ignore=shutil.ignore_patterns(
        'players','playerdata','session.lock','admissions.properties'))
    route=world/'data/copimine-dungeon-route/route.properties'
    route.write_text(route.read_text().replace('radius=34','radius=41'))
    cfg=trial/'config/copimine'
    shutil.copytree(args.config,cfg,ignore=shutil.ignore_patterns(
        'event.properties','auth.properties','*receipt*','cmend-core.properties','*.db','*.log','*.key'))
    shutil.copytree(args.plan,cfg,dirs_exist_ok=True)
    gate=next(cfg.rglob('iv-victory-gate.tsv')).read_bytes()
    if hashlib.sha256(gate).hexdigest()!='4a0e45241877eed482743b4db737f26bf2258d34d54182dc22c362d26bf21d39':
        raise ValueError('Unexpected victory gate plan')
    (cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
    (cfg/'auth.properties').write_text('enabled=false\n')
    (cfg/'anticheat.properties').write_text('enabled=true\n')
    shutil.copy(args.lab/'eula.txt',trial)
    shutil.copy(args.jar,mods/'CopiMine.jar')
    (trial/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nlevel-name=CopiMine\n'
        'enable-rcon=false\nenable-query=false\nonline-mode=true\nlevel-type=minecraft\\:flat\n'
        'generate-structures=false\ndifficulty=normal\nspawn-protection=0\nview-distance=5\nsimulation-distance=4\n')
    (trial/'loopback-fixture.marker').touch()
    (trial/'loopback-iv-fixture.marker').touch()
    (trial/'fixture.bin').write_bytes(bytes(32))
    cp=[p for d in ('versions','libraries') for p in (args.lab/d).rglob('*.jar')]
    cmd=[str(args.jdk/'bin/java'),'-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin',
         '-Dcopimine.test.iv=true','-XX:ActiveProcessorCount=3','-Xms192m','-Xmx1500m',
         '-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9',
         '-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9',
         '-Dfabric.gameJarPath='+str(cp[0]),'-cp',os.pathsep.join(map(str,cp)),
         'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
    env={k:v for k,v in os.environ.items() if not k.startswith(('COPIMINE_','CMEND_'))}
    env.update(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT='0',COPIMINE_AC_APPEAL_PORT=port())
    log=trial/'play.log'
    with log.open('wb') as out:
        subprocess.run(cmd,cwd=trial,env=env,stdout=out,stderr=subprocess.STDOUT,
                       stdin=subprocess.PIPE,timeout=600,check=True)
    data=log.read_text('utf8',errors='replace')
    required=['R105_WAVES PASS','R125_FINISH_BEGIN','MAP_NATIVE VICTORY PASS portal=9 gates=70']
    if 'MAP_NATIVE FAIL' in data or not all(k in data for k in required):
        raise RuntimeError(f'Incomplete event. Inspect {log}')
    print('EVENT_PASS',log)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    for arg in ('jdk','lab','jar','fixture','snapshot','config','plan','out'):
        parser.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    replay(parser.parse_args())
