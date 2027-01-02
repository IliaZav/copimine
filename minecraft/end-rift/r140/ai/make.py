from pathlib import Path
import tempfile,hashlib,copy,zipfile,subprocess,os,sys,shutil
from build import compile_java
Q=Path(__file__).resolve().parent
# Pinned standalone input. For integration apply the five-entry delta, or run this source patcher on the separately reviewed intermediate revision.
BASE=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();LAB=Path(sys.argv[3]).resolve();JDK=Path(sys.argv[4]).resolve()
sha=lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
if sha(BASE)!='fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c':raise ValueError("wrong R139 baseline")
CH=['me/copimine/fabric/event/LastSealController.class','me/copimine/fabric/event/CompactHands.class','me/copimine/client/PhaseFourMotion.class']
libs=[p for n in ('versions','libraries','api') for p in (LAB/n).rglob('*.jar')]
asm=[p for p in libs if p.name.startswith('asm') and 'org' in p.parts]
with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(BASE) as z:
 t=Path(td);cls=t/'c';tool=t/'tool'
 compile_java(JDK,[BASE,*libs],[Q/(f+'.java') for f in ('PhaseIVTempo','PhaseIVGait')],cls,t/'c.args')
 compile_java(JDK,asm,[Q/'PatchIV.java'],tool,t/'t.args')
 repl={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')}
 for k in CH:
  a=t/'a';b=t/'b';a.write_bytes(z.read(k))
  subprocess.run([str(JDK/'bin/java'),'-cp',os.pathsep.join(map(str,[tool,*asm])),'PatchIV',str(a),str(b)],check=True);repl[k]=b.read_bytes()
 with zipfile.ZipFile(out,'x') as outz:
  for info in z.infolist():outz.writestr(copy.copy(info),repl.get(info.filename,z.read(info)))
  for k in sorted(set(repl)-set(z.namelist())):
   i=zipfile.ZipInfo(k,date_time=(2027,1,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;outz.writestr(i,repl[k])
  outz.comment=z.comment
 with zipfile.ZipFile(out) as n:assert n.testzip() is None;assert sorted(k for k in z.namelist() if z.read(k)!=n.read(k))==sorted(CH)
 print('CANDIDATE',sha(out),'BASE',sha(BASE),sorted(repl))
