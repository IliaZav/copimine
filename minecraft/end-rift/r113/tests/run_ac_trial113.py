import json, os, shutil, socket, subprocess
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = root / "CopiMine-R113-26.4.jar"
assert mod.is_file(), f"Missing {mod}"

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / "ac113-qa-classes"
if qa.exists():
    shutil.rmtree(qa)
qa.mkdir(parents=True)

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, *cp])),
     "-d", str(qa),
     "r113/tests/AntiCheatTrial113.java"],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "ac113_trial_fixture",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.anticheat.AntiCheatTrial113"]},
    }),
    encoding="utf-8",
)
trial_jar = root / "ac113-only.jar"
subprocess.run([JAR, "cf", str(trial_jar), "-C", str(qa), "."], check=True)

trial = root / "ac113Final"
if trial.exists():
    assert not trial.is_symlink() and trial.resolve().parent == root and (trial / "loopback-fixture.marker").is_file()
    shutil.rmtree(trial)
(trial / "mods").mkdir(parents=True)
(trial / "loopback-fixture.marker").touch()
(trial / "config/copimine").mkdir(parents=True)
(trial / "config/copimine/auth.properties").write_text("enabled=false\n")
shutil.copy("lab/eula.txt", trial)
shutil.copy(os.getenv("BREW_TEST_CATALOG", "handoff104j-codex/config/copimine/alchemy.json"), trial / "config/copimine/alchemy.json")
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(trial_jar, trial / "mods/ac113-only.jar")

with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
assert "server-ip=127.0.0.1" in props
(trial / "server.properties").write_text(props)

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-Dcopimine.ac.testMode=true", "-Dcopimine.ac.attestTimeoutTicks=40", "-Dcopimine.play.path=fixture.bin",
    "-XX:ActiveProcessorCount=4", "-Xms256m", "-Xmx1400m",
    "-Djava.net.preferIPv4Stack=true",
    "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
    "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
    "-Dminecraft.api.discovery.host=http://127.0.0.1:9",
    "-Dfabric.gameJarPath=" + str(next((root / "lab/versions").rglob("*.jar"))),
    "-cp", os.pathsep.join(map(str, run_cp)),
    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui",
]

env = {k: v for k, v in os.environ.items() if not k.startswith("COPIMINE_")}
env["JAVA_HOME"] = str(JDK25_BIN.parent)
env["PATH"] = f"{JDK25_BIN}{os.pathsep}{env.get('PATH', '')}"
env["COPIMINE_FEED_PORT"] = "0"
env["COPIMINE_VERIFIED_OWNERS"] = "c88df564-4edb-3c73-89cc-842f480e454d=SudoKillDash9,39b7b919-c93e-310f-ae41-177d9536d862=Alvarez_227"
env["COPIMINE_BRIDGE_PRINCIPALS"] = "owner_sudo:c88df564-4edb-3c73-89cc-842f480e454d:owner,owner_alv:39b7b919-c93e-310f-ae41-177d9536d862:owner"

(trial / "fixture.bin").write_bytes(bytes(32))
log_path = trial / "ac113.log"
with log_path.open("wb") as log:
    p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    rc = p.wait(timeout=180)

text = log_path.read_text(encoding="utf-8", errors="replace")
for line in text.splitlines():
    if any(k in line for k in ("ANTICHEAT_TRIAL_113", "COPIMINE_PLAY", "COPIMINE_ARTIFACTS", "ERROR", "Exception", "VerifyError", "MixinApplyError", "AssertionError", "FAIL", "Caused by")):
        print(line)
print(f"EXIT={rc}")
if rc != 0 or "ANTICHEAT_TRIAL_113 PASS" not in text:
    raise SystemExit(1)
