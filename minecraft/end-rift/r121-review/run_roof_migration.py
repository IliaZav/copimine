"""Migrate a fresh private fixture, cold reverse on a second physical copy, exact readback. Never targets an existing directory."""
from pathlib import Path
import os,sys,subprocess,shutil,tempfile,zipfile,secrets,json
src=Path(__file__).parent;q=Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve();lab=q/"lab";jdk=Path(os.environ["JAVA_HOME"])/"bin"
plan=Path(sys.argv[1]).resolve();original=Path(os.environ["COPIMINE_EVENT_FIXTURE_SOURCE"]).resolve()/"live105B/CopiMine"
target=q/("roof-world-"+secrets.token_hex(4));target.mkdir();print("LAB",target,flush=True)
shutil.copytree(original, target/"CopiMine");(target/"mods").mkdir()
with zipfile.ZipFile(os.environ["COPIMINE_R115_JAR"]) as z:
 api=next(n for n in z.namelist() if n.startswith("META-INF/jars/fabric-api-") and n.endswith(".jar"))
 (target/"mods/fabric-api.jar").write_bytes(z.read(api))
runtime=[p for d in ("versions","libraries") for p in (lab/d).rglob("*.jar")]
deps=[*runtime,*(lab/"api").rglob("*.jar")]
with tempfile.TemporaryDirectory() as t:
 classes=Path(t)/"classes";classes.mkdir()
 subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-cp",os.pathsep.join(map(str,deps)),"-d",str(classes),str(src/"RoofSnapshotTrial.java")],check=True)
 (classes/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"roof_snapshot_lab","version":"1","environment":"server","entrypoints":{"server":["qa.copimine.roof.RoofSnapshotTrial"]}}))
 subprocess.run([str(jdk/"jar.exe"),"cf",str(target/"mods/roof-test-only.jar"),"-C",str(classes),"."],check=True)
for f in ("roof-cas.tsv","preserve.tsv"):shutil.copy2(plan/f,target/f)
shutil.copy2(lab/"eula.txt",target/"eula.txt")
(target/"roof-lab.marker").write_bytes(b"isolated-copy\n")
(target/"server.properties").write_text("level-name=CopiMine\nserver-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nenforce-secure-profile=true\nwhite-list=true\nspawn-monsters=false\nspawn-animals=false\nsimulation-distance=3\nview-distance=3\n")
def boot(path,direction):
 cmd=[str(jdk/"java.exe"),"-Dqa.roof.direction="+direction,"-XX:ActiveProcessorCount=3","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
 env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")}
 with (path/(direction+".log")).open("wb") as log:subprocess.run(cmd,cwd=path,env=env,stdout=log,stderr=subprocess.STDOUT,timeout=140,check=True)
 text=(path/(direction+".log")).read_text(encoding="utf-8",errors="replace")
 print("\n".join(l for l in text.splitlines() if "R121_ROOF_SNAPSHOT" in l));assert "R121_ROOF_SNAPSHOT_PASS" in text
boot(target,"forward")
reverse=q/("roof-rollback-"+secrets.token_hex(4));shutil.copytree(target,reverse);boot(reverse,"reverse")
print("Standalone pristine/modified/rollback worlds retained; neither prod nor the running review server was touched.",flush=True)
