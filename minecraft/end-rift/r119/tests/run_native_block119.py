"""Compile and run the actual Fabric/Minecraft 26.4 loopback inventory protocol trial.
No rendered client window; isolated test profile, one ephemeral signed fixture account.
Required environment: COPIMINE_R115_QA_ROOT, COPIMINE_R115_JAR, COPIMINE_R115_CLIENT_PROFILE,
COPIMINE_PE_API_JAR, COPIMINE_PE_KEY_JAR, COPIMINE_GRIM_JAR, COPIMINE_SQLITE_JAR, JAVA_HOME.
Client profile contains a synthetic client.args launch template and installed game mod JARs.
--codec selects direct PacketEvents roundtrip + unsupported block gate, otherwise TCP join/rejoin.
"""
from pathlib import Path
import hashlib,hmac,json,os,re,secrets,shutil,socket,sqlite3,subprocess,sys,time,uuid

root=Path(os.environ['COPIMINE_R115_QA_ROOT']).resolve(strict=True)
mod=Path(os.environ['COPIMINE_R115_JAR']).resolve(strict=True)
profile=Path(os.environ['COPIMINE_R115_CLIENT_PROFILE']).resolve(strict=True)
lab=root/'lab'; pe=Path(os.environ['COPIMINE_PE_API_JAR']).resolve(strict=True); keyjar=Path(os.environ['COPIMINE_PE_KEY_JAR']).resolve(strict=True)
grim=Path(os.environ['COPIMINE_GRIM_JAR']).resolve(strict=True); sqlite=Path(os.environ['COPIMINE_SQLITE_JAR']).resolve(strict=True)
jdk=Path(os.environ['JAVA_HOME'])/'bin'; src=Path(__file__).with_name('native'); codec='--codec' in sys.argv
assert hashlib.sha256(pe.read_bytes()).hexdigest()=='84b1e3d77d600da703033c013ca246f8385676c8c6acbe6a0632919f3c9f087b'
assert hashlib.sha256(keyjar.read_bytes()).hexdigest()=='23617ecb49c400672988503ee53afc21955bab402983ef3ef737eaee70e7bc35'
work=root/('r119-native-'+secrets.token_hex(5));work.mkdir(); print('LAB',work.name,flush=True)
server=work/'server';client=work/'client';classes=work/'classes-server';clientclasses=work/'classes-client'
for p in (server,client,classes,clientclasses):p.mkdir()
for p in (server,client):(p/'mods').mkdir();shutil.copy(mod,p/'mods'/'CopiMine.jar')
for m in profile.joinpath('mods').glob('*.jar'):
    if m.name.lower()!='copimine.jar' and not m.name.startswith('qa-'):shutil.copy(m,client/'mods')
shutil.copy(grim,server/'mods');shutil.copy(sqlite,server/'mods');
libs=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')];cp=os.pathsep.join(map(str,[mod,pe,keyjar,*libs]))
java=str(jdk/'java.exe');javac=str(jdk/'javac.exe');jar=str(jdk/'jar.exe')
def compile_jar(out,source_files,metadata,classpath,path,mixins=None):
    subprocess.run([javac,'--release','25','-proc:none','-encoding','UTF-8','-cp',classpath,'-d',str(out),*map(str,source_files)],check=True)
    (out/'fabric.mod.json').write_text(json.dumps(metadata),encoding='utf-8')
    if mixins:(out/'qa.native-item.mixins.json').write_text(json.dumps(mixins),encoding='utf-8')
    subprocess.run([jar,'cf',str(path),'-C',str(out),'.'],check=True)
if codec:
    compile_jar(classes,[src/'PeProbe.java'],{'schemaVersion':1,'id':'qa_pe_probe','version':'1.0','environment':'server','entrypoints':{'server':['qa.PeProbe']}},cp,server/'mods'/'qa-pe-probe.jar')
else:
    compile_jar(classes,[src/'NativeItemServer.java',src/'TraceEncoder.java',src/'TraceConnection.java'],{'schemaVersion':1,'id':'qa_native_item_server','version':'1.0','environment':'server','entrypoints':{'server':['qa.NativeItemServer']},'mixins':['qa.native-item.mixins.json']},cp,server/'mods'/'qa-native-server.jar',{'required':True,'package':'qa.mixin','compatibilityLevel':'JAVA_25','mixins':['TraceEncoder','TraceConnection'],'injectors':{'defaultRequire':1}})
    raw=profile.joinpath('client.args').read_text(encoding='utf-8-sig').splitlines()
    ix=raw.index('"-cp"') if '"-cp"' in raw else raw.index('-cp')
    clientcp=raw[ix+1].strip('"')+os.pathsep+os.pathsep.join(map(str,[mod,*[p for p in libs if p.parent==lab/'api']]))
    compile_jar(clientclasses,[src/'NativeWirePeer.java'],{'schemaVersion':1,'id':'qa_native_wire_peer','version':'1.0','environment':'client','entrypoints':{'preLaunch':['qa.NativeWirePeer']}},clientcp,client/'mods'/'qa-native-wire.jar')
    # Use only synthetic identity and isolated game directory; preserve the provided classpath/assets read-only.
    raw[raw.index('"--gameDir"')+1]='"'+client.as_posix()+'"'
    raw[raw.index('"--username"')+1]='"LabPlayer"';raw[raw.index('"--accessToken"')+1]='"offline"'
    (client/'client.args').write_text('\n'.join(raw),encoding='utf-8')

(server/'loopback-fixture.marker').touch();(server/'config'/'copimine').mkdir(parents=True)
(server/'config'/'copimine'/'auth.properties').write_text('enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n',encoding='ascii')
with sqlite3.connect(server/'auth-fixture.db') as db:db.execute('create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)')
shutil.copy(lab/'eula.txt',server);shutil.copy(root/'handoff104j-codex'/'config'/'copimine'/'alchemy.json',server/'config'/'copimine'/'alchemy.json')
def port():
    with socket.socket() as sock:sock.bind(('127.0.0.1',0));return sock.getsockname()[1]
mcport=port();bridgeport=port()
props=next((root/'source'/'R61').rglob('run-phase3-native.sh')).read_text().split('<<EOFPROP\n')[1].split('EOFPROP')[0].replace('$port',str(mcport))
assert 'server-ip=127.0.0.1' in props
props=re.sub(r'(?m)^network-compression-threshold=.*$','network-compression-threshold=-1',props).replace('online-mode=true','online-mode=false').replace('enforce-secure-profile=true','enforce-secure-profile=false');(server/'server.properties').write_text(props+'\nnetwork-compression-threshold=-1\n')
offline_uuid=uuid.UUID(bytes=hashlib.md5(b'OfflinePlayer:LabPlayer').digest(),version=3);(server/'whitelist.json').write_text(json.dumps([{'uuid':str(offline_uuid),'name':'LabPlayer'}]))
master=secrets.token_bytes(32);(server/'fixture.bin').write_bytes(master)
env={k:v for k,v in os.environ.items() if not k.startswith('COPIMINE_')};env.update(CM_TEST_PASSWORD=secrets.token_urlsafe(16),COPIMINE_FEED_PORT='0',COPIMINE_SITE_BRIDGE_TOKEN=secrets.token_urlsafe(36),COPIMINE_SITE_BRIDGE_PORT=str(bridgeport),COPIMINE_AC_APPEAL_PORT=str(port()),JAVA_HOME=str(jdk.parent))
run_cp=os.pathsep.join(map(str,[p for d in ('versions','libraries') for p in (lab/d).rglob('*.jar')]))
cmd=[java,'-Dcopimine.ac.testMode=true','-Dcopimine.play.path=fixture.bin','-XX:ActiveProcessorCount=4','-Xms256m','-Xmx1500m','-Djava.net.preferIPv4Stack=true','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dminecraft.api.discovery.host=http://127.0.0.1:9','-Dfabric.gameJarPath='+str(next((lab/'versions').rglob('*.jar'))),'-cp',run_cp,'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
flags=getattr(subprocess,'CREATE_NO_WINDOW',0)
log=server/'server.log'
def client_run(iteration):
    ticket=str(int(time.time()))+'.'+uuid.uuid4().hex;sha=hashlib.sha256(mod.read_bytes()).hexdigest();version='2.0.18';key=hmac.new(master,f'play1|LabPlayer|{version}|{sha}|{ticket}'.encode(),hashlib.sha256).hexdigest();ce=env.copy();ce.update(COPIMINE_PLAY=ticket+'.'+key,COPIMINE_LAUNCHER_VERSION=version,CM_TEST_PORT=str(mcport),CM_TEST_CORE_PREFIX=sha[:16])
    if iteration:ce['CM_TEST_REJOIN']='1'
    output=client/f'wire-{iteration}.log'
    with output.open('wb') as f:
        p=subprocess.Popen([java,'@client.args'],cwd=client,env=ce,stdout=f,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,creationflags=flags)
        try:rc=p.wait(timeout=170)
        except subprocess.TimeoutExpired:p.terminate();rc=p.wait(timeout=15)
    t=output.read_text(encoding='utf-8',errors='replace')
    for line in t.splitlines():
        if any(m in line for m in ('NATIVE_WIRE_FABRIC_SYNC','NATIVE_WIRE_JOIN','NATIVE_WIRE_ATTEST','NATIVE_WIRE_AUTHENTICATED','NATIVE_WIRE_RECEIVED','NATIVE_WIRE_PASS','NATIVE_WIRE_FAIL')):print(line)
    return rc==0 and 'NATIVE_WIRE_PASS serviceBlocks=3' in t

with log.open('wb') as sout:
    process=subprocess.Popen(cmd,cwd=server,env=env,stdout=sout,stderr=subprocess.STDOUT,stdin=subprocess.PIPE,creationflags=flags)
    passed=False
    try:
        if codec:
            process.wait(timeout=120);passed=process.returncode==0 and 'R115_PE_PASS' in log.read_text(encoding='utf-8',errors='replace')
        else:
            until=time.time()+120
            while time.time()<until:
                if process.poll() is not None:raise RuntimeError('server exited')
                t=log.read_text(encoding='utf-8',errors='replace')
                if 'Done (' in t and 'COPIMINE_PE_ITEM_BRIDGE_READY' in t:break
                time.sleep(1)
            else:raise RuntimeError('server startup timeout')
            passed=client_run(0)
            if passed:time.sleep(3);passed=client_run(1)
    finally:
        if process.poll() is None:
            try:process.stdin.write(b'stop\n');process.stdin.flush();process.wait(timeout=45)
            except Exception:process.terminate();process.wait(timeout=15)
text=log.read_text(encoding='utf-8',errors='replace')
for line in text.splitlines():
    if any(m in line for m in ('COPIMINE_PE_ITEM_BRIDGE_READY','COPIMINE_PE_BLOCK_MAPPING_REQUIRED','R115_PE_PASS','NATIVE_ITEM joined','NATIVE_ITEM authenticated','NATIVE_ITEM given','NATIVE_ITEM disconnected','NATIVE_BLOCK_PLACEMENT','NATIVE_BLOCK_BREAK','NATIVE_BLOCK_REJOIN','NATIVE_BLOCK_FAIL','R119_NATIVE_BLOCK_MAP_READY')):print(line)
print('NATIVE_CODEC_PASS' if codec else 'NATIVE_JOIN_REJOIN_PASS',passed,'serverExit',process.returncode)
if not passed or process.returncode!=0 or (not codec and (any(x not in text for x in ('NATIVE_BLOCK_PLACEMENT PASS','NATIVE_BLOCK_BREAK PASS','NATIVE_BLOCK_REJOIN PASS')) or any(x in text for x in ('NATIVE_BLOCK_FAIL','Invalid packet received','PacketProcessException')))):raise SystemExit(1)
