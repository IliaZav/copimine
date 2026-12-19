#!/usr/bin/env python3
"""Crash / party-wipe regression on localhost. Opens a new world, never a production directory."""
from pathlib import Path
import argparse, hashlib, json, os, shutil, socket, subprocess, tempfile

f=Path(__file__).resolve().parent
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--runtime',type=lambda x:Path(x).resolve(),required=True)
p.add_argument('--jar',type=lambda x:Path(x).resolve(),required=True)
p.add_argument('--mode',choices=('journal','wipe'),required=True)
a=p.parse_args()
r=a.runtime
java=str(r/'jdk/bin/java')
jars=lambda n:sorted((r/'libraries'/n).rglob('*.jar'))
libraries=os.pathsep.join(map(str,[*jars('fabric'),*jars('mojang')]))
cp=os.pathsep.join([libraries,*map(str,jars('compile-api')),str(a.jar)])
stand=Path(tempfile.mkdtemp(prefix='audit-'+a.mode+'.', dir=f))
server=stand/'server'
classes=stand/'classes'
mods=server/'mods'
mods.mkdir(parents=True)
print('WORKSPACE',stand, flush=True)
with a.jar.open('rb') as input:
    print('EXACT_JAR',hashlib.file_digest(input,'sha256').hexdigest(), flush=True)
shutil.copyfile(a.jar,mods/'CopiMine.jar')
name='ArenaJournalCrashFixture' if a.mode=='journal' else 'PartyWipeFixture'
subprocess.run([str(r/'jdk/bin/javac'),'--release','25','-proc:none','-cp',cp,'-d',str(classes),str(f/(name+'.java'))],check=True)
metadata={'schemaVersion':1,'id':'copimine_audit_'+a.mode,'version':'1.0.0','environment':'server',
          'entrypoints':{'server':['me.copimine.fabric.test.'+name]},
          'depends':{'fabricloader':'>=0.20.1','copimine_rift':'*','minecraft':'26.4'}}
(stand/'fabric.mod.json').write_text(json.dumps(metadata),encoding='utf-8')
subprocess.run([str(r/'jdk/bin/jar'),'cf',str(mods/'fixture.jar'),'-C',str(stand),'fabric.mod.json','-C',str(classes),'.'],check=True)
with socket.socket() as test:
    test.bind(('127.0.0.1',0))
    port=test.getsockname()[1]
(server/'eula.txt').write_text('eula=true\n')
(server/'arena-journal-disposable-fixture.marker').write_text('disposable-0139-loopback\n')
(server/'server.properties').write_text(f'''server-ip=127.0.0.1
server-port={port}
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
level-name=journal-audit-disposable
level-type=minecraft:flat
generator-settings={{"biome":"minecraft:plains","layers":[{{"block":"minecraft:bedrock","height":1}},{{"block":"minecraft:stone","height":3}}],"structure_overrides":[]}}
generate-structures=false
view-distance=5
simulation-distance=5
spawn-protection=0
''')
def boot(phase, properties, code, marker):
    logfile=stand/(phase+'.log')
    with logfile.open('wb') as log:
        proc=subprocess.run([java,'-XX:ActiveProcessorCount=2','-XX:+UseSerialGC','-Xms256m','-Xmx1300m',
              *properties,'-Dfabric.gameJarPath='+str(r/'libraries/mojang/META-INF/versions/26.4/server-26.4.jar'),
              '-cp',libraries,'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui'],
             cwd=server, env={**os.environ,'COPIMINE_FEED_PORT':'0'},
             stdout=log,stderr=subprocess.STDOUT,timeout=150)
    contents=logfile.read_text(errors='replace')
    if proc.returncode!=code or marker not in contents:
        print(contents[-7500:],end='')
        raise SystemExit(f'Native RED mode={phase}, exit={proc.returncode}, expected marker {marker}')
    print(next(l for l in contents.splitlines() if marker in l),flush=True)
if a.mode=='journal':
    def opt(x):return ['-Dcopimine.test.arenaJournalCrash=true','-Dcopimine.test.arenaJournalMode='+x]
    boot('record',opt('record'),23,'ARENA_JOURNAL_CRASH_WINDOW')
    boot('read',opt('read'),0,'ARENA_JOURNAL_CRASH_PASS')
else:
    boot('wipe',['-Dcopimine.test.partyWipe=true'],0,'COPIMINE_PARTY_WIPE PASS')
