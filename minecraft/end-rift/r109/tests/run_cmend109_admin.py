"""Build and run the full 10-player 7-wave 4-phase boss + music + TAB + End portal cold-restart trial on CopiMine-R109-26.4.jar."""
import hashlib, json, os, re, shutil, socket, subprocess, sys
from pathlib import Path

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(os.environ["CMEND_LAB_ROOT"]).resolve(strict=True)
source = root.parent / "event-2612"
qa_source = Path(os.environ["CMEND_BASE_TESTS"]) if "CMEND_BASE_TESTS" in os.environ else Path(__file__).resolve().parents[2]/"r108/tests"
os.chdir(root)
mod = root / os.environ.get("CMEND_JAR", "CopiMine-R109-26.4.jar")
assert mod.is_file()
digest = hashlib.sha256(mod.read_bytes()).digest()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

# 1. Build r106-map-only.jar with MapTrial106 + LaneWalker
qa = root / "cmend109Unified-admin-lease-classes"
if qa.exists():
    assert qa.resolve().parent==root and not qa.is_symlink() and (qa/".cmend-classes").is_file()
    shutil.rmtree(qa)
shutil.copytree(source/"full-classes",qa)
(qa/".cmend-classes").touch()

lane_src = qa / "LaneWalker.java"
lane_src.write_text((source/"r105/tests/boss/fixture/NativeSectorPositions.java.in").read_text(encoding="utf-8"), encoding="utf-8")

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, qa, *cp])),
     "-d", str(qa),
     str(qa_source/"CmEndTrial108.java"), str(qa_source/"CmEndAdminTrial108.java"), str(lane_src)],
    check=True,
)
(qa / "r106.lane.json").write_text(
    '{"required":true,"package":"qa.copimine.r104","compatibilityLevel":"JAVA_25","mixins":["LaneWalker"]}',
    encoding="utf-8",
)
fmj = qa / "fabric.mod.json"
conf = json.loads(fmj.read_text(encoding="utf-8").replace("FullBridgeTrial", "CmEndAdminTrial108"))
if "r106.lane.json" not in conf["mixins"]:
    conf["mixins"].append("r106.lane.json")
fmj.write_text(json.dumps(conf), encoding="utf-8")

map_jar = root / "cmend109Unified-admin-lease-only.jar"
subprocess.run([JAR, "cf", str(map_jar), "-C", str(qa), "."], check=True)

# 2. Seed clean prebattle fixture from map74/CopiMine + canonical event configs
trial = root / "cmend109UnifiedAdminLease"
if trial.exists():
    assert not trial.is_symlink() and trial.resolve().parent == root and (trial / "loopback-fixture.marker").is_file()
    shutil.rmtree(trial)
(trial / "mods").mkdir(parents=True)
(trial / "loopback-fixture.marker").touch()
(trial / "loopback-iv-fixture.marker").touch()
shutil.copytree(source/"live105B/CopiMine",trial/"CopiMine")
route_dst = trial / "CopiMine/data/copimine-dungeon-route"
if (route_dst / "admissions.properties").exists():
    (route_dst / "admissions.properties").unlink()
route_dst.mkdir(parents=True, exist_ok=True)
for rfile in ("installed-r74", "route.properties"):
    src_r = (source/"live105FinalR6/CopiMine/data/copimine-dungeon-route") / rfile
    if src_r.is_file() and not (route_dst / rfile).exists():
        shutil.copy2(src_r, route_dst / rfile)
cfg_dst = trial / "config/copimine"
cfg_dst.mkdir(parents=True)
for item in (source/"live105FinalR6/config/copimine").iterdir():
    if item.name in ("event.properties", "pending-rewards.tsv", "rewards.log", "worlds.properties"):
        continue
    dst = cfg_dst / item.name
    if item.is_dir():
        shutil.copytree(item, dst)
    else:
        shutil.copy2(item, dst)
for stale in (
    cfg_dst / "arena-phase-bridge/phase-bridge-receipt.tsv",
    cfg_dst / "iv-abyss/iv-victory-gate.receipt",
):
    if stale.exists():
        stale.unlink()
(cfg_dst / "worlds.properties").write_text("end=false\nnether=false\nradius=10000\n", encoding="utf-8")
(cfg_dst / "auth.properties").write_text("enabled=false\n", encoding="utf-8")
(cfg_dst / "anticheat.properties").write_text("enabled=true\n", encoding="utf-8")
shutil.copy("lab/eula.txt", trial)
shutil.copy(mod, trial / "mods/CopiMine.jar")
shutil.copy(map_jar, trial / "mods/test-only.jar")

port = 0

props = (source/"live105FinalR6/server.properties").read_text(encoding="utf-8")
props = re.sub(r"server-port=\d+", f"server-port={port}", props)
props=re.sub(r"(?m)^online-mode=.*$", "online-mode=true",props)
assert "server-ip=127.0.0.1" in props and "level-name=CopiMine" in props
(trial / "server.properties").write_text(props, encoding="utf-8")
(trial/"fixture.bin").write_bytes(bytes(32))

run_cp = [p for d in ("versions", "libraries") for p in (root / "lab" / d).rglob("*.jar")]
cmd = [
    JAVA, "-Dcopimine.play.path=fixture.bin", "-Dcopimine.test.iv=true", "-XX:ActiveProcessorCount=4", "-Xms512m", "-Xmx2400m",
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

play_log = trial / "play.log"
with play_log.open("wb") as log:
    p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    try: rc = p.wait(timeout=600)
    except subprocess.TimeoutExpired:
        p.terminate();p.wait(timeout=20);raise
print(f"PLAY_EXIT={rc}")

log = play_log.read_text(encoding="utf-8", errors="replace")
assert rc == 0, f"Server exited with {rc}"
assert hashlib.sha256((trial / "mods/CopiMine.jar").read_bytes()).digest() == digest

for marker in ([f"CMEND_ADMIN_WAVE {n} PASS" for n in range(1,8)]+[f"CMEND_ADMIN_PHASE {n} PASS" for n in range(1,5)]+["CMEND_ADMIN_DELETE PASS","CMEND_GAZE_RELOCATE PASS","CMEND_LAST_SEAL_PREVIEW PASS","CMEND_VICTORY_PREVIEW PASS"]):
    assert marker in log,"Missing "+marker
assert "CMEND_ADMIN FAIL" not in log and "VerifyError" not in log
env["CMEND_ADMIN_COLD"]="1"
with (trial/"cold.log").open("wb") as stream:
    cold=subprocess.Popen(cmd,stdout=stream,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
    try: rc2=cold.wait(timeout=180)
    except subprocess.TimeoutExpired: cold.terminate();cold.wait(timeout=20);raise
coldlog=(trial/"cold.log").read_text(encoding="utf-8",errors="replace")
assert rc2==0 and "CMEND_COLD_PERSIST PASS" in coldlog and "CMEND_ADMIN FAIL" not in coldlog
print("CMEND_ADMIN_108 FULL PASS")
