from pathlib import Path
import os,subprocess,sys,tempfile,zipfile,hashlib,io,math
from PIL import Image
base,lab,out=map(lambda x:Path(x).resolve(),sys.argv[1:])
assert not out.exists() and hashlib.file_digest(base.open("rb"),"sha256").hexdigest()=="65808b0ca11c502ab2f6c3e78bc8dce876c74dcbd5af5a02cf076a4d4026cdee"
src=Path(__file__).parent.resolve();j=Path(os.environ["JAVA_HOME"])/"bin"
asm=[next((lab/"libraries"/"org"/"ow2"/"asm"/n/"9.10.1").glob("*.jar")) for n in ("asm","asm-tree")]
deps=[p for d in ("api","libraries","versions") for p in (lab/d).rglob("*.jar")]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);c=t/"classes";c.mkdir()
 subprocess.run([j/"javac.exe","--release","25","-cp",os.pathsep.join(map(str,asm)),"-d",t,src/"GiantTentacleBind.java"],check=True)
 subprocess.run([j/"java.exe","-cp",os.pathsep.join(map(str,[t,*asm])),"GiantTentacleBind",base,c],check=True)
 subprocess.run([j/"javac.exe","--release","25","-proc:none","-cp",os.pathsep.join(map(str,[c,base,Path(os.environ["COPIMINE_CLIENT_API"]),*deps])),"-d",c,*[src/n for n in ("SealTentacleStrikeFrame.java","GiantTentacleMotion.java","SealTentacleStrikeController.java","SealTentacleStrikeClient.java")]],check=True)
 edits={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob("*.class")}
 with zipfile.ZipFile(base) as old:
  tex="assets/copimineclient/textures/entity/end_rift_tentacle_hd.png";img=Image.open(io.BytesIO(old.read(tex))).convert("RGBA");W,H=img.size
  new=Image.new("RGBA",(W*4,H*4));res=new.load();pix=img.load()
  for y in range(H*4):
   for x in range(W*4):
    R,G,B,A=pix[x//4,y//4];k=.96+.09*(.5+.5*math.sin(x*1.71+y*2.37))+.018*math.sin((x+y*3)*.65)
    res[x,y]=tuple(min(255,max(0,int(v*k))) for v in (R,G,B))+(A,)
  buf=io.BytesIO();new.save(buf,format="PNG")
  edits["assets/copimineclient/textures/entity/end_rift_giant_tentacle_hd.png"]=buf.getvalue()
  with zipfile.ZipFile(out,"x") as z:
   for i in old.infolist():z.writestr(i,edits.get(i.filename,old.read(i)))
   for name in edits.keys()-set(old.namelist()):z.writestr(name,edits[name],compress_type=zipfile.ZIP_DEFLATED)
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b: assert b.testzip() is None and all(a.read(n)==b.read(n) for n in a.namelist() if n not in edits)
 print(out,hashlib.file_digest(out.open("rb"),"sha256").hexdigest(),sorted(edits))
