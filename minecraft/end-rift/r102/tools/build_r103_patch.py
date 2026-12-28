"""Rebuild the R103 increment on an exact, locally supplied R102 release. Never downloads dependencies.
JDK 25; pass ordered --classpath (server jar, client jar, Fabric libraries, SVC).
Does not change versions of companion mods or touch deployment/credentials/worlds."""
import argparse,copy,hashlib,json,os,shutil,subprocess,tempfile,zipfile
from pathlib import Path
base_sha="fd28859d5dc967cf6da25eeb195f50ef572e63d4a7a10997fa26a16d925ec282"
ap=argparse.ArgumentParser(description=__doc__)
ap.add_argument("--base",type=Path,required=True);ap.add_argument("--classpath",required=True,help="Path-separator-delimited Java 25 Minecraft/Fabric classpath in intended order (including client and server).")
ap.add_argument("--out",type=Path,required=True);ap.add_argument("--javac",default="javac");a=ap.parse_args()
root=Path(__file__).resolve().parents[1];b=a.base.resolve();out=a.out.resolve()
if b==out or out.exists():raise SystemExit("Use a NEW output file, distinct from the existing release.")
if hashlib.sha256(b.read_bytes()).hexdigest()!=base_sha:raise SystemExit("Wrong R102 checksum; never apply to a different baseline.")
sr=root/"src/me/copimine/fabric";cl=root/"client/me/copimine/client"
src=[*(sr/"brew"/(n+".java") for n in ("BrewLabModule","BrewGolemManager","BrewWork","BrewGraph","BrewWire","BrewContracts","BrewCheckpoint","StillFlow","StillCircuit","ModuleCasings","FactoryFittings","InlineTaps","FactoryHoppers","BranchSlots","BrewFlues","BrewAir")),sr/"packmixin/FactoryComparatorMixin.java",sr/"narcotics/NarcoticsModule.java",sr/"narcotics/ElixirTolerance.java",sr/"narcotics/ElixirQuality.java",*(cl/"brew"/(n+".java") for n in ("BrewSteamState","BrewLabClient","BrewAirView","FactorySkin","mixin/FactoryTerrainMixin","mixin/FactoryGaugeMixin","mixin/WorkshopAirFogMixin","mixin/BatchGradePostMixin","mixin/ElixirAvatarMixin")),*(cl/(n+".java") for n in ("EuphoriaTimbre","TripVisuals","TripVoicechatPlugin"))]
with tempfile.TemporaryDirectory() as work:
 d=Path(work);subprocess.run([a.javac,"--release","25","-encoding","UTF-8","-proc:none","-d",str(d),"-cp",str(b)+os.pathsep+a.classpath,*map(str,src)],check=True)
 new={p.relative_to(d).as_posix():p.read_bytes() for p in d.rglob("*.class")}
 for glue in ("textures/item/plant_products/*","models/item/plant_products/*","items/narcotic_*.json","post_effect/trip_*.json"):
  for fp in (root/"assets/copimine").glob(glue):new[fp.relative_to(root).as_posix()]=fp.read_bytes()
 for n in ("assets/copimine/post_effect/trip_sbp.json","assets/copimine/shaders/post/euphoria.fsh","assets/copimine/shaders/post/trip.fsh","assets/copimine/shaders/post/batch_profile.fsh","assets/copimine/textures/brew/graphite_flue.png","assets/copimine/textures/brew/graphite_seam.png"):new[n]=(root/n).read_bytes()
 new["copimine.brew-contract.mixins.json"]=(root/"assets/copimine.brew-contract.mixins.json").read_bytes()
 new["copimine.brew-worker.client.mixins.json"]=(root/"assets/copimine.brew-worker.client.mixins.json").read_bytes()
 temporary=d/"release.jar"
 with zipfile.ZipFile(b) as z,zipfile.ZipFile(temporary,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=7) as to:
  if any(n.startswith("META-INF/") and n.endswith((".RSA",".DSA",".SF")) for n in z.namelist()):raise SystemExit("Do not patch signed archives.")
  assert json.loads(z.read("fabric.mod.json"))["version"]=="0.15.2+26.4"
  assert set(json.loads(z.read("copimine.brew-worker.client.mixins.json"))["client"])<=set(json.loads(new["copimine.brew-worker.client.mixins.json"])["client"])
  for entry in z.infolist():
   n=entry.filename;contents=new.pop(n,None);to.writestr(copy.copy(entry),z.read(n) if contents is None else contents)
  for n,contents in sorted(new.items()):
   i=zipfile.ZipInfo(n,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;to.writestr(i,contents)
 with zipfile.ZipFile(temporary) as z:
  assert z.testzip() is None
 out.parent.mkdir(parents=True,exist_ok=True)
 with out.open("xb") as f,temporary.open("rb") as s:shutil.copyfileobj(s,f)
 print(out.name,out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest())
