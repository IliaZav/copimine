"""Build a test-only, hash-pinned review candidate. Fresh output only. No signing, uploading or installing."""
from pathlib import Path
import os,subprocess,sys,tempfile,hashlib,zipfile,json
import jet_model,wrist_model
src=Path(__file__).resolve().parent
base,lab,out=map(lambda x:Path(x).resolve(),sys.argv[1:4])
if out.exists() or out==base:raise ValueError("use a new candidate filename")
if hashlib.file_digest(open(base,"rb"),"sha256").hexdigest()!="986f2a47c0a16fe007d41aefacf3abca615534adb35f91026267361897d109e4":raise ValueError("not exact R121")
jdk=Path(os.environ["JAVA_HOME"])/"bin"
asm=[next((lab/"libraries"/"org"/"ow2"/"asm"/p/"9.10.1").glob("*.jar")) for p in ("asm","asm-tree")]
expected={"me/copimine/fabric/"+p+".class" for p in ("artifacts/Artifacts","event/RiftService","event/EventAdminCommands","narcotics/ElixirTolerance")}
expected|={"me/copimine/"+p+".class" for p in ("client/ControlDesk","client/admin/AdminHubScreen","client/AdminScreen","fabric/admin/AdminHubServer","fabric/RiftServer")}
expected|={"me/copimine/fabric/"+p+".class" for p in ("artifacts/Artifacts$ArtifactItem","artifacts/ShopPowers","economy/EconomyModule")}
expected.add('me/copimine/fabric/auth/AuthModule.class')
added={"me/copimine/client/ReviewCardRoute.class","me/copimine/fabric/artifacts/ScytheCombat.class","me/copimine/fabric/economy/ScytheBank.class","me/copimine/fabric/economy/ScytheBank$Outcome.class"}
expected|={"me/copimine/fabric/event/"+p+".class" for p in ("GuardianDirector","GuardianDirector$Cast","GuardianStrikes")}
added.add("me/copimine/fabric/event/EarlyCombat.class")
added.add("me/copimine/fabric/artifacts/SealClock.class")
added.update({"me/copimine/fabric/economy/ScytheEscrow.class","me/copimine/fabric/economy/ScytheEscrow$Claim.class","me/copimine/fabric/packmixin/EscrowStoreAccess.class"})
expected|={"me/copimine/"+p+".class" for p in ("fabric/event/SealSceneDirector","fabric/event/RoundStageHooks","client/SealSceneCameraClock","client/SealSceneRenderer$Entry","client/SealSceneGripRenderer$Entry","client/SealSceneCamera")}
expected.add("me/copimine/fabric/event/SealSceneLocks.class")
added.add("me/copimine/fabric/ScenePace.class")
expected.add("me/copimine/fabric/brew/BrewLabModule.class")
added.update({"me/copimine/fabric/brew/ProductLook.class","me/copimine/fabric/packmixin/ProductTooltipMixin.class"})
expected.update({"me/copimine/"+p+".class" for p in ("client/AbyssalSpecialRenderer","client/LivingGrip","client/ArenaSpectacle","fabric/event/RaidHands")})
added.update({"me/copimine/client/PresentationTime.class","me/copimine/fabric/event/PermittedThrows.class"})
expected.update({"me/copimine/fabric/event/"+p+".class" for p in ("FurnaceLease","ArenaPhaseBridge")})
added.update({"me/copimine/fabric/event/WallFall.class","me/copimine/fabric/event/WallFall$State.class"})
expected.update({"me/copimine/"+p+".class" for p in ("fabric/event/AbyssalSpecials","fabric/event/RiftEffects","client/Sovereign","client/SealVictoryRenderer","client/SealArenaRevealRenderer")})
added.update({"me/copimine/client/SceneFraming.class","me/copimine/fabric/packmixin/OptionalMinimap.class"})
expected.update({"me/copimine/fabric/event/CalderaDuel.class","me/copimine/fabric/event/ForgeChains.class"})
assets={"data/copimine/damage_type/scythe_drain.json":b'{"message_id":"player","exhaustion":0,"scaling":"never"}',
        "data/minecraft/tags/damage_type/bypasses_cooldown.json":b'{"replace":false,"values":["copimine:scythe_drain"]}'}
with tempfile.TemporaryDirectory() as tmpname:
 tmp=Path(tmpname);c=tmp/"out";cp=os.pathsep.join(map(str,asm))
 subprocess.run([str(jdk/"javac.exe"),"--release","25","-encoding","UTF-8","-cp",cp,"-d",str(tmp),*[str(src/f) for f in ("ReviewBind.java","NavigationBind.java","ArtifactBind.java","BossReviewBind.java","SceneReviewBind.java","BrewReviewBind.java","VisualReviewBind.java","WallReviewBind.java","SceneProofBind.java","LoginPresentationBind.java","ReferenceBind.java")]],check=True)
 subprocess.run([str(jdk/"java.exe"),"-cp",str(tmp)+os.pathsep+cp,"ReviewBind",str(base),str(c)],check=True)
 clientjar=Path(os.environ["COPIMINE_CLIENT_API"])
 deps=[p for d in ("versions","libraries","api") for p in (lab/d).rglob("*.jar")]
 subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-encoding","UTF-8","-cp",os.pathsep.join(map(str,[c,base,clientjar,*deps])),"-d",str(c),*[str(src/f) for f in ("ReviewCardRoute.java","ScytheBank.java","ScytheEscrow.java","EscrowStoreAccess.java","ScytheCombat.java","SealClock.java","EarlyCombat.java","ScenePace.java","ProductLook.java","ProductTooltipMixin.java","PresentationTime.java","PermittedThrows.java","WallFall.java","SceneFraming.java","OptionalMinimap.java")]],check=True)
 changed={p.relative_to(c).as_posix():p.read_bytes() for p in c.rglob("*.class")}
 assert changed.keys()==expected|added
 changed.update(assets);added.update(assets)
 with zipfile.ZipFile(base) as orig:
  name=jet_model.MODEL;changed[name]=jet_model.model(orig.read(name));expected.add(name)
  name=wrist_model.MODEL;changed[name]=wrist_model.model(orig.read(name));expected.add(name)
  name="copimine.brew-contract.mixins.json";cfg=json.loads(orig.read(name));assert cfg["package"]=="me.copimine.fabric.packmixin" and "ProductTooltipMixin" not in cfg["mixins"];cfg["mixins"].extend(["ProductTooltipMixin","EscrowStoreAccess"]);cfg.setdefault("client",[]).append("OptionalMinimap");changed[name]=(json.dumps(cfg,indent=2)+"\n").encode();expected.add(name)
 part=out.with_suffix(".partial")
 with zipfile.ZipFile(base) as a, zipfile.ZipFile(part,"x") as b:
  for i in a.infolist(): b.writestr(i,changed.get(i.filename) if i.filename in changed else a.read(i))
  for path in sorted(added):
   assert path not in a.namelist()
   info=zipfile.ZipInfo(path,(2026,12,30,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;b.writestr(info,changed[path])
 with zipfile.ZipFile(base) as a,zipfile.ZipFile(part) as b:
  assert b.testzip() is None and b.namelist()==a.namelist()+sorted(added)
  assert {n for n in a.namelist() if a.read(n)!=b.read(n)}==expected
 part.rename(out)
print("Standalone QA candidate, not deployed.",hashlib.file_digest(open(out,"rb"),"sha256").hexdigest())
