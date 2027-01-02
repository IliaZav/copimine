"""One-class native role21 passive collision fix, pinned to R142 transport."""
from pathlib import Path
import hashlib,zipfile,subprocess,sys,os,json,copy,tempfile
Q=Path(__file__).resolve().parent
BASE='6e4b5f13ec2bce695d3f610c7691a7ddeb9926711d955ab6a22d44f8fbf025d7'
ENTRY='me/copimine/fabric/RiftMobs$Tentacle.class'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def main():
 base,out,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:]);assert sha(base)==BASE and out.parent==Q and not out.exists()
 asm=sorted(p for p in (lab/'libraries').rglob('*.jar') if p.name.startswith('asm'))
 with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(base) as z:
  t=Path(td);cls=t/'classes';cls.mkdir();cp=os.pathsep.join(map(str,asm));subprocess.run([str(jdk/'bin/javac'),'-J-Xmx650m','-J-XX:ActiveProcessorCount=2','--release','25','-proc:none','-d',str(cls),'-cp',cp,str(Q/'PatchGripPush.java')],check=True)
  orig=t/'original.class';dest=t/'patched.class';orig.write_bytes(z.read(ENTRY));subprocess.run([str(jdk/'bin/java'),'-cp',os.pathsep.join(map(str,[cls,*asm])),'PatchGripPush',str(orig),str(dest)],check=True)
  with zipfile.ZipFile(out,'x') as w:
   for i in z.infolist():w.writestr(copy.copy(i),dest.read_bytes() if i.filename==ENTRY else z.read(i))
   w.comment=z.comment
  with zipfile.ZipFile(out) as v:
   assert v.testzip() is None and len(set(v.namelist()))==len(v.namelist()) and set(v.namelist())==set(z.namelist());assert [k for k in z.namelist() if z.read(k)!=v.read(k)]==[ENTRY]
  meta={'base':BASE,'sha256':sha(out),'changed':[ENTRY],'added':[]};out.with_suffix('.json').write_text(json.dumps(meta,indent=2)+'\n');print(json.dumps(meta),flush=True)
if __name__=='__main__':main()
