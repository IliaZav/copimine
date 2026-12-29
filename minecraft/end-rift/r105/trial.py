import os,subprocess,sys,socket,shutil,pathlib
from pathlib import Path

JDK25_BIN=Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin')
if not (JDK25_BIN/'java.exe').is_file():
 raise SystemExit(f'JDK 25 not found at {JDK25_BIN}')
JAVA=str(JDK25_BIN/'java.exe')

root=Path(__file__).resolve().parents[1]
os.chdir(root)
name,members,cold=sys.argv[1:4]
if not __debug__ or not name.isalnum() or not name.startswith("live105") or (members,cold) not in {("10","play"),("0","resume")}:raise SystemExit("use live105<suffix> 10 play or 0 resume")
trial=root/name
mod=Path('CopiMine-R105.jar')
if cold!='resume':
 trial.mkdir()
 (trial/'mods').mkdir()
 (trial/'config/copimine').mkdir(parents=True)
 (trial/'config/copimine/auth.properties').write_text('enabled=false\n')
 shutil.copy('lab/eula.txt',trial)
 catalog=Path('handoff104j-codex/config/copimine/alchemy.json')
 if catalog.exists():shutil.copy(catalog,trial/'config/copimine/alchemy.json')
 shutil.copy(mod,trial/'mods/CopiMine.jar')
 if members=='0':(trial/'config/copimine/arena.properties').write_text('world=minecraft:overworld\nx=2048.5\ny=72\nz=2048.5\nradius=34\ncoreX=2048.5\ncoreY=72\ncoreZ=2048.5\n')
 if members!='0':
  (trial/'loopback-fixture.marker').touch()

 with socket.socket() as s:
  s.bind(('127.0.0.1',0))
  port=s.getsockname()[1]
 props=next(Path('source/R61').rglob('run-phase3-native.sh')).read_text().split('<<EOFPROP\n')[1].split('EOFPROP')[0].replace('$port',str(port))
 (trial/'server.properties').write_text(props)
else:
 assert (trial/'mods/CopiMine.jar').read_bytes()==mod.read_bytes()
if name.startswith('live105'):
 if cold!='resume':
  shutil.copytree('handoff104j-codex/world/CopiMine',trial/'CopiMine')
  # The archive has a completed run receipt next to the pristine region files.
  # Exclude only stale fixture receipts when creating a brand new lab. Never edit a live or resumed server.
  fixture=Path('handoff104j-codex')
  subprocess.run([sys.executable,'r105/tools/preflight_arena_snapshot.py','--world',fixture/'world/CopiMine','--config',fixture/'config/copimine'],check=True)
  prior=(fixture/'config/copimine/arena-phase-bridge/phase-bridge-receipt.tsv').read_text().split()
  assert prior[:2]==['1798476136299','3'] and not (fixture/'config/copimine/event.properties').exists()
  assert (fixture/'config/copimine/iv-abyss/iv-victory-gate.receipt').read_text().split()[0]==prior[0]
  shutil.copytree(fixture/'config',trial/'config',dirs_exist_ok=True,ignore=shutil.ignore_patterns('phase-bridge-original-mask.tsv','phase-bridge-receipt.tsv','iv-victory-gate.receipt'))
  (trial/'loopback-iv-fixture.marker').touch()
  (trial/'loopback-fixture.marker').touch()
  props=(trial/'server.properties').read_text().replace('level-name=disposable-wave2','level-name=CopiMine')
  (trial/'server.properties').write_text(props)
 if members!='0':shutil.copy('r105-map-only.jar',trial/'mods/test-only.jar')
assert (trial/"loopback-fixture.marker").is_file() and "server-ip=127.0.0.1" in (trial/"server.properties").read_text()
if members=='0':assert not (trial/'mods/test-only.jar').exists()
cp=[p for d in ('versions','libraries') for p in (root/'lab'/d).rglob('*.jar')]
flags=['-Dcopimine.test.iv=true','-Dcopimine.qa.finalBeam=true','-Dcopimine.qa.furnaceHeat=true','-Dcopimine.test.wave2=true','-Dcopimine.test.wave2.members='+members,'-Dcopimine.test.wave2.cold='+cold] if members!='0' else []
if name.startswith('live105Kiln'):flags.append('-Dcopimine.test.kilnProbe=true')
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
 if name.startswith('live105Kiln') and members!='0':
  assert 'BOSS_III_NATIVE PASS' in text and 'KILN_WALL_RESTORE' in text and 'unrelatedPreserved=0' in text
 elif members=='0':
  assert "Done (" in text and "Encountered an unexpected exception" not in text
 else:
  checks=['R105_WAVE_START '+str(i)+' radius=34' for i in range(1,8)]+[
   'R105_WAVES PASS','R104_SECTOR_PAIR_PASS','R105_GRIP_START targets=4','R105_CONCURRENT',
   'MAP_NATIVE CROSS minecraft:the_end','MAP_NATIVE VICTORY PASS portal=9 gates=35']
  assert all(k in text for k in checks),[k for k in checks if k not in text]
  assert 'NATIVE FAIL' not in text and 'EVENT_SURFACE_REFUSED' not in text
  print("R105_CHAIN PASS")
