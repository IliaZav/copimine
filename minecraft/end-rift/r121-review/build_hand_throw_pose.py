from pathlib import Path
import os,subprocess,sys,tempfile,zipfile,hashlib
base,lab,out=map(lambda x:Path(x).resolve(),sys.argv[1:])
assert not out.exists() and hashlib.file_digest(base.open("rb"),"sha256").hexdigest()=="460c86a09e6505e567ba5eb56e009d33480e72cfa326d0fd28245889d1ab1b15"
src=Path(__file__).parent.resolve();j=Path(os.environ["JAVA_HOME"])/"bin"
deps=[p for d in ("api","libraries","versions") for p in (lab/d).rglob("*.jar")]
with tempfile.TemporaryDirectory() as nam:
 c=Path(nam)
 subprocess.run([j/"javac.exe","--release","25","-proc:none","-cp",os.pathsep.join(map(str,[base,Path(os.environ["COPIMINE_CLIENT_API"]),*deps])),"-d",c,src/"CompactHandMotion.java",src/"BakedPalm.java"],check=True)
 edits={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob("*.class")}
 assert set(edits)=={"me/copimine/client/CompactHandMotion.class","me/copimine/fabric/event/BakedPalm.class"}
 with zipfile.ZipFile(base) as old,zipfile.ZipFile(out,"x") as new:
  for i in old.infolist():new.writestr(i,edits.get(i.filename,old.read(i)))
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b: assert b.testzip() is None and all(a.read(n)==b.read(n) for n in a.namelist() if n not in edits)
 print(out,hashlib.file_digest(out.open("rb"),"sha256").hexdigest(),sorted(edits))
