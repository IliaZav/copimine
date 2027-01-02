from pathlib import Path
import copy,sys,hashlib,zipfile,subprocess,os,json
w=Path(__file__).resolve().parent
r=w.parents[1]; base=r/'artifacts/R143-v3-transport.jar';out=r/'artifacts/CopiMine-R144-candidate.jar'; jdk=r/'tools/jdk-25.0.5.1+2/bin'; lab=r/'lab'
assert hashlib.sha256(base.read_bytes()).hexdigest()=='0ee0c922d8695bebff0dd9d319d4e459ed05a37bb0648a6888fd86f8602bf542'
cp=os.pathsep.join(map(str,[base,*[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]]))
classes=w/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'-encoding','UTF-8','--release','25','-proc:none','-cp',cp,'-d',str(classes),str(w/'src/CoreOffering.java'),str(w/'tools/PatchDirectCore.java')],check=True)
patched='me/copimine/fabric/event/DungeonRiftEntry.class'; original='me/copimine/fabric/event/CoreOffering.class'
with zipfile.ZipFile(base) as z:
 (classes/patched).write_bytes(z.read(patched))
 subprocess.run([str(jdk/'java'),'-cp',str(classes)+os.pathsep+cp,'PatchDirectCore',str(classes/patched)],check=True)
 delta={n:(classes/n).read_bytes() for n in (patched,original)}
 with zipfile.ZipFile(out,'x') as q:
  for i in z.infolist():q.writestr(copy.copy(i),delta.get(i.filename,z.read(i)))
 with zipfile.ZipFile(out) as q:
  assert q.testzip() is None and q.namelist()==z.namelist()
  assert {i for i in q.namelist() if q.read(i)!=z.read(i)}==set(delta)
 print('2 changed entries',list(delta),'sha',hashlib.sha256(out.read_bytes()).hexdigest())
