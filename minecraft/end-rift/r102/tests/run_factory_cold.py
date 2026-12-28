"""QA harness; isolated Java process / same LAB world per restart. No live config or auth or secrets."""
from pathlib import Path
import subprocess as S,sys,zipfile,json,os,shutil,re,socket
import argparse
parser=argparse.ArgumentParser(description="Three clean JVM boots, fresh localhost QA world only.")
parser.add_argument("lab",type=Path);parser.add_argument("label");parser.add_argument("--version",choices=["94","95","96","100"],default="96");parser.add_argument("--accepted-eula",type=Path,required=True)
args=parser.parse_args();base=args.lab.resolve();work=base/'work';ver,label=args.version,args.label
assert args.accepted_eula.is_file() and any(line.strip()=="eula=true" for line in args.accepted_eula.read_text().splitlines()), "Supply the already-accepted LAB eula.txt"
assert ver in ('94','95','96','100') and re.fullmatch(r'cold[a-z0-9]+',label)
qa=Path(__file__).resolve().parent; cwd=base/'runs'/label;cwd.mkdir(exist_ok=False);(cwd/'mods').mkdir();(cwd/'config/copimine').mkdir(parents=True)
j=next((base/'jdk').glob('jdk-*/bin/javac'));compiled=cwd/'qa-classes';compiled.mkdir();mod=work/('CopiMine-R'+ver+'.jar')
versions=list((work/'lab/versions').rglob('*.jar'));libs=list((work/'lab/libraries').rglob('*.jar'))
cp=[mod,work/'map74/client-api.jar',*libs,*versions,*list((work/'lab/api').rglob('*.jar'))]
# Compiler always sees R94 test hooks, even when testing the R94 missing checkpoint regression.
S.run([str(j),'--release','25','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(compiled),str(qa/'BrewLabTrial.java'),str(qa/'FactoryCold.java')],check=True)
with zipfile.ZipFile(cwd/'mods/qa.jar','w') as z:
 z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'factory_cold_qa','version':'1.0','environment':'server','entrypoints':{'server':['me.copimine.fabric.brew.FactoryCold']}}))
 for f in compiled.rglob('*.class'):z.write(f,str(f.relative_to(compiled)))
shutil.copy(mod,cwd/'mods/CopiMine.jar');shutil.copy(work/'r102/release/alchemy-r93.json',cwd/'config/copimine/alchemy.json');(cwd/'config/copimine/auth.properties').write_text('enabled=false\n')
# Copy exact same authorized disposable flat-world settings; choose own unused loopback port.
shutil.copy(args.accepted_eula,cwd/'eula.txt')
with socket.socket() as sock:sock.bind(('127.0.0.1',0));port=sock.getsockname()[1]
(cwd/'server.properties').write_text(f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=true\nenforce-secure-profile=true\nenable-rcon=false\nmax-players=2\nlevel-name=disposable-factory-qa\nlevel-type=minecraft:flat\nspawn-protection=0\nview-distance=5\nsimulation-distance=4\nmax-tick-time=60000\n");(cwd/'loopback-fixture.marker').touch()
env={'JAVA_HOME':str(j.parent.parent),'HOME':str(cwd),'PATH':'/usr/bin:/bin','LC_ALL':'C.UTF-8','COPIMINE_FEED_PORT':'0'}
cmd=[str(j.parent/'java'),'-XX:ActiveProcessorCount=3','-Xms192m','-Xmx1500m','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9','-Dfabric.gameJarPath='+str(versions[0]),'-cp',os.pathsep.join(map(str,[*libs,*versions])),'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
for boot in range(1,4):
 log=base/'evidence'/f'{label}-boot{boot}.log'
 with log.open('wb') as f:r=S.run(cmd,cwd=cwd,env=env,stdout=f,stderr=S.STDOUT,timeout=165)
 s=log.read_text(errors='replace');print('BOOT',boot,'EXIT',r.returncode,' '.join(x.split(']: ')[-1] for x in s.splitlines() if 'FACTORY_COLD' in x or 'FACTORY_READ' in x or 'FACTORY_RETAINED' in x),flush=True)
 if ver=='94' and boot==2 and 'COLD_MISSING' in s:print('BASELINE_LOSS_VERIFIED');break
 assert r.returncode==0 and ['FACTORY_COLD_PREPARED','FACTORY_COLD_RESUMED','FACTORY_COLD_PASS'][boot-1] in s and 'FACTORY_COLD_FAIL' not in s
