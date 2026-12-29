"""Run headless Fabric 26.4 dedicated server trial for R107 Brewing Upgrades (thin pipes, custom valves, casing barometers & relief)."""
import json, os, shutil, socket, subprocess
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = root / "CopiMine-R107.jar"
assert mod.is_file()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / "brew107-qa-verified"
if qa.exists():
    assert not qa.is_symlink() and qa.resolve().parent==root and (qa/".brew-fixture").is_file()
    shutil.rmtree(qa)
qa.mkdir(parents=True)
(qa/".brew-fixture").touch()

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, *cp])),
     "-d", str(qa),
     "r105/tests/matrix/MatrixHeadless.java",
     "r105/tests/matrix/FactoryBatchMatrix.java",
     "r105/tests/matrix/CapacityMatrix.java",
     "r105/tests/matrix/ColdRemaining.java",
     "r105/tests/worker/Plumbing104Trial.java",
     "r107/tests/BrewUpgradeTrial107.java"],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "brew_upgrade_trial_107",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.brew.BrewUpgradeTrial107"]},
    }),
    encoding="utf-8",
)
trial_jar = root / "brew107-only.jar"
subprocess.run([JAR, "cf", str(trial_jar), "-C", str(qa), "."], check=True)

trial = root / "brew107Final"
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
shutil.copy(trial_jar, trial / "mods/brew-upgrade-trial.jar")

# No clients connect to the game port: let the OS allocate it during bind to avoid a race.
port = 0

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
assert "server-ip=127.0.0.1" in props
props = "\n".join(line for line in props.splitlines() if not line.startswith(("online-mode=", "server-ip=")))
(trial / "server.properties").write_text(props+"\nserver-ip=127.0.0.1\nonline-mode=true\n")

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-Dcopimine.play.path=fixture.bin", "-XX:ActiveProcessorCount=4",
    "-Xms256m", "-Xmx1200m", "-Djava.net.preferIPv4Stack=true",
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
env["COPIMINE_COLD_BOOT"] = "1"  # Fresh isolated world, never a recovery/load run.

(trial / "fixture.bin").write_bytes(bytes(32))
log_path = trial / "brew107.log"
with log_path.open("wb") as log:
    p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    rc = p.wait(timeout=180)

text = log_path.read_text(encoding="utf-8", errors="replace")
for line in text.splitlines():
    if any(k in line for k in ("BREW_TRACE", "BREW_BEFORE_DISASSEMBLY", "BREW_UPGRADE_TRIAL_107", "COPIMINE_BREW", "ERROR", "Exception", "VerifyError", "AssertionError", "FAIL", "Caused by")):
        print(line)
print(f"EXIT={rc}")
if rc != 0 or "BREW_UPGRADE_TRIAL_107 PASS" not in text:
    raise SystemExit(1)
