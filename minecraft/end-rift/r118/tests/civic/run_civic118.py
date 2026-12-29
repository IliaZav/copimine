"""Native election roles, real tribune and signed loopback peers; isolated fresh world only."""
import os,sys,json,shutil,socket,subprocess,secrets,sqlite3
from pathlib import Path
src=Path(__file__).resolve().parents[3]; root=Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve()
mod=Path(os.environ["COPIMINE_R115_JAR"]).resolve(); jdk=Path(os.environ["JAVA_HOME"])/"bin"
lab=root/"lab"; trial=root/("civic118-"+secrets.token_hex(4));trial.mkdir();print("LAB",trial.name,flush=True)
cp=[p for d in ("versions","libraries","api") for p in sorted((lab/d).rglob("*.jar"))]
classes=trial/"classes";classes.mkdir()
subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-encoding","UTF-8","-cp",os.pathsep.join(map(str,[mod,*cp])),"-d",str(classes),str(Path(__file__).with_name("CivicTrial118.java")),str(src/"r109/tests/FixturePeer.java")],check=True)
(classes/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"civic118_fixture","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.election.CivicTrial118"]}}),encoding="utf-8")
(trial/"mods").mkdir(); (trial/"loopback-fixture.marker").touch()
subprocess.run([str(jdk/"jar.exe"),"cf",str(trial/"mods/election-qa.jar"),"-C",str(classes),"."],check=True)
shutil.copy(mod,trial/"mods/CopiMine.jar");shutil.copy(lab/"eula.txt",trial)
config=trial/"config/copimine";config.mkdir(parents=True)
with sqlite3.connect(trial/"auth-fixture.db") as db:
    db.execute("create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)")
(config/"auth.properties").write_text("enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n")
shutil.copy(root/"handoff104j-codex/config/copimine/alchemy.json",config/"alchemy.json")
with socket.socket() as sock:sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
props=next((root/"source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port",str(port))
assert "server-ip=127.0.0.1" in props
(trial/"server.properties").write_text(props);(trial/"fixture.bin").write_bytes(secrets.token_bytes(32))
runtime=[p for d in ("versions","libraries") for p in sorted((lab/d).rglob("*.jar"))]
cmd=[str(jdk/"java.exe"),"-Dcopimine.ac.testMode=true","-Dcopimine.play.path=fixture.bin","-XX:ActiveProcessorCount=4","-Xms256m","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")}; env["COPIMINE_FEED_PORT"]="0";env["CM_TEST_PASSWORD"]=secrets.token_urlsafe(16)
for boot in (1,2):
    env["CIVIC_BOOT"]=str(boot);path=trial/f"boot{boot}.log"
    with path.open("wb") as fp:
        p=subprocess.Popen(cmd,cwd=trial,env=env,stdout=fp,stderr=subprocess.STDOUT,stdin=subprocess.PIPE)
        try: rc=p.wait(timeout=200)
        except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=20);raise
    txt=path.read_text(encoding="utf-8",errors="replace")
    for line in txt.splitlines():
        if env["CM_TEST_PASSWORD"] not in line and ("CIVIC118_" in line or "AssertionError" in line):print(line)
    assert rc==0 and "CIVIC118_FAIL" not in txt
    assert ("CIVIC118_CROWN PASS" if boot==1 else "CIVIC118_COLD PASS") in txt
