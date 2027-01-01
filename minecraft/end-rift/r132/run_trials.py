"""Run disposable loopback tests on Fabric 26.4 with the R132 candidate."""
from build import compile_java, ROOT
from checks import extend
from pathlib import Path
import argparse, json, os, re, secrets, shutil, socket, sqlite3, subprocess, time, uuid, zipfile

TRIALS = {
    'dungeon': ('r131/tests/R131SuiteTrial.java', 'R131_TRIAL_ALL_PASS', 'R132_PAYMENT_PASS'),
    'compat': ('r130/tests/R130SuiteTrial.java', 'R130_TRIAL_ALL_PASS', 'R132_GRIM_SCOPE_PASS'),
    'brew': ('r115/tests/audit/BrewLabTrial115.java', 'BREW_LAB_TRIAL PASS', 'R132_BATCH_PASS'),
    'elixirs': ('r129/tests/R129SuiteTrial.java', 'R129_TRIAL_ALL_PASS'),
    'ac': ('r124/tests/AntiCheatTrial113.java', 'ANTICHEAT_TRIAL_113 PASS'),
    'live': ('r124/tests/LiveAntiCheatTrial124.java', 'LIVE_ANTICHEAT_TRIAL_124 PASS'),
}

def port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        return str(sock.getsockname()[1])

def run(name, args, folder, classes, entry):
    world = folder/name
    mods = world/'mods'
    mods.mkdir(parents=True)
    shutil.copy(args.jar,mods/'CopiMine.jar')
    shutil.copy(args.sqlite,mods/'copimine-sqlite-jdbc.jar')
    if name=='cloud':
        for dep in ('grim.jar','lp.jar','CopiMine-Cloud-26.4.jar'):
            shutil.copy(args.cloud_dir/dep,mods/dep)
        shutil.copytree(args.cloud_dir/'libs',mods/'luckperms/libs')
    with zipfile.ZipFile(mods/'trial-only.jar','w') as z:
        z.writestr('fabric.mod.json', json.dumps(dict(schemaVersion=1,id='cm_trial_'+name,version='1.0.0',
            environment='server',entrypoints={'server':[entry]})))
        for p in classes.rglob('*.class'):
            z.write(p,p.relative_to(classes).as_posix())
    shutil.copy(args.lab/'eula.txt', world)
    (world/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nlevel-name=disposable-wave2\n'
        'enable-rcon=false\nenable-query=false\nonline-mode=true\nlevel-type=minecraft\\:flat\n'
        'generate-structures=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nmax-tick-time=180000\n')
    (world/'loopback-fixture.marker').touch()
    (world/'fixture.bin').write_bytes(bytes(32))
    cfg=world/'config/copimine'
    cfg.mkdir(parents=True)
    shutil.copy(args.alchemy,cfg/'alchemy.json')
    (cfg/'auth.properties').write_text('enabled=false\n')
    (cfg/'anticheat.properties').write_text('enabled=true\nattestTimeoutTicks=' + ('40' if name == 'live' else '260') + '\n')
    (cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
    if name=='live':
        db=world/'config/GrimAC/data/history.v1.db'
        db.parent.mkdir(parents=True)
        conn=sqlite3.connect(db)
        conn.executescript("""CREATE TABLE grim_checks (check_id INTEGER, display TEXT);
            INSERT INTO grim_checks VALUES(1,'Simulation');
            CREATE TABLE grim_violations(player_uuid BLOB, check_id INTEGER, vl INTEGER, occurred_at INTEGER);""")
        uid=uuid.UUID('11111111-2222-3333-4444-555555555555').bytes
        conn.executemany("INSERT INTO grim_violations VALUES(?,1,?,?)",[(uid,n,int(time.time()*1000)) for n in range(1,6)])
        conn.commit()
        conn.close()
    env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')}
    env.update(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT=port(),
               COPIMINE_AC_APPEAL_PORT=port(),COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_hex(32))
    if name == 'ac':
        # The two identities in the archived test are local, synthetic peers only.
        a='c88df564-4edb-3c73-89cc-842f480e454d'
        b='39b7b919-c93e-310f-ae41-177d9536d862'
        env.update(COPIMINE_VERIFIED_OWNERS=f'{a}=SudoKillDash9,{b}=Alvarez_227',
                   COPIMINE_BRIDGE_PRINCIPALS=f'owner_sudo:{a}:owner,owner_alv:{b}:owner')
    cp = [p for d in ('versions','libraries') for p in (args.lab/d).rglob('*.jar')]
    cmd=[str(args.jdk/'bin/java'),'-XX:ActiveProcessorCount=3','-Xms128m','-Xmx1152m',
         '-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin','-Djava.net.preferIPv4Stack=true',
         '-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9',
         '-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(cp[0]),
         '-cp',os.pathsep.join(map(str,cp)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
    log=world/'trial.log'
    with log.open('wb') as f:
        try:
            rc=subprocess.run(cmd,cwd=world,env=env,stdout=f,stderr=subprocess.STDOUT,
                              stdin=subprocess.PIPE,timeout=200).returncode
        except subprocess.TimeoutExpired:
            rc=-1
    text=log.read_text('utf8',errors='replace')
    ok=rc==0 and all(m in text for m in TRIALS[name][1:]) and 'TRIAL_FAIL' not in text
    print(name,'PASS' if ok else 'FAIL',rc,log,flush=True)
    return ok

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    for arg in ('lab','jdk','jar','sqlite','alchemy','out'):
        parser.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    parser.add_argument('--cloud-dir',type=Path)
    parser.add_argument('suites',nargs='*')
    args=parser.parse_args()
    if args.cloud_dir:
        TRIALS['cloud']=('r132/tests/CloudTrial.java','R132_CLOUD_PASS','System chat: /grim alerts',
                         'System chat: Grim Version: 2.3.76-6fa07ea','grimCompat=true')
    folder=args.out/('qa-'+secrets.token_hex(4))
    print(folder,flush=True)
    classes=folder/'classes'
    classes.mkdir(parents=True)
    sources,entries=[],{}
    for name in args.suites or TRIALS:
        src=ROOT.parent/TRIALS[name][0]
        adapted=folder/src.name
        adapted.write_text(extend(src),'utf8')
        entries[name]=re.search(r'package ([\w.]+);',adapted.read_text('utf8'))[1]+'.'+src.stem
        sources.append(adapted)
    sources.append(ROOT.parent/'r109/tests/FixturePeer.java')
    compile_java(args.jdk,args.lab,args.jar,sources,classes)
    results=[run(name,args,folder,classes,entry) for name,entry in entries.items()]
    raise SystemExit(0 if all(results) else 1)
