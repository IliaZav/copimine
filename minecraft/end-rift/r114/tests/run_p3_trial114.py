"""Run headless Fabric 26.4 Phase III Native Trial (II->III cinematic 720t, chains, plates, lava jets, meteors, forge) on CopiMine-R114-26.4.jar."""
import json, os, shutil, socket, subprocess, secrets, sqlite3
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = root / "CopiMine-R114-26.4.jar"
assert mod.is_file()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / "p3-auth114-qa-classes"
if qa.exists():
    shutil.rmtree(qa)
shutil.copytree("full-classes", qa)

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [qa, mod, *cp])),
     "-d", str(qa),
     "r114/tests/NativePhaseThreeR114Trial.java", "r109/tests/FixturePeer.java"],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "phase_three_r114_trial",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.event.NativePhaseThreeR114Trial"]},
    }),
    encoding="utf-8",
)
trial_jar = root / "p3-auth114-only.jar"
subprocess.run([JAR, "cf", str(trial_jar), "-C", str(qa), "."], check=True)

trial = root / "p3-auth114-srv"
if trial.exists():
    assert not trial.is_symlink() and trial.resolve().parent == root and (trial / "loopback-fixture.marker").is_file()
    shutil.rmtree(trial)
(trial / "mods").mkdir(parents=True)
(trial / "loopback-fixture.marker").touch()
(trial / "config/copimine").mkdir(parents=True)
(trial/"fixture.bin").write_bytes(secrets.token_bytes(32))
with sqlite3.connect(trial/"auth-fixture.db") as db:
    db.execute("create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)")
(trial / "config/copimine/auth.properties").write_text("enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n")
shutil.copy("lab/eula.txt", trial)
shutil.copy(os.getenv("BREW_TEST_CATALOG", "handoff104j-codex/config/copimine/alchemy.json"), trial / "config/copimine/alchemy.json")
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(trial_jar, trial / "mods/p3-trial.jar")

with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
(trial / "server.properties").write_text(props)

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-Dcopimine.ac.testMode=true", "-Dcopimine.play.path=fixture.bin", "-XX:ActiveProcessorCount=4", "-Xms400m", "-Xmx2000m",
    "-Djava.net.preferIPv4Stack=true",
    "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
    "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
    "-Dminecraft.api.discovery.host=http://127.0.0.1:9",
    "-Dcopimine.test.wave2=true", "-Dcopimine.test.wave2.members=3",
    "-Dcopimine.qa.furnaceHeat=true",
    "-Dfabric.gameJarPath=" + str(next((root / "lab/versions").rglob("*.jar"))),
    "-cp", os.pathsep.join(map(str, run_cp)),
    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui",
]
env = {k: v for k, v in os.environ.items() if not k.startswith("COPIMINE_")}
env["CM_TEST_PASSWORD"]=secrets.token_urlsafe(16)
env["JAVA_HOME"] = str(JDK25_BIN.parent)
env["PATH"] = f"{JDK25_BIN}{os.pathsep}{env.get('PATH', '')}"
env["COPIMINE_FEED_PORT"] = "0"

log_path = trial / "p3-r114.log"
with log_path.open("wb") as log:
    p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    try: rc = p.wait(timeout=300)
    except subprocess.TimeoutExpired:
        p.terminate();p.wait(timeout=20);raise

text = log_path.read_text(encoding="utf-8", errors="replace")
for line in text.splitlines():
    if any(k in line for k in ("BOSS_III_NATIVE", "KILN_WALL_RESTORE", "KILN_WHIP_HIT", "KILN_PLATE_IMPACT", "CALDERA_", "VerifyError", "AssertionError", "FAIL")):
        print(line)
print(f"EXIT={rc}")
success="BOSS_III_NATIVE PASS"
if rc != 0 or success not in text:
    print("\n--- TAIL ---")
    print("\n".join(text.splitlines()[-40:]))
    raise SystemExit(1)
