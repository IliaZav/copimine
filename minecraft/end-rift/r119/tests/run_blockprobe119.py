"""Test exact integrated R119 native block mapping in disposable original Grim/Fabric server."""
import os,sys,json,shutil,socket,subprocess,secrets,sqlite3
from pathlib import Path
src=Path(__file__).resolve().parents[1];root=Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve()
mod=Path(os.environ["COPIMINE_R115_JAR"]).resolve(); jdk=Path(os.environ["JAVA_HOME"])/"bin"
lab=root/"lab"; trial=root/("block119-"+secrets.token_hex(4));trial.mkdir();print("LAB",trial.name,flush=True)
pe=sorted((root.parent/"qa115-prod-mods").glob("inspect-packetevents-api*"))[0]
gr=sorted((root.parent/"qa115-prod-mods").glob("inspect-common*"))[0]
cp=[p for d in ("versions","libraries","api") for p in sorted((lab/d).rglob("*.jar"))]
classes=trial/"classes";classes.mkdir()
subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-encoding","UTF-8","-cp",os.pathsep.join(map(str,[mod,pe,gr,*sorted((root.parent/"qa115-prod-mods").glob("inspect-adventure-key*")),*cp])),"-d",str(classes),str(Path(__file__).with_name("BlockProbe119.java"))],check=True)
(classes/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"block119_fixture","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.anticheat.BlockProbe119"]}}),encoding="utf-8")
(trial/"mods").mkdir(); (trial/"loopback-fixture.marker").touch()
subprocess.run([str(jdk/"jar.exe"),"cf",str(trial/"mods/block-qa.jar"),"-C",str(classes),"."],check=True)
shutil.copy(mod,trial/"mods/CopiMine.jar");shutil.copy(lab/"eula.txt",trial)
shutil.copy(root.parent/"qa115-prod-mods/grimac-fabric-2.3.75-eb5671f.jar",trial/"mods")
shutil.copy(root.parent/"qa115-prod-mods/copimine-sqlite-jdbc.jar",trial/"mods")
config=trial/"config/copimine";config.mkdir(parents=True)
(config/"auth.properties").write_text("enabled=false\n")
shutil.copy(root/"handoff104j-codex/config/copimine/alchemy.json",config/"alchemy.json")
with socket.socket() as sock:sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
props=next((root/"source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port",str(port))
assert "server-ip=127.0.0.1" in props
(trial/"server.properties").write_text(props);(trial/"fixture.bin").write_bytes(secrets.token_bytes(32))
runtime=[p for d in ("versions","libraries") for p in sorted((lab/d).rglob("*.jar"))]
cmd=[str(jdk/"java.exe"),"-Dcopimine.ac.testMode=true","-Dcopimine.play.path=fixture.bin","-XX:ActiveProcessorCount=4","-Xms256m","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")}; env["COPIMINE_FEED_PORT"]="0"
path=trial/"probe.log"
with path.open("wb") as fp:
    p=subprocess.Popen(cmd,cwd=trial,env=env,stdout=fp,stderr=subprocess.STDOUT,stdin=subprocess.PIPE)
    try: rc=p.wait(timeout=200)
    except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=20);raise
txt=path.read_text(encoding="utf-8",errors="replace")
for line in txt.splitlines():
    if "R119_" in line or "AssertionError" in line or "IllegalStateException" in line or "NoSuchField" in line:print(line)
assert rc==0 and "R119_BLOCK_PROBE PASS" in txt and "R119_BLOCK_PROBE_FAIL" not in txt
