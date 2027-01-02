from pathlib import Path
import sys
from pathlib import Path
HERE=Path(__file__).resolve().parent
import os
QA_ROOT=Path(os.environ["COPIMINE_QA_STAND"])/"work/r140-grim"
sys.path.insert(0,str(QA_ROOT))
from cloud_helpers_diag import *
import argparse,hashlib,hmac,uuid,time,subprocess,shutil,zipfile,json,socket,secrets,sqlite3,sys,threading,os
Q=ROOT.resolve(); BASE=Q.parent.parent; LAB=BASE/'lab'; JAVA=JDK/'bin/java'
assert JAVA.is_file();
def logread(p):return p.read_text('utf-8',errors='replace') if p.exists() else ''
def cleanup(p):
 if p is None:return
 if p.poll() is None:
  p.terminate()
  try:p.wait(15)
  except subprocess.TimeoutExpired:p.kill();p.wait(10)
def run(a):
 sha=hashlib.sha256(a.jar.read_bytes()).hexdigest();assert sha==a.sha
 assert a.name==Path(a.name).name and a.name not in ('','.','..');case=HERE/a.name;case.mkdir();srv=case/'server';cli=case/'client'
 for d in (srv,cli): (d/'mods').mkdir(parents=True);(d/'loopback-fixture.marker').touch()
 cfg=srv/'config/copimine';cfg.mkdir(parents=True); scp=[LAB/'versions/26.4/server-26.4.jar',*sorted((LAB/'libraries').rglob('*.jar'))]; api=sorted((LAB/'api').glob('*.jar')); dep=sorted((Q/'compile-dep').glob('*.jar'))
 cjar=Q/'client-26.4.jar';c_cp=[cjar,*[p for p in scp[1:] if not p.name.endswith('-linux-aarch_64.jar')],*sorted((Q/'client-libs').rglob('*.jar'))]
 source=HERE/'diag-tests';compile_([a.jar,*scp,*api,*dep],source/'NativeMoveServer.java',case/'server-classes');mod(srv/'mods/qa-only.jar',case/'server-classes','server','me.copimine.fabric.event.NativeMoveServer')
 compile_([a.jar,*c_cp,*api],source/'NativeMoveClient.java',case/'client-classes');mod(cli/'mods/qa-only.jar',case/'client-classes','client','me.copimine.r137lab.NativeMoveClient')
 for d in (srv,cli):shutil.copy2(a.jar,d/'mods/CopiMine.jar')
 for p in [Q/'dep/grim.jar',Q/'dep/lp.jar',Q/'transferred/CopiMine-Cloud-26.4.jar',LAB/'copimine-sqlite-jdbc.jar']:shutil.copy2(p,srv/'mods')
 shutil.copytree(Q/'lp-libs',srv/'mods/luckperms/libs');shutil.copy2(LAB/'eula.txt',srv);shutil.copy2(BASE/'fixture/alchemy.json',cfg/'alchemy.json');shutil.copy2(LAB/'api/fabric-api-0.170.1+26.4.1.jar',cli/'mods')
 secret=secrets.token_bytes(32);(srv/'fixture.bin').write_bytes(secret)
 (cfg/'auth.properties').write_text('enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n')
 with sqlite3.connect(srv/'auth-fixture.db') as db:db.execute('CREATE TABLE authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)')
 (cfg/'anticheat.properties').write_text('enabled=true\nrequireAttestation=true\nexemptOps=false\nextraAllowedMods=copimine_r137_native_qa\n');(cfg/'worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
 a.grim_config=Q/'transferred/fixture/config/config.yml';a.punishments_template=Q/'transferred/fixture/config/punishments.yml';equivalent_grim(srv,a);sp=port()
 (srv/'server.properties').write_text('server-ip=127.0.0.1\nserver-port='+str(sp)+'\nlevel-name=disposable\nenable-rcon=false\nenable-query=false\nonline-mode=false\nenforce-secure-profile=false\nlevel-type=minecraft:flat\ngenerate-structures=false\ngamemode=survival\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nmax-tick-time=180000\n')
 opts=['fullscreen:false','pauseOnLostFocus:false','enableVsync:false','maxFps:25','renderDistance:3','simulationDistance:4','graphicsMode:"fast"','resourcePacks:[]','preferredGraphicsBackend:"opengl"','soundDevice:"No Output"','narrator:0']+['soundCategory_'+k+':0.0' for k in ('master','music','record','weather','block','hostile','neutral','player','ambient','voice','ui')]
 (cli/'options.txt').write_text('\n'.join(opts)+'\n');(srv/'whitelist.json').write_text(json.dumps([dict(uuid=str(uuid.UUID(bytes=hashlib.md5(b'OfflinePlayer:labplayer').digest(),version=3)),name='labplayer')]));(srv/'qa-action').write_text('wait')
 proxy=['-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9']
 sargs=srv/'java.args';argsfile(sargs,['-XX:ActiveProcessorCount=2','-Xms192m','-Xmx1500m','-Djava.awt.headless=true','-Dcopimine.ac.testMode=true','-Dcopimine.test.r137=true','-Dcopimine.test.wave1=true','-Dqa.i.tail='+str(a.ticks),'-Dcopimine.test.r137.requireDamage=true','-Dcopimine.play.path=fixture.bin',*proxy,'-Dfabric.gameJarPath='+str(scp[0]),'-cp',os.pathsep.join(map(str,scp)),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui'])
 cargs=cli/'java.args';argsfile(cargs,['-Xms256m','-Xmx1600m','-XX:ActiveProcessorCount=2','-Dcopimine.test.r137=true','-Dcopimine.r137.action='+str(srv/'qa-action'),'-Dorg.lwjgl.openal.libname='+str(Q/'native/libopenal.so'),*proxy,'-Dfabric.gameJarPath='+str(cjar),'-cp',os.pathsep.join(map(str,c_cp)),'net.fabricmc.loader.impl.launch.knot.KnotClient','--version','26.4','--gameDir',cli,'--assetsDir',Q/'assets','--assetIndex','36','--accessToken','offline','--username','labplayer','--width','480','--height','300','--quickPlayMultiplayer','127.0.0.1:'+str(sp)])
 env={k:v for k,v in os.environ.items() if not k.startswith(('COPIMINE_','CMEND_')) and k not in ('DISPLAY','WAYLAND_DISPLAY','XAUTHORITY')}
 sev=env|dict(COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_PORT=str(port()),COPIMINE_AC_APPEAL_PORT=str(port()),COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_hex(32))
 print('TEST',a.name,sha,'cloud loopback',sp,flush=True)
 ps=pc=px=None;bro=None
 with (srv/'server.log').open('wb') as slo,(cli/'client.log').open('wb') as clo,(case/'x.log').open('wb') as xlo:
  try:
   # The official SDL3 native library's windowless EGL path was verified to provide OpenGL 4.5 in this cloud environment. No display server or physical window.
   interfaces=[x.split(':')[0].strip() for x in Path('/proc/net/dev').read_text().splitlines()[2:]];assert interfaces==['lo'],interfaces
   cev=env|dict(SDL_VIDEODRIVER='offscreen',SDL_AUDIODRIVER='dummy',LIBGL_ALWAYS_SOFTWARE='true',EGL_PLATFORM='surfaceless',LP_NUM_THREADS='2',ALSOFT_DRIVERS='null',ALSOFT_CONF=str(Q/'openal-null.ini'),ALSOFT_LOGLEVEL='3',ALSOFT_LOGFILE=str(cli/'alsoft.log'))
   subprocess.run([sys.executable,str(Q/'silent_probe.py'),str(Q/'native/libopenal.so')],env=cev,check=True,timeout=12); print('QA_SILENT_PREFLIGHT all volumes zero, verified exact linux OpenAL null only',flush=True)
   ps=subprocess.Popen([str(JAVA),'@'+str(sargs)],cwd=srv,env=sev,stdin=subprocess.PIPE,stdout=slo,stderr=subprocess.STDOUT)
   deadline=time.monotonic()+180
   while 'Done (' not in logread(srv/'server.log'):
    if ps.poll() is not None or time.monotonic()>deadline:raise RuntimeError('server did not start')
    time.sleep(.5)
   cap=secrets.token_hex(32);bro=socket.socket();bro.bind(('127.0.0.1',0));bro.listen(1);bro.settimeout(1)
   ver='2.0.28'
   def serve_broker():
    while True:
     try:peer,addr=bro.accept()
     except TimeoutError:continue
     except OSError:return
     with peer:
      peer.settimeout(3);req=b''
      try:
       while b'\n' not in req and len(req)<100:
        part=peer.recv(100-len(req))
        if not part:break
        req+=part
       if addr[0]!='127.0.0.1' or req.decode('ascii',errors='ignore')!='CMPLAY1 '+cap+'\n':continue
       if not any('OpenAL initialized on device '+x in logread(cli/'client.log') for x in ('No Output','OpenAL Soft on No Output')):print('Admission held: expected null-output marker absent',flush=True);continue
       ticket=str(int(time.time()))+'.'+uuid.uuid4().hex;mac=hmac.new(secret,f'play1|labplayer|{ver}|{sha}|{ticket}'.encode(),hashlib.sha256).hexdigest();peer.sendall(('OK '+ticket+'.'+mac+'\n').encode());print('FIXTURE_BROKER_SIGNED synthetic=true',flush=True)
      except OSError:pass
   threading.Thread(target=serve_broker,daemon=True).start();cev.update(COPIMINE_PLAY_SERVER='127.0.0.1:'+str(sp),COPIMINE_PLAY_BROKER_CAP=cap,COPIMINE_PLAY_BROKER_PORT=str(bro.getsockname()[1]),COPIMINE_LAUNCHER_VERSION=ver)
   pc=subprocess.Popen([str(JAVA),'@'+str(cargs)],cwd=cli,env=cev,stdin=subprocess.DEVNULL,stdout=clo,stderr=subprocess.STDOUT)
   start=time.monotonic()
   while ps.poll() is None and pc.poll() is None and time.monotonic()-start<550:
    cl=logread(cli/'client.log');al=logread(cli/'alsoft.log')
    if 'Failed to create backend Vulkan' in cl and 'Failed to create backend OpenGL' in cl:raise RuntimeError('No supported native renderer')
    for line in (cl+'\n'+al).splitlines():
     if ('OpenAL initialized on device' in line or 'Opening playback device' in line) and 'No Output' not in line:raise RuntimeError('Non-null playback device')
     if 'Initialized backend "' in line and 'backend "null"' not in line:raise RuntimeError('Non-null backend')
    time.sleep(.4)
   print('SERVER_RC',ps.poll(),'CLIENT_RC',pc.poll(),'ELAPSED',time.monotonic()-start,flush=True)
  finally:
   if bro:bro.close()
   cleanup(pc)
   if ps and ps.poll() is None:
    try:ps.stdin.write(b'stop\n');ps.stdin.flush();ps.wait(20)
    except Exception:cleanup(ps)
   cleanup(px)
 sd=logread(srv/'server.log');cl=logread(cli/'client.log');al=logread(cli/'alsoft.log');assert any('OpenAL initialized on device '+x in cl for x in ('No Output','OpenAL Soft on No Output')) and 'Initialized backend "null"' in al
 for line in sd.splitlines():
  if any(k in line for k in ('R137_SIGNED_REAL_CLIENT_READY','R139_BEGIN','R139_END','R137_NATIVE_MOVE_DONE','R137_NATIVE_MOVE_FAIL','QA_P1_','AssertionError','failed NoSlow','failed AntiKB','lost connection:')):print(line)
 # The actual native client must see the real lease and perform actual shield-side collision during the ray.
 import re
 actual_collision=[l for l in cl.splitlines() if "QA_NATIVE_COLLISION" in l and "use=true" in l and "8:-1:canCollide=true" in l and ":cast=1:" in l]
 actual_lease=[l for l in cl.splitlines() if "QA_NATIVE_LEASE" in l and re.search(r"guardians=\[\d+:1:true:",l)]
 pred_flags=[l for l in sd.splitlines() if "QA_PRED " in l and float(re.search(r" change=([\d.\-Ee]+)",l)[1])>0.001]
 print("QA_P1_REAL_CLIENT_RECEIPTS sideCollision="+str(len(actual_collision))+" activeLease="+str(len(actual_lease))+" noSlowIncreaseSamples="+str(len(pred_flags)),flush=True)
 return 0 if 'R137_NATIVE_MOVE_DONE' in sd and len(actual_collision)>=8 and len(actual_lease)>=12 and 'QA_P1_SERVER_PASS' in sd else 1
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--jar',type=lambda x:Path(x).resolve(),required=True);p.add_argument('--sha',required=True);p.add_argument('--name',required=True);p.add_argument('--offset',type=int,default=0);p.add_argument('--ticks',type=int,default=100);raise SystemExit(run(p.parse_args()))
