"""Run headless Fabric 26.4 dedicated server trial for CopiMine R112 Phase IV Grand Overhaul."""
import json, os, secrets, shutil, socket, sqlite3, subprocess
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve()
source = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = Path(os.environ["COPIMINE_R115_JAR"]).resolve()
assert mod.is_file()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / ("p4-r120-classes-"+secrets.token_hex(4))
assert not qa.exists()
qa.mkdir(parents=True)

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, *cp])),
     "-d", str(qa),
     str(source/"r114/tests/PhaseFourR114Trial.java"), str(source/"r109/tests/FixturePeer.java")],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "phase_four_r112_trial",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.event.PhaseFourR114Trial"]},
    }),
    encoding="utf-8",
)
trial_jar = root / (qa.name+".jar")
subprocess.run([JAR, "cf", str(trial_jar), "-C", str(qa), "."], check=True)

trial = root / ("p4-r120-server-"+secrets.token_hex(4))
assert not trial.exists()
(trial / "mods").mkdir(parents=True)
(trial / "loopback-fixture.marker").touch()
(trial / "config/copimine").mkdir(parents=True)
with sqlite3.connect(trial / "auth-fixture.db") as db:
    db.execute("create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)")
(trial / "config/copimine/auth.properties").write_text(
    "enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n", encoding="ascii"
)

shutil.copy("lab/eula.txt", trial)
shutil.copy(os.getenv("BREW_TEST_CATALOG", "handoff104j-codex/config/copimine/alchemy.json"), trial / "config/copimine/alchemy.json")
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(trial_jar, trial / "mods/p4-trial.jar")

def reserve(s):
    for _ in range(64):
        try:
            s.bind(("127.0.0.1", 32000 + secrets.randbelow(12000)))
            return s.getsockname()[1]
        except OSError:
            continue
    raise RuntimeError("No free loopback ports")

with socket.socket() as s, socket.socket() as s2:
    port = reserve(s)
    bridge_port = reserve(s2)

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
(trial / "server.properties").write_text(props)

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-Dcopimine.ac.testMode=true", "-Dcopimine.test.iv=true", "-Dcopimine.play.path=fixture.bin", "-XX:ActiveProcessorCount=4",
    "-Xms256m", "-Xmx1200m", "-Djava.net.preferIPv4Stack=true",
    "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
    "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
    "-Dminecraft.api.discovery.host=http://127.0.0.1:9",
    "-Dfabric.gameJarPath=" + str(next((root / "lab/versions").rglob("*.jar"))),
    "-cp", os.pathsep.join(map(str, run_cp)),
    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui",
]

env = {k: v for k, v in os.environ.items() if not k.startswith("COPIMINE_")}
env["CM_TEST_PASSWORD"] = secrets.token_urlsafe(16)
env["JAVA_HOME"] = str(JDK25_BIN.parent)
env["PATH"] = f"{JDK25_BIN}{os.pathsep}{env.get('PATH', '')}"
env["COPIMINE_FEED_PORT"] = "0"
env["COPIMINE_SITE_BRIDGE_TOKEN"] = secrets.token_urlsafe(36)
env["COPIMINE_AC_APPEAL_PORT"] = str(bridge_port)

(trial / "fixture.bin").write_bytes(secrets.token_bytes(32))
log_path = trial / "p4-r112.log"
with log_path.open("wb") as log:
    p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    try:
        rc = p.wait(timeout=220)
    except subprocess.TimeoutExpired:
        p.terminate()
        p.wait(timeout=20)
        raise

text = log_path.read_text(encoding="utf-8", errors="replace")
for line in text.splitlines():
    if env["CM_TEST_PASSWORD"] not in line and any(k in line for k in ("P4_R112_", "PHASE_FOUR_R112_", "R106_CROSS", "R106_IMPLOSION", "R112_STORM", "R112_ENRAGE", "VerifyError", "AssertionError")):
        print(line)
print(f"EXIT={rc}")
if rc != 0 or "PHASE_FOUR_R112_TRIAL PASS" not in text:
    print("\n--- TAIL ---")
    print("\n".join(l for l in text.splitlines()[-40:] if env["CM_TEST_PASSWORD"] not in l))
    raise SystemExit(1)
