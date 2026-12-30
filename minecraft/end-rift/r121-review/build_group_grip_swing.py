from pathlib import Path
import os,subprocess,sys,tempfile,zipfile,hashlib
base,lab,out=map(lambda x:Path(x).resolve(),sys.argv[1:])
assert not out.exists() and hashlib.file_digest(base.open("rb"),"sha256").hexdigest() in {"460c86a09e6505e567ba5eb56e009d33480e72cfa326d0fd28245889d1ab1b15","8021565729a205fea6252f6e7247721c0407942a2c32f8add01a6e72aa809531"} # T33 replaces both T32 entries, so exact T31 is a valid direct base.
src=Path(__file__).parent.resolve();j=Path(os.environ["JAVA_HOME"])/"bin"
asm=[next((lab/"libraries"/"org"/"ow2"/"asm"/n/"9.10.1").glob("*.jar")) for n in ("asm","asm-tree")]
deps=[p for d in ("api","libraries","versions") for p in (lab/d).rglob("*.jar")]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);c=t/"classes";c.mkdir()
 subprocess.run([j/"javac.exe","--release","25","-cp",os.pathsep.join(map(str,asm)),"-d",t,src/"GroupGripSwingBind.java"],check=True)
 subprocess.run([j/"java.exe","-cp",os.pathsep.join(map(str,[t,*asm])),"GroupGripSwingBind",base,c],check=True)
 subprocess.run([j/"javac.exe","--release","25","-proc:none","-cp",os.pathsep.join(map(str,[c,base,Path(os.environ["COPIMINE_CLIENT_API"]),*deps])),"-d",c,*[src/n for n in ("CompactHandMotion.java","BakedPalm.java","WallThrowPlanner.java","CompactGripPath.java","GroupGripSwing.java")]],check=True)
 edits={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob("*.class")}
 with zipfile.ZipFile(base) as old,zipfile.ZipFile(out,"x") as new:
  for i in old.infolist():new.writestr(i,edits.get(i.filename,old.read(i)))
  for name in edits.keys()-set(old.namelist()):new.writestr(name,edits[name],compress_type=zipfile.ZIP_DEFLATED)
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b: assert b.testzip() is None and all(a.read(n)==b.read(n) for n in a.namelist() if n not in edits)
 print(out,hashlib.file_digest(out.open("rb"),"sha256").hexdigest(),sorted(edits))
