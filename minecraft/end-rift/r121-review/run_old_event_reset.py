"""LAB ONLY: native old R121 command reset from exact scoped production backup.
Copies no actual player, auth, economy records. Never mutates the source.
"""
import json,os,sys,hashlib,sqlite3,shutil,subprocess,secrets,tempfile
from pathlib import Path
src=Path(__file__).parent.resolve()
q,backup=map(lambda x:Path(x).resolve(strict=True),sys.argv[1:3])
proof=json.loads((backup/'BACKUP-PROOF.json').read_text())
assert proof['state']=={'generation':'1798376326507','phase':'RECOVERY_REQUIRED','wave':'1','official':'false','bossPhase':'0'}
assert proof['onlineAfter']==0
def digest(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
for name,sha in proof['backupSha256'].items():assert digest(backup/name)==sha,name
mod=backup/'mods/CopiMine.jar';assert digest(mod)=='986f2a47c0a16fe007d41aefacf3abca615534adb35f91026267361897d109e4'
trial=q/('old-event-reset-'+secrets.token_hex(4));trial.mkdir();print('LAB',trial,flush=True)
level=Path('D:/Desktop/Copimine/event-2612/live105B/CopiMine').resolve(strict=True)
# Baseline test world's level metadata only; four actual production block-region copies and scoped route data from exact backup.
shutil.copytree(level,trial/'CopiMine',ignore=shutil.ignore_patterns('playerdata','advancements','stats','session.lock'))
for name in proof['backupSha256']:
    if name.startswith('CopiMine/') or name.startswith('config/copimine/'):
        f=trial/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(backup/name,f)
# Remove any leftover laboratory-only journal in test baseline (not a prod path).
route=trial/'CopiMine/data/copimine-dungeon-route'
assert not (backup/'CopiMine/data/copimine-dungeon-route/admissions.properties').exists()
if (route/'admissions.properties').is_file(): (route/'admissions.properties').unlink()
cfg=trial/'config/copimine'
(cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
(cfg/'auth.properties').write_text('enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n')
(cfg/'anticheat.properties').write_text('enabled=true\n')
with sqlite3.connect(trial/'auth-fixture.db') as db:
    db.execute('create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)')
(trial/'loopback-fixture.marker').touch();(trial/'old-event-reset-only.marker').touch()
(trial/'fixture.bin').write_bytes(secrets.token_bytes(32))
(trial/'mods').mkdir();shutil.copy2(mod,trial/'mods/CopiMine.jar')
lab=q/'lab';shutil.copy2(lab/'eula.txt',trial/'eula.txt')
(trial/'server.properties').write_text('level-name=CopiMine\nserver-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nenforce-secure-profile=true\nwhite-list=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=3\nsimulation-distance=3\n')
runtime=[p for d in ('versions','libraries') for p in (lab/d).rglob('*.jar')]
deps=[*runtime,*(lab/'api').rglob('*.jar')]
java_home=Path(os.environ['JAVA_HOME']);j=java_home/'bin'
fixture=q.parent/'source/minecraft/end-rift/r109/tests/FixturePeer.java'
with tempfile.TemporaryDirectory() as t:
    classes=Path(t)/'classes';classes.mkdir()
    subprocess.run([j/'javac.exe','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[mod,*deps])),'-d',classes,src/'OldEventResetTrial.java',fixture],check=True)
    (classes/'fabric.mod.json').write_text(json.dumps({'schemaVersion':1,'id':'old_event_reset_lab','version':'1','environment':'server','entrypoints':{'server':['me.copimine.fabric.event.OldEventResetTrial']}}))
    subprocess.run([j/'jar.exe','cf',trial/'mods/LAB-ONLY-old-event-reset.jar','-C',classes,'.'],check=True)
env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')}
env['CM_TEST_PASSWORD']=secrets.token_urlsafe(16)
env['COPIMINE_FEED_PORT']='0';env['COPIMINE_SITE_BRIDGE_PORT']='0'
env['COPIMINE_SITE_BRIDGE_TOKEN']=secrets.token_urlsafe(32)
cmd=[j/'java.exe','-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin','-XX:ActiveProcessorCount=4','-Xms512m','-Xmx2500m','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(next((lab/'versions').rglob('*.jar'))),'-cp',os.pathsep.join(map(str,runtime)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
def boot(cold):
    command=[cmd[0],'-Dqa.oldReset.cold=true',*cmd[1:]] if cold else cmd
    runlog=trial/('cold.log' if cold else 'reset.log')
    with runlog.open('wb') as l:
        proc=subprocess.Popen(command,stdout=l,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
        try:rc=proc.wait(timeout=180)
        except subprocess.TimeoutExpired:proc.terminate();proc.wait(timeout=20);raise
    # Never output disposable auth command/credential logs.
    log=runlog.read_text(encoding='utf8',errors='replace')
    marks=[a for a in log.splitlines() if 'OLD_EVENT_RESET_' in a and env['CM_TEST_PASSWORD'] not in a]
    for a in marks:print(a)
    assert rc==0 and any(('OLD_EVENT_RESET_COLD_PASS' if cold else 'OLD_EVENT_RESET_NATIVE_PASS') in a for a in marks), 'native reset failed (see sanitized marker)'
    assert not (cfg/'event.properties').exists()
boot(False)
boot(True)
# Exact production-scoped config diffs (never copy fixture auth, account, player files).
diff=[]
for name,sha in proof['backupSha256'].items():
    if name.startswith('config/') or '/data/' in name:
        f=trial/name
        after=digest(f) if f.is_file() else None
        if after!=sha:diff.append((name,sha,after))
print('RESET_PRODUCTION_SCOPED_CONFIG_DIFF',json.dumps(diff))
assert len(diff)==1 and diff[0][0]=='config/copimine/event.properties' and diff[0][2] is None,'unexpected reset edits to old event scope'
(trial/'reset-proof.json').write_text(json.dumps({'state':'UNCONFIGURED','before':proof['state'],'diff':diff,'archiveCopied':str(backup)},indent=2))
print('NATIVE_OLD_RESET_DIFF_PASS',trial)
