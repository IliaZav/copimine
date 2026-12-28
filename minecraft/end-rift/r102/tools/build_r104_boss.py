"""Rebuild the R104 boss increment on an exact, locally supplied R103.1 release. Never downloads dependencies.
JDK 25; pass ordered --classpath (server jar, client jar, Fabric libraries, SVC).
Does not change versions of companion mods or touch deployment/credentials/worlds."""
import argparse,copy,hashlib,json,os,shutil,subprocess,tempfile,zipfile
from pathlib import Path
base_sha="bbb7d763b07eaf4cb82e46d5dd20d1a03dd402cea7f98aa0c796ae8cfb2235f0"
ap=argparse.ArgumentParser(description=__doc__)
ap.add_argument("--base",type=Path,required=True);ap.add_argument("--classpath",required=True,help="Path-separator-delimited Java 25 Minecraft/Fabric classpath in intended order (including client and server).")
ap.add_argument("--out",type=Path,required=True);ap.add_argument("--javac",default="javac");a=ap.parse_args()
root=Path(__file__).resolve().parents[1];b=a.base.resolve();out=a.out.resolve()
if b==out or out.exists():raise SystemExit("Use a NEW output file, distinct from the existing release.")
if hashlib.sha256(b.read_bytes()).hexdigest()!=base_sha:raise SystemExit("Wrong frozen R103.1 checksum; never apply to a different baseline.")
src=[root/"client"/(n+".java") for n in ("AstralVault","GuardianRegalia","ArenaSpectacle","Sovereign","Meridian","InfernalCourt","FinaleCoda","RiftVisuals")]
src.extend([root/"src/me/copimine/fabric/event/ArenaResonance.java",root/"src/me/copimine/fabric/event/VaultSector.java",root/"src/me/copimine/fabric/event/PracticeRestoreSafety.java",root/"src/me/copimine/fabric/event/SignedCreeperImpact.java",root/"src/me/copimine/fabric/mixin/r104/SignedCreeperBlastMixin.java",root/"client/SealShotFraming.java"])
with tempfile.TemporaryDirectory() as work:
 d=Path(work);classes=d/"classes";tools=d/"build-tools";classes.mkdir();tools.mkdir()
 jpath=Path(a.javac);java=str(jpath.with_name("java")) if jpath.parent!=Path(".") else "java"
 subprocess.run([a.javac,"--release","25","-encoding","UTF-8","-proc:none","-d",str(classes),"-cp",str(b)+os.pathsep+a.classpath,*map(str,src)],check=True)
 subprocess.run([a.javac,"--release","25","-encoding","UTF-8","-proc:none","-d",str(tools),"-cp",a.classpath,str(root/"tools/BindPracticeRestore.java"),str(root/"tools/BindSealShot.java"),str(root/"tools/BindSealSampling.java")],check=True)
 new={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob("*.class")}
 bridge="me/copimine/fabric/event/ArenaPhaseBridge.class"
 with zipfile.ZipFile(b) as prior: original=prior.read(bridge)
 if hashlib.sha256(original).hexdigest()!="c6bcb72dbc5b23010ee9e54b430d4d26d6acadd42f03ccd53f3d5ebf9dcce0ec":raise SystemExit("Unexpected signed bridge implementation.")
 (d/"prior.class").write_bytes(original)
 subprocess.run([java,"-cp",str(tools)+os.pathsep+a.classpath,"BindPracticeRestore",str(d/"prior.class"),str(d/"bridge.class")],check=True)
 new[bridge]=(d/"bridge.class").read_bytes()
 director="me/copimine/client/Procession.class"
 with zipfile.ZipFile(b) as prior: director_bytes=prior.read(director);metadata=json.loads(prior.read("fabric.mod.json"))
 if hashlib.sha256(director_bytes).hexdigest()!="79f6b66bf2ef53bace7fafd5375bb04dcfdecbf9d0970949066ffcac11780ba1":raise SystemExit("Unexpected scene director")
 (d/"priorDirector.class").write_bytes(director_bytes)
 subprocess.run([java,"-cp",str(tools)+os.pathsep+a.classpath,"BindSealShot",str(d/"priorDirector.class"),str(d/"director.class")],check=True)
 new[director]=(d/"director.class").read_bytes()
 clock_file="me/copimine/client/SealSceneCameraClock.class"
 with zipfile.ZipFile(b) as prior: clock_bytes=prior.read(clock_file)
 if hashlib.sha256(clock_bytes).hexdigest()!="dd60fb37a68ef5ce3ba61f39531197afb13b907ea0048bd346341476a0ff92ac":raise SystemExit("Unexpected scene clock")
 (d/"priorClock.class").write_bytes(clock_bytes)
 subprocess.run([java,"-cp",str(tools)+os.pathsep+a.classpath,"BindSealSampling",str(d/"priorClock.class"),str(d/"clock.class")],check=True)
 new[clock_file]=(d/"clock.class").read_bytes()
 cfg="copimine.r104.signed-explosion.mixins.json"
 assert cfg not in metadata["mixins"]
 metadata["mixins"].append(cfg)
 new["fabric.mod.json"]=(json.dumps(metadata,ensure_ascii=False,indent=2)+"\n").encode()
 new[cfg]=(json.dumps({"required":True,"package":"me.copimine.fabric.mixin.r104","compatibilityLevel":"JAVA_25","mixins":["SignedCreeperBlastMixin"],"injectors":{"defaultRequire":1}},separators=(",",":"))+"\n").encode()
 temporary=d/"release.jar"
 with zipfile.ZipFile(b) as z,zipfile.ZipFile(temporary,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=7) as to:
  if any(n.startswith("META-INF/") and n.endswith((".RSA",".DSA",".SF")) for n in z.namelist()):raise SystemExit("Do not patch signed archives.")
  assert json.loads(z.read("fabric.mod.json"))["version"]=="0.15.2+26.4"
  for entry in z.infolist():
   n=entry.filename;contents=new.pop(n,None);to.writestr(copy.copy(entry),z.read(n) if contents is None else contents)
  for n,contents in sorted(new.items()):
   i=zipfile.ZipInfo(n,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;to.writestr(i,contents)
 with zipfile.ZipFile(temporary) as z:
  assert z.testzip() is None
 out.parent.mkdir(parents=True,exist_ok=True)
 with out.open("xb") as f,temporary.open("rb") as s:shutil.copyfileobj(s,f)
 print(out.name,out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest())
