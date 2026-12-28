import json, os, shutil, socket, subprocess, sys
from pathlib import Path

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = root / "CopiMine-R102.jar"
assert mod.is_file()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / "matrix-qa-classes"
if qa.exists():
    shutil.rmtree(qa)
qa.mkdir(parents=True)

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, *cp])),
     "-d", str(qa),
     *["r102/tests/matrix/"+n+".java" for n in ("MatrixHeadless","FactoryBatchMatrix","CapacityMatrix","ColdRemaining")]],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "brew_lab_trial_fixture",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.brew.MatrixHeadless"]},
    }),
    encoding="utf-8",
)
brew_jar = root / "matrix-only.jar"
subprocess.run([JAR, "cf", str(brew_jar), "-C", str(qa), "."], check=True)

scene=sys.argv[1]
assert scene in ("recipes","capacity","cold")
trial = root / ("matrix102"+scene)
if trial.exists():
    assert not trial.is_symlink() and trial.resolve().parent==root and (trial/'loopback-fixture.marker').is_file(), 'Refusing to overwrite an unmarked directory'
    shutil.rmtree(trial)
(trial / "mods").mkdir(parents=True)
(trial/'loopback-fixture.marker').touch()
(trial / "config/copimine").mkdir(parents=True)
(trial / "config/copimine/auth.properties").write_text("enabled=false\n")
shutil.copy("lab/eula.txt", trial)
shutil.copy(os.getenv("BREW_TEST_CATALOG","release102/alchemy-r93.json"),trial/"config/copimine/alchemy.json")
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(brew_jar, trial / "mods/matrix-only.jar")

with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
(trial / "server.properties").write_text(props)

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-XX:ActiveProcessorCount=4", "-Xms400m", "-Xmx2000m",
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


env["MATRIX_SCENE"]=scene
for boot in range(1,4 if scene=='cold' else 2):
    env["COPIMINE_COLD_BOOT"]=str(boot)
    path=trial/("boot%d.log"%boot)
    with path.open('wb') as log:
        proc=subprocess.Popen(cmd,stdout=log,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
        try: rc=proc.wait(timeout=200)
        except subprocess.TimeoutExpired:
            proc.terminate()
            raise
    log=path.read_text(encoding="utf-8",errors="replace")
    for line in log.splitlines():
        if any(tag in line for tag in ('MATRIX_DONE','MATRIX_DEFECT','CAPACITY_DONE','COLD_PAYLOAD','AssertionError','HEADLESS_MATRIX')):
            print(line)
    assert rc==0 and "HEADLESS_MATRIX "+scene+" errors=0" in log
