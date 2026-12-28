import os,subprocess,sys,socket,shutil,pathlib
from pathlib import Path

JDK25_BIN=Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin')
if not (JDK25_BIN/'java.exe').is_file():
 raise SystemExit(f'JDK 25 not found at {JDK25_BIN}')
JAVA=str(JDK25_BIN/'java.exe')

root=Path(__file__).resolve().parents[1]
os.chdir(root)
name,members,cold=sys.argv[1:4]
assert name.isalnum()
trial=root/name
mod=next(Path('inputs').rglob('*Crowd-R72*.jar')) if name=='baseline' else Path('CopiMine-R102.jar')
if cold!='resume':
 trial.mkdir()
 (trial/'mods').mkdir()
 (trial/'config/copimine').mkdir(parents=True)
 (trial/'config/copimine/auth.properties').write_text('enabled=false\n')
 shutil.copy('lab/eula.txt',trial)
 catalog=Path(os.getenv('BREW_TEST_CATALOG','release102/alchemy-r93.json'))
 if catalog.exists():shutil.copy(catalog,trial/'config/copimine/alchemy.json')
 shutil.copy(mod,trial/'mods/CopiMine.jar')
 if members=='0':(trial/'config/copimine/arena.properties').write_text('world=minecraft:overworld\nx=2048.5\ny=72\nz=2048.5\nradius=34\ncoreX=2048.5\ncoreY=72\ncoreZ=2048.5\n')
 if members!='0':
  (trial/'loopback-fixture.marker').touch()
  shutil.copy('r102-test-only.jar',trial/'mods/test-only.jar')
 with socket.socket() as s:
  s.bind(('127.0.0.1',0))
  port=s.getsockname()[1]
 props=next(Path('source/R61').rglob('run-phase3-native.sh')).read_text().split('<<EOFPROP\n')[1].split('EOFPROP')[0].replace('$port',str(port))
 (trial/'server.properties').write_text(props)
else:
 assert (trial/'mods/CopiMine.jar').read_bytes()==mod.read_bytes()
if name.startswith('grim'):
 assert members=='0' and 'server-ip=127.0.0.1' in (trial/'server.properties').read_text()
 shutil.copy('release102/qa-grim-only.jar',trial/'mods/grimac.jar')
 shutil.copy('release102/copimine-sqlite-jdbc.jar',trial/'mods/copimine-sqlite-jdbc.jar')
if name.startswith(('live','grim')):
 if cold!='resume':
  shutil.copytree('map74/CopiMine',trial/'CopiMine')
  shutil.copytree('map74/config',trial/'config',dirs_exist_ok=True)
  shutil.copytree('map74/pack',trial,dirs_exist_ok=True)
  (trial/'loopback-fixture.marker').touch()
  props=(trial/'server.properties').read_text().replace('level-name=disposable-wave2','level-name=CopiMine')
  (trial/'server.properties').write_text(props)
 if name.startswith('grim'):
  shutil.copy('release102/prior-event.private',trial/'config/copimine/event.properties')
  shutil.copy('release102/alchemy-r93.json',trial/'config/copimine/alchemy.json')
 if members!='0':shutil.copy('r102-map-only.jar',trial/'mods/test-only.jar')
cp=[p for d in ('versions','libraries') for p in (root/'lab'/d).rglob('*.jar')]
flags=['-Dcopimine.qa.finalBeam=true','-Dcopimine.qa.furnaceHeat=true','-Dcopimine.test.wave2=true','-Dcopimine.test.wave2.members='+members,'-Dcopimine.test.wave2.cold='+cold] if members!='0' else []
if name.startswith(('w6','w7')):
 if cold!='resume':shutil.copy('wave102-only.jar',trial/'mods/test-only.jar')
 flags.extend(['-Dcopimine.qa.waveSixParry=true','-Dcopimine.qa.'+('wave6' if name.startswith('w6') else 'w7')+('.cut' if cold=='first' else '.resume')+'=true'])
if name.startswith('route'):shutil.copy('r102-route-only.jar',trial/'mods/test-only.jar')
if name.startswith('full'):
 shutil.copy('release102/copimine-sqlite-jdbc.jar',trial/'mods/copimine-sqlite-jdbc.jar')
 fixture=Path('source/EndRift/native-lab/event-dev/bridge/iv/repo/fixture')
 for f in fixture.iterdir():
  if f.is_file():shutil.copy(f,trial)
 shutil.copytree(fixture/'reference',trial/'config/copimine/iv-abyss')
 shutil.copytree('source/EndRift/native-lab/event-dev/review/integrated55/fixture/signed-lab',trial/'config/copimine/arena-phase-bridge')
 for n in ('surface-fixture.request','surface-keep-v2.request','loopback-iv-fixture.marker'):(trial/n).touch()
 shutil.copy('r102-full-only.jar',trial/'mods/test-only.jar')
 flags.extend('-Dcopimine.'+v+'=true' for v in ['test.iv','test.iv.reference','test.iv.palette','qa.waveSixParry','test.wave1','qa.iv.official'])

cmd=[JAVA,'-XX:ActiveProcessorCount=4','-Xms400m','-Xmx2500m','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9',*flags,'-Dfabric.gameJarPath='+str(next((root/'lab/versions').rglob('*.jar'))),'-cp',os.pathsep.join(map(str,cp)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')}
env['JAVA_HOME']=str(JDK25_BIN.parent)
env['PATH']=f"{JDK25_BIN}{os.pathsep}{env.get('PATH','')}"
env['COPIMINE_FEED_PORT']='0'
with (trial/(cold+'.log')).open('wb') as log:
 p=subprocess.Popen(cmd,stdout=log,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
 try:
  if members=='0':
   import time
   for i in range(120):
    if p.poll() is not None or 'Done (' in (trial/(cold+'.log')).read_text(errors='replace'):break
    time.sleep(1)
   time.sleep(10)
   p.communicate(b'stop\n',timeout=40)
  else:p.wait(timeout=1800)
 except subprocess.TimeoutExpired:
  p.terminate()
  raise
 print(name,cold,p.returncode)
 if p.returncode:sys.exit(p.returncode)
 text=(trial/(cold+'.log')).read_text(encoding="utf-8",errors="replace")
 expected=('Done (' if members=='0' else 'FULL_NATIVE PASS' if name.startswith('full') else 'ROUTE_NATIVE PASS' if name.startswith('route') else 'MAP_NATIVE CROSS minecraft:the_end' if name.startswith('live') else 'BOSS_III_NATIVE COLD_CHECKPOINT' if cold=='first' else 'BOSS_III_NATIVE COLD_NATIVE_PASS' if cold=='resume' else 'BOSS_III_NATIVE PASS')
 if name.startswith('live') and members!='0':
  assert 'R102_SECTOR_PEER registered=true cycle=1' in text and 'R102_SECTOR_STRIKE players=1' in text, 'sector missed'
 if name.startswith(('w6','w7')):expected=name[:2].upper()+'_NATIVE '+('COLD_CUT' if cold=='first' else 'PASS')
 if expected not in text or 'NATIVE FAIL' in text: raise SystemExit('Missing native pass or failed checks, inspect log')
