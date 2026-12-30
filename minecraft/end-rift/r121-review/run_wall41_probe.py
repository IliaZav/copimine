from pathlib import Path
import tempfile,subprocess,sys,os,zipfile,shutil,json,secrets
root,plan,mod,snapshot=map(lambda p:Path(p).resolve(strict=True),sys.argv[1:5]);src=Path(__file__).parent.resolve();lab=root/"lab";j=Path(os.environ["JAVA_HOME"])/"bin"
trial=root/("wall41-probe-"+secrets.token_hex(4));trial.mkdir();print("LAB",trial,flush=True)
shutil.copytree(snapshot/"CopiMine",trial/"CopiMine");(trial/"mods").mkdir();shutil.copy(mod,trial/"mods/CopiMine.jar");shutil.copytree(plan/"after/event-surfaces",trial/"surface")
runtime=[p for d in ("versions","libraries") for p in (lab/d).rglob("*.jar")];deps=[*runtime,*(lab/"api").rglob("*.jar")]
with tempfile.TemporaryDirectory() as nam:
 t=Path(nam);out=t/"classes";out.mkdir()
 subprocess.run([j/"javac.exe","--release","25","-proc:none","-cp",os.pathsep.join(map(str,[mod,*deps])),"-d",out,src/"WallThrow41Probe.java"],check=True)
 (out/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"wall41_probe_lab","version":"1","environment":"server","entrypoints":{"server":["me.copimine.fabric.event.WallThrow41Probe"]}}))
 subprocess.run([j/"jar.exe","cf",trial/"mods/LAB-ONLY-wall41-probe.jar","-C",out,"."],check=True)
shutil.copy(lab/"eula.txt",trial/"eula.txt");(trial/"wall41-probe.marker").touch()
(trial/"server.properties").write_text("level-name=CopiMine\nserver-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nenforce-secure-profile=true\nwhite-list=true\nspawn-monsters=false\nspawn-animals=false\nsimulation-distance=3\nview-distance=3\n")
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")};env["COPIMINE_FEED_PORT"]="0";env["COPIMINE_SITE_BRIDGE_PORT"]="0"
cmd=[j/"java.exe","-XX:ActiveProcessorCount=2","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
with (trial/"play.log").open("wb") as l:subprocess.run(cmd,cwd=trial,env=env,stdout=l,stderr=subprocess.STDOUT,timeout=140,check=True)
for line in (trial/"play.log").read_text(encoding="utf8",errors="replace").splitlines():
 if "WALL41_PROBE" in line:print(line)
