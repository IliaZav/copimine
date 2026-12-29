import json,os,shutil,socket,subprocess,secrets,zipfile
from pathlib import Path
root=Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve()
mod=Path(os.environ["COPIMINE_R117_JAR"]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/"bin"
lab=root/"lab"
cp=[p for d in ("versions","libraries","api") for p in sorted((lab/d).rglob("*.jar"))]
qa=root/("polygon117-classes-"+secrets.token_hex(4));qa.mkdir()
with zipfile.ZipFile(mod) as z:(qa/"D16.jar").write_bytes(z.read("META-INF/jars/copimine-dungeon-workshop-d16.jar"))
nested=qa/"D16.jar"
classes=qa/"classes";classes.mkdir()
src=Path(__file__).parent/"PolygonCadenceTrial117.java"
classpath=os.pathsep.join(map(str,[nested,mod,*cp]))
subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-encoding","UTF-8","-cp",classpath,"-d",str(classes),str(src)],check=True)
(classes/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"polygon117_trial_fixture","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.PolygonCadenceTrial117"]}}),encoding="utf-8")
fixture=qa/"fixture.jar";subprocess.run([str(jdk/"jar.exe"),"cf",str(fixture),"-C",str(classes),"."],check=True)
trial=root/("polygon117-trial-"+secrets.token_hex(4));print("LAB",trial.name,flush=True)
(trial/"mods").mkdir(parents=True);(trial/"loopback-fixture.marker").touch()
config=trial/"config/copimine";config.mkdir(parents=True)
(config/"auth.properties").write_text("enabled=false\n")
shutil.copy(lab/"eula.txt",trial)
shutil.copy(root/"handoff104j-codex/config/copimine/alchemy.json",config/"alchemy.json")
shutil.copy(mod,trial/"mods/CopiMine.jar");shutil.copy(fixture,trial/"mods/test-only.jar")
subprocess.run([str(jdk/"java.exe"),"-cp",os.pathsep.join([str(classes),classpath]),"me.copimine.fabric.test.PolygonCadenceTrial117",str(config/"dungeon.layout")],check=True)
with socket.socket() as sock:sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
(trial/"server.properties").write_text("server-ip=127.0.0.1\nserver-port="+str(port)+"\nonline-mode=true\nlevel-name=polygon117-fixture\nlevel-type=minecraft:flat\nspawn-protection=0\nview-distance=5\nsimulation-distance=3\nallow-flight=true\n",encoding="utf-8")
(trial/"fixture.bin").write_bytes(bytes(32))
runtime=[p for d in ("versions","libraries") for p in sorted((lab/d).rglob("*.jar"))]
cmd=[str(jdk/"java.exe"),"-Dcopimine.test.dungeonProgression=true","-Dcopimine.test.dungeonProgression.mode=polygon-kills","-Dcopimine.play.path=fixture.bin","-XX:ActiveProcessorCount=4","-Xms256m","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")};env["COPIMINE_FEED_PORT"]="0"
with (trial/"polygon117.log").open("wb") as log:
    proc=subprocess.Popen(cmd,cwd=trial,env=env,stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.PIPE)
    try:rc=proc.wait(timeout=180)
    except subprocess.TimeoutExpired:proc.terminate();proc.wait(timeout=20);raise
log=(trial/"polygon117.log").read_text(encoding="utf-8",errors="replace")
for line in log.splitlines():
    if any(v in line for v in ("DUN_D16_POLYGON","D10_TEST_DENIAL","AssertionError","FAIL","MixinApplyError","VerifyError")):print(line)
assert rc==0 and "DUN_D16_POLYGON_CADENCE_PASS" in log



cmd=[arg.replace("mode=polygon-kills","mode=polygon-restore") for arg in cmd]
with (trial/"polygon117-restart.log").open("wb") as log:
    proc=subprocess.Popen(cmd,cwd=trial,env=env,stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.PIPE)
    rc=proc.wait(timeout=180)
log=(trial/"polygon117-restart.log").read_text(encoding="utf-8",errors="replace")
for line in log.splitlines():
    if any(v in line for v in ("DUN_D16_POLYGON_RESTORE","AssertionError","FAIL")):print(line)
assert rc==0 and "DUN_D16_POLYGON_RESTORE_PASS" in log
