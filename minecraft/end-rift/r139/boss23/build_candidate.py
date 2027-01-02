from pathlib import Path
import copy,tempfile,hashlib,subprocess,zipfile,json,os,sys
from build import compile_java
Q=Path(__file__).resolve().parent
LAB=Path(os.environ['COPIMINE_LAB'])
JDK=Path(os.environ['JAVA_HOME'])
BASE=Path(os.environ['COPIMINE_BASE_JAR'])
S='me/copimine/fabric/event/'
CH=[S+'InfernoController.class',S+'KilnFlood.class','me/copimine/fabric/mixin/GuardianGeyserSlotMixin.class',S+'GuardianGeyserController.class',S+'ForgeChains.class',S+'CalderaDuel.class','me/copimine/fabric/RiftMobs$Guardian.class']
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
 assert sha(BASE)=='751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398'
 out=Q/sys.argv[1]
 libs=[p for n in ('versions','libraries','api') for p in (LAB/n).rglob('*.jar')]
 asm=[p for p in libs if p.name.startswith('asm') and 'org' in p.parts]
 with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(BASE) as z:
  t=Path(td);cls=t/'c';tool=t/'tool'
  compile_java(JDK,[BASE,*libs],[Q/(f+'.java') for f in ('ForgeHazardFloor','KilnFire','ForgeRest','WarningLava','WarnFlow','WarnHeat')],cls,t/'c.args')
  compile_java(JDK,asm,[Q/'PatchBoss.java'],tool,t/'t.args')
  repl={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')}
  for k in CH:
   a=t/'a';b=t/'b';a.write_bytes(z.read(k))
   subprocess.run([str(JDK/'bin/java'),'-cp',os.pathsep.join(map(str,[tool,*asm])),'PatchBoss',str(a),str(b)],check=True);repl[k]=b.read_bytes()
  cfg='copimine.r139-warning-lava.server.mixins.json'
  repl[cfg]=json.dumps(dict(required=True,package='me.copimine.fabric.event.r139mix',compatibilityLevel='JAVA_25',mixins=['WarnFlow','WarnHeat'],injectors={'defaultRequire':1})).encode()
  meta=json.loads(z.read('fabric.mod.json'));meta['entrypoints']['server'].append('me.copimine.fabric.event.WarningLava');meta['mixins'].append(dict(config=cfg,environment='server'));repl['fabric.mod.json']=json.dumps(meta,ensure_ascii=False,indent=2).encode()+b'\n'
  with zipfile.ZipFile(out,'x') as outz:
   for info in z.infolist():outz.writestr(copy.copy(info),repl.get(info.filename,z.read(info)))
   for k in sorted(set(repl)-set(z.namelist())):
    i=zipfile.ZipInfo(k,date_time=(2027,1,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;outz.writestr(i,repl[k])
   outz.comment=z.comment
  with zipfile.ZipFile(out) as n:
   assert n.testzip() is None;assert sorted(k for k in z.namelist() if z.read(k)!=n.read(k))==sorted(CH+['fabric.mod.json'])
  print(json.dumps(dict(jar=sha(out),entries=sorted(repl))))
if __name__=='__main__':main()