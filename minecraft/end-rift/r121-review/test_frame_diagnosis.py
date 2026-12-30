"""Use the unmodified survival placement. Report frame direction and world position, even when area query disagrees."""
from pathlib import Path
import os,subprocess,sys,tempfile
project=Path(os.environ["COPIMINE_R115_QA_ROOT"]).parent/"source/minecraft/end-rift"
runner=(project/"r121/tests/run_brew121.py").read_text(encoding="utf-8").replace("source=Path(__file__).resolve().parents[2]","source=Path("+repr(str(project))+")")
k='helper=qa/"Plumbing104Trial.java"'
assert runner.count(k)==1
extra='''m=m.replace("if(found.isEmpty())return null;", """if(found.isEmpty()){
 var all=w.getEntitiesOfClass(ItemFrame.class,new AABB(a).inflate(16));
 System.out.println("R121_FRAME_NATIVE sameTick expected="+a.relative(face)+" face="+face+" nearby="+all.stream().map(z1->z1.getId()+"/"+z1.blockPosition().toShortString()+"/"+z1.getDirection()+"/"+z1.getBoundingBox()).toList());
 return null;}""")
m=m.replace("if(tick==20){useFrame", """if(tick==20){System.out.println("R121_FRAME_NATIVE after10="+w.getEntitiesOfClass(ItemFrame.class,new AABB(v).inflate(16)).stream().map(j->j.getId()+"/"+j.blockPosition().toShortString()+"/"+j.getDirection()+"/"+j.getBoundingBox()).toList());useFrame""")
'''
with tempfile.TemporaryDirectory() as t:
 p=Path(t)/"debug.py";p.write_text(runner.replace(k,extra+k),encoding="utf-8")
 subprocess.run([sys.executable,str(p),"plumbing"],check=True)
