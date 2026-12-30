from pathlib import Path
import tempfile,subprocess,sys,os,zipfile,shutil,json,secrets
root,plan,mod=map(lambda p:Path(p).resolve(strict=True),sys.argv[1:4]);src=Path(__file__).parent.resolve();lab=root/"lab";j=Path(os.environ["JAVA_HOME"])/"bin"
world=Path("D:/Desktop/Copimine/event-2612/live105B/CopiMine").resolve(strict=True)
trial=root/("arena41-snapshot-"+secrets.token_hex(4));trial.mkdir();print("LAB",trial,flush=True)
shutil.copytree(world,trial/"CopiMine");(trial/"mods").mkdir()
# Actual production snapshot is read-only. Substitute only four known region files into isolated copy,
# not playerdata or event state. Existing clean level metadata is used by the local native loader.
if os.getenv("REVIEW_CAS_REGION_SOURCE"):
 source=Path(os.environ["REVIEW_CAS_REGION_SOURCE"]).resolve(strict=True)
 assert (source/"SNAPSHOT-PROOF.json").is_file()
 rel=Path("CopiMine/dimensions/minecraft/overworld/region")
 for n in ("r.3.3.mca","r.3.4.mca","r.4.3.mca","r.4.4.mca"):
  a=source/rel/n;b=trial/rel/n;assert a.is_file() and b.is_file();shutil.copy2(a,b)
 print("PROD_SNAPSHOT_REGIONS_ON_CLONE",source,flush=True)

shutil.copy(mod,trial/"mods/CopiMine.jar")
runtime=[p for d in ("versions","libraries") for p in (lab/d).rglob("*.jar")]
deps=[*runtime,*(lab/"api").rglob("*.jar")]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);out=t/"classes";out.mkdir()
 subprocess.run([j/"javac.exe","--release","25","-proc:none","-cp",os.pathsep.join(map(str,[mod,*deps])),"-d",out,src/"Arena41Survey.java"],check=True)
 (out/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"arena41_survey_lab","version":"1","environment":"server","entrypoints":{"server":["me.copimine.fabric.event.Arena41Survey"]}}))
 subprocess.run([j/"jar.exe","cf",trial/"mods/LAB-ONLY-arena41-survey.jar","-C",out,"."],check=True)
shutil.copy(plan/"cells.tsv",trial/"arena-cells.tsv");shutil.copy(plan/"after/compact-arena/shell.tsv",trial/"arena-shell.tsv")
shutil.copy("D:/Desktop/Copimine/event-2612/live105FinalR6/config/copimine/phase-three-furnace/furnace-preserve.tsv",trial/"old-furnace-keep.tsv")
shutil.copy(lab/"eula.txt",trial/"eula.txt");(trial/"arena-41-lab.marker").write_bytes(b"isolated-copy\n")
(trial/"server.properties").write_text("level-name=CopiMine\nserver-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nenforce-secure-profile=true\nwhite-list=true\nspawn-monsters=false\nspawn-animals=false\nsimulation-distance=3\nview-distance=3\n")
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")};env["COPIMINE_FEED_PORT"]="0";env["COPIMINE_SITE_BRIDGE_PORT"]="0"
def boot(directory,rev=False):
 cmd=[j/"java.exe","-Dqa.arena41.reverse="+str(rev).lower(),"-XX:ActiveProcessorCount=3","-Xmx2000m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
 with (directory/("reverse.log" if rev else "forward.log")).open("wb") as l:subprocess.run(cmd,cwd=directory,env=env,stdout=l,stderr=subprocess.STDOUT,timeout=170,check=True)
 print((directory/("reverse.ok" if rev else "forward.ok")).read_text(),flush=True)
boot(trial)
rev=root/(trial.name+"-rollback");shutil.copytree(trial,rev);boot(rev,True)
print("SNAPSHOT_READY",trial)
