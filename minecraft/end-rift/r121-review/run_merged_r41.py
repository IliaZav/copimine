"""LAB ONLY: boot exact merged R41 regions/config in disposable no-player world."""
import hashlib,shutil,subprocess,secrets,os,tempfile,json,sys
from pathlib import Path
src=Path(__file__).parent.resolve()
q,backup,merged,mod=map(lambda x:Path(x).resolve(strict=True),sys.argv[1:5])
meta=json.loads((merged/'CAS-PROOF.json').read_text())
def h(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
for name,f in meta['files'].items():assert h(merged/name)==f['after'] and (h(backup/name) if (backup/name).exists() else None)==f['before'],name
reset=q/'old-event-reset-4ff1d6e6'
rp=json.loads((reset/'reset-proof.json').read_text())
assert rp['state']=='UNCONFIGURED' and not (reset/'config/copimine/event.properties').exists()
assert len(rp['diff'])==1 and h(backup/rp['diff'][0][0])==rp['diff'][0][1] and rp['diff'][0][2] is None
trial=q/('merged-native-'+secrets.token_hex(4));trial.mkdir();print('LAB',trial,flush=True)
level=Path('D:/Desktop/Copimine/event-2612/live105B/CopiMine').resolve(strict=True)
shutil.copytree(level,trial/'CopiMine',ignore=shutil.ignore_patterns('playerdata','advancements','stats','session.lock'))
for name,sha in json.loads((backup/'BACKUP-PROOF.json').read_text())['backupSha256'].items():
 if name.startswith('CopiMine/') or name.startswith('config/copimine/'):
  # Use native reset's exact absence, not hand-editing any state field.
  if name=='config/copimine/event.properties':continue
  f=trial/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(backup/name,f)
for name in meta['files']:
 f=trial/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(merged/name,f)
cfg=trial/'config/copimine'
(cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
(cfg/'auth.properties').write_text('enabled=true\nallowRegistration=false\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n')
import sqlite3
with sqlite3.connect(trial/'auth-fixture.db') as d:d.execute('create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)')
(trial/'merged-r41-lab-only.marker').touch();(trial/'mods').mkdir();shutil.copy2(mod,trial/'mods/CopiMine.jar')
lab=q/'lab';shutil.copy2(lab/'eula.txt',trial/'eula.txt');shutil.copy2(q/('compact-arena-41-plan-center-clear' if meta['planSha256']=='684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840' else 'compact-arena-41-plan')/'cells.tsv',trial/'arena-cells.tsv')
(trial/'server.properties').write_text('level-name=CopiMine\nserver-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nenforce-secure-profile=true\nwhite-list=true\nspawn-monsters=false\nspawn-animals=false\nview-distance=3\nsimulation-distance=3\n')
runtime=[p for d in ('versions','libraries') for p in (lab/d).rglob('*.jar')]
deps=[*runtime,*(lab/'api').rglob('*.jar')];j=Path(os.environ['JAVA_HOME'])/'bin'
with tempfile.TemporaryDirectory() as t:
 classes=Path(t)/'classes';classes.mkdir()
 subprocess.run([j/'javac.exe','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[mod,*deps])),'-d',classes,src/'Arena41MergedVerify.java'],check=True)
 (classes/'fabric.mod.json').write_text(json.dumps({'schemaVersion':1,'id':'merged_arena41_verify_lab','version':'1','environment':'server','entrypoints':{'server':['me.copimine.fabric.event.Arena41MergedVerify']}}))
 subprocess.run([j/'jar.exe','cf',trial/'mods/LAB-ONLY-r41-merged-verify.jar','-C',classes,'.'],check=True)
env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')};env['COPIMINE_FEED_PORT']='0';env['COPIMINE_SITE_BRIDGE_PORT']='0'
cmd=[j/'java.exe','-XX:ActiveProcessorCount=4','-Xms512m','-Xmx2500m','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(next((lab/'versions').rglob('*.jar'))),'-cp',os.pathsep.join(map(str,runtime)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
with (trial/'merged.log').open('wb') as l:rc=subprocess.run(cmd,cwd=trial,env=env,stdout=l,stderr=subprocess.STDOUT,timeout=160).returncode
log=(trial/'merged.log').read_text(encoding='utf8',errors='replace')
print('\n'.join(x for x in log.splitlines() if 'MERGED_R41_NATIVE_' in x))
assert rc==0 and (trial/'merged-r41.ok').is_file()
print('MERGED_NATIVE_READY',trial)
