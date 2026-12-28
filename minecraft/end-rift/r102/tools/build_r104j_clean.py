"""Reproducibly remove the unapproved decorative mantle from an exact, local R104i. No downloads or game/world writes."""
import argparse,hashlib,os,zipfile,subprocess,tempfile
from pathlib import Path
D=lambda b:hashlib.sha256(b).hexdigest();p=argparse.ArgumentParser(description=__doc__);p.add_argument('--base',required=True,type=Path);p.add_argument('--out',required=True,type=Path);p.add_argument('--classpath',required=True);p.add_argument('--javac',default='javac');a=p.parse_args();root=Path(__file__).resolve().parents[1];old='me/copimine/client/SealGuardianMantle';render='me/copimine/client/NativeRenderers$GuardianRenderer.class';strip={old+'.class':'0d2bfba87d8a926cd06a48013850a1792ec89c4bbb1ccb59fa4290d98a365741',old+'$Facet.class':'0aa23d5b02423117dcdcaef0825f86ef198a9fe6510f6631c17480a47d265efb',old+'$Plate.class':'611728b56cf8966b16482368c8f4d9990c86b0b5e24290ea1857a254f33adefb'}
if a.out.exists() or a.out.resolve()==a.base.resolve() or D(a.base.read_bytes())!='33ba157532d107e8cdc645846195937eccf816e821855e0257a8816fba449dec':raise SystemExit('Supply the exact R104i JAR and an unused, different output path.')
with tempfile.TemporaryDirectory() as td,zipfile.ZipFile(a.base)as base:
 t=Path(td);check={**strip,render:'8dce9b88e23da0780a963ce7d61b7cf273345d31e87db8d03aeea9a8a309637e'}
 if any(D(base.read(n))!=h for n,h in check.items()) or {n for n in base.namelist() if n.endswith('.class') and old.encode()in base.read(n)}!=set(check):raise SystemExit('Unexpected callers or geometry ownership; no output written.')
 (t/'before.class').write_bytes(base.read(render));subprocess.run([a.javac,'--release','25','-proc:none','-d',str(t),'-cp',a.classpath,str(root/'tools/RemoveUnapprovedMantle.java')],check=True);java=str(Path(a.javac).with_name('java')) if Path(a.javac).parent!=Path('.') else 'java';subprocess.run([java,'-cp',str(t)+os.pathsep+a.classpath,'RemoveUnapprovedMantle',str(t/'before.class'),str(t/'after.class')],check=True);raw=(t/'after.class').read_bytes();assert old.encode()not in raw
 with zipfile.ZipFile(a.out,'x')as out:
  for i in base.infolist():
   if i.filename not in strip:out.writestr(i,raw if i.filename==render else base.read(i))
  out.comment=base.comment
 with zipfile.ZipFile(a.out)as o:assert o.testzip()is None and old+'.class'not in o.namelist()
print(a.out.name,a.out.stat().st_size,D(a.out.read_bytes()))
