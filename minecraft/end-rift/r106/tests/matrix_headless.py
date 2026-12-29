import json, os, shutil, socket, subprocess, sys
from pathlib import Path

jdk = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
suffix = ".exe" if os.name=="nt" else ""
JAVA,JAVAC,JAR = [str(jdk/(cmd+suffix)) if (jdk/(cmd+suffix)).is_file() else shutil.which(cmd) for cmd in ("java","javac","jar")]
if not all((JAVA,JAVAC,JAR)): raise SystemExit("JDK 25 with java/javac/jar required")
JDK25_BIN=Path(JAVA).resolve().parent

scene = sys.argv[1]
extra={"pipework":"Pipework106","valves":"Inline110Trial","hopper":"Hopper105Trial","fork":"ForkCapacity107","presscold":"PressCold106","elixir":"ElixirUse106","nine":"NineBranches109"}
assert scene in extra or scene in ("recipes", "capacity", "cold", "vat", "press", "race", "euphoria", "modular", "enclosed", "enclosedValve")
worker_scene = scene in ("vat", "press", "race")

root = Path(__file__).resolve().parents[2]
os.chdir(root)
mod = Path(os.environ.get("BREW_TEST_MOD", root / "CopiMine-R106.jar")).resolve()
assert mod.is_file()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

qa = root / ("matrix106-qa-classes-" + scene)
if qa.exists():
    assert not qa.is_symlink() and qa.resolve().parent == root and (qa/".fixture").exists()
    shutil.rmtree(qa)
qa.mkdir(parents=True)
(qa / ".fixture").touch()

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, *cp])),
     "-d", str(qa),
     *["r105/tests/matrix/"+n+".java" for n in ("MatrixHeadless","FactoryBatchMatrix","CapacityMatrix","ColdRemaining")],
     "r105/tests/worker/WorkerSettlement.java", "r105/tests/worker/EuphoriaTrial.java", "r105/tests/worker/ModularPlantTrial.java","r105/tests/worker/Plumbing104Trial.java",*[("r106/tests/" if x=="Pipework106" else "r105/tests/worker/")+x+".java" for x in extra.values()]],
    check=True,
)
(qa / "fabric.mod.json").write_text(
    json.dumps({
        "schemaVersion": 1,
        "id": "brew_lab_trial_fixture",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": ["me.copimine.fabric.brew." + (extra[scene] if scene in extra else "ModularPlantTrial" if scene in ("modular","enclosed","enclosedValve") else "EuphoriaTrial" if scene == "euphoria" else "WorkerSettlement" if worker_scene else "MatrixHeadless")]},
    }),
    encoding="utf-8",
)
brew_jar = root / ("matrix106-"+scene+"-only.jar")
subprocess.run([JAR, "cf", str(brew_jar), "-C", str(qa), "."], check=True)

trial = root / ("matrix106forkFinal" if scene=="fork" else "matrix106"+scene)
if trial.exists():
    assert not trial.is_symlink() and trial.resolve().parent==root and (trial/'loopback-fixture.marker').is_file(), 'Refusing to overwrite an unmarked directory'
    shutil.rmtree(trial)
(trial / "mods").mkdir(parents=True)
(trial/'loopback-fixture.marker').touch()
(trial / "config/copimine").mkdir(parents=True)
shutil.copy("lab/eula.txt", trial)
shutil.copy(os.getenv("BREW_TEST_CATALOG","handoff104j-codex/config/copimine/alchemy.json"),trial/"config/copimine/alchemy.json")
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(brew_jar, trial / "mods/matrix106-only.jar")

with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]

props = next(Path("source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
# Local synthetic peers run through the shipped test listener, not an offline public service.
props = "\n".join(line for line in props.splitlines() if not line.startswith(("online-mode=", "server-ip=")))
(trial / "server.properties").write_text(props+"\nserver-ip=127.0.0.1\nonline-mode=true\n")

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
for boot in range(1,4 if scene=='cold' else 3 if scene in ('valves','fork','hopper','presscold','nine','elixir') else 2):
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
        if any(tag in line for tag in ('PIPEWORK106_','HOP105_','FORK107_','EDGE110_','PRESS106_','ELIXIR','USE106_','NINE109','MATRIX_DONE','MATRIX_DEFECT','CAPACITY_DONE','COLD_PAYLOAD','AssertionError','HEADLESS_MATRIX','WORKER_SETTLE','WORKER_WITNESS_FAILURE','EUPHORIA_SETTLE','MODULAR_SETTLE','MODULAR_FATAL')):
            print(line)
    if scene in extra:
        assert rc==0 and "issues=[]" in log and "AssertionError" not in log and "_FAIL " not in log
    elif scene in ("modular","enclosed","enclosedValve"):
        assert rc==0 and any("MODULAR_SETTLE" in l and "failure=[]" in l for l in log.splitlines())
    elif scene=="euphoria":
        assert rc==0 and any("EUPHORIA_SETTLE" in l and ("failures=[]" in l or "failure=[]" in l or "defects=[]" in l) for l in log.splitlines())
    elif worker_scene:
        assert rc == 0 and any("WORKER_SETTLE mode="+scene+" " in line and "defects=[]" in line for line in log.splitlines())
    else:
        assert rc==0 and "HEADLESS_MATRIX "+scene+" errors=0" in log
