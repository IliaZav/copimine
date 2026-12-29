"""Build and run the full 10-player 7-wave 4-phase boss + music + TAB + End portal cold-restart trial on CopiMine-R106.jar."""
import hashlib, json, os, re, shutil, socket, subprocess, sys, secrets
from pathlib import Path

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
JAVA = str(JDK25_BIN / "java.exe")
JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

root = Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve(strict=True)
source = Path(os.environ["COPIMINE_EVENT_FIXTURE_SOURCE"]).resolve(strict=True)
qa_source = Path(__file__).resolve().parent
os.chdir(root)
mod = Path(os.environ["COPIMINE_R115_JAR"]).resolve(strict=True)
assert mod.is_file()
digest = hashlib.sha256(mod.read_bytes()).digest()

cp = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]

# 1. Build r106-map-only.jar with MapTrial106 + LaneWalker
qa = root / ("cmend115-classes-"+secrets.token_hex(4))
shutil.copytree(source/"full-classes",qa)
(qa/".cmend-classes").touch()

lane_src = qa / "LaneWalker.java"
lane_src.write_text((source/"r105/tests/boss/fixture/NativeSectorPositions.java.in").read_text(encoding="utf-8"), encoding="utf-8")

subprocess.run(
    [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
     "-cp", os.pathsep.join(map(str, [mod, qa, *cp])),
     "-d", str(qa),
     str(qa_source/"CmEndTrial115.java"), str(lane_src), str(qa_source.parents[2]/"r109/tests/FixturePeer.java")],
    check=True,
)
(qa / "r106.lane.json").write_text(
    '{"required":true,"package":"qa.copimine.r104","compatibilityLevel":"JAVA_25","mixins":["LaneWalker"]}',
    encoding="utf-8",
)
fmj = qa / "fabric.mod.json"
conf = json.loads(fmj.read_text(encoding="utf-8").replace("FullBridgeTrial", "CmEndTrial115"))
if "r106.lane.json" not in conf["mixins"]:
    conf["mixins"].append("r106.lane.json")
fmj.write_text(json.dumps(conf), encoding="utf-8")

map_jar = root / (qa.name+".jar")
subprocess.run([JAR, "cf", str(map_jar), "-C", str(qa), "."], check=True)

# 2. Seed clean prebattle fixture from map74/CopiMine + canonical event configs
trial = root / ("cmend115-normal-"+secrets.token_hex(4))
print("LAB",trial.name,flush=True)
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
    JAVA, "-Dcopimine.ac.testMode=true", "-Dcopimine.play.path=fixture.bin", "-Dcopimine.test.iv=true", "-XX:ActiveProcessorCount=4", "-Xms512m", "-Xmx2400m",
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
env["COPIMINE_SITE_BRIDGE_PORT"]="0"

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
if os.environ.get("CMEND_RUNE_COLD_BOOT")=="1":
    assert "R118_COLD_SAVE PASS" in log and "MAP_NATIVE FAIL" not in log
    env["CMEND_RUNE_COLD_BOOT"]="2"
    resume=trial/"rune-cold.log"
    with resume.open("wb") as fp:
        p2=subprocess.Popen(cmd,stdout=fp,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
        try: rc2=p2.wait(timeout=180)
        except subprocess.TimeoutExpired:p2.terminate();p2.wait(timeout=20);raise
    txt=resume.read_text(encoding="utf-8",errors="replace")
    assert rc2==0 and "R118_COLD_RESTORE_DELETE PASS" in txt and "MAP_NATIVE FAIL" not in txt
    print("R118_COLD_RESTORE_DELETE PASS (native server two boots)")
    sys.exit(0)
if os.environ.get("CMEND_RUNES_118")=="1":
    for mark in ("R118_DECALS PASS","R118_RUNE_OCCUPANCY PASS","R118_RUNE_CLEANUP PASS"):
        assert mark in log,mark
    print("R118_DECALS/INDIVIDUAL_LIGHT/CLEANUP PASS")

if os.environ.get("CMEND_TEST_ONLY_W1")=="1":
    for marker in ("CMEND_CORE_SET PASS", "CMEND_ACTUAL_PLEDGE PASS", "CMEND_NATURAL_W1 PASS"):
        assert marker in log, "Missing "+marker
    assert "MAP_NATIVE FAIL" not in log and "VerifyError" not in log
    print("CMEND_RITUAL_108 PASS")
    sys.exit(0)

for marker in (
    "R105_PREBATTLE loaded cells=16053",
    "CMEND_NATURAL_W1 PASS halls=2 admission=10 wave=1 official=true no admin start",
    "R105_WAVES PASS [1, 2, 3, 4, 5, 6, 7]",
    "PHASE_III_FURNACE_FULL physicalCells=25739",
    "KILN_WHIP_HIT",
    "IV_STAGE_CONTACT_HANDOFF",
    "provenContact=true",
    "R105_GRIP_START targets=4",
    "R105_CONCURRENT",
    "R106_TACTICAL_PICK",
    "R106_SCATTER_VOLLEY",
    "R106_ERUPTION_CASCADE",
    "R106_CROSS_START",
    "R106_CROSS_END",
    "R106_IMPLOSION_START",
    "R106_IMPLOSION_END",
    "R106_MUSIC_TRACKS",
    "R106_TAB_TELEMETRY",
    "MAP_NATIVE VICTORY PASS portal=9 gates=35 official=true radius=58",
    "MAP_NATIVE CROSS minecraft:the_end",
):
    assert marker in log, f"Missing marker: {marker}"

for failure in (
    "MAP_NATIVE FAIL", "EVENT_SURFACE_REFUSED", "Encountered an unexpected exception",
    "VerifyError", "Invalid Wave 2 aperture", "DIRECT_PHASE_I", "KILN_PROBE",
    "R81_SEAL_COLLECT", "R81_OUTER_RESCUE PASS",
):
    assert failure not in log, f"Unexpected failure marker: {failure}"

waves = re.findall(r"R105_WAVE_START (\d+) radius=(\d+)", log)
assert waves == [(str(n), "34") for n in range(1, 8)], waves
samples = re.findall(r"MAP_NATIVE BOSS tick=\d+ phase=BOSS_ACTIVE radius=(\d+) .*?actor=(\d)/", log)
assert all(phase == "3" or radius == "34" for radius, phase in samples)
phases = {int(phase): int(radius) for radius, phase in samples}
assert phases == {0: 34, 1: 34, 2: 34, 3: 58}, phases
assert {"FORGE", "KILN", "METEORS"} <= set(re.findall(r"CALDERA_CAST kind=([A-Z]+)", log))
restores = re.findall(r"KILN_WALL_RESTORE restored=\d+ unrelatedPreserved=(\d+)", log)
assert restores and set(restores) == {"0"}, restores
counts = re.findall(r"R105_GRIP_END targets=4 contact=(\d+) thrown=(\d+)", log)
assert ("4", "4") in counts, counts
assert re.search(r"R105_KILN_CONTACT jet=[1-9]\d* plate=[1-9]", log)

# Verify composer boss tracks + wave music + victory were synced to players over EventMusicWire
music_line = [l for l in log.splitlines() if "R106_MUSIC_TRACKS" in l][-1]
print(music_line)
for track in ("end_rift/wave_1", "end_rift/boss_awakening", "end_rift/boss_rift", "end_rift/boss_overload", "end_rift/boss_last_seal", "end_rift/victory"):
    assert track in music_line, f"Missing synced music track: {track} in {music_line}"

tab_line = [l for l in log.splitlines() if "R106_TAB_TELEMETRY" in l][-1]
print(tab_line)
assert "count=0" not in tab_line, tab_line

# 3. Cold restart WITHOUT test-only.jar + verify saved portal & 2-high route via walk.py
(trial / "mods/test-only.jar").unlink()
resume_log = trial / "resume.log"
with resume_log.open("wb") as logf:
    p2 = subprocess.Popen(cmd, stdout=logf, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
    import time
    t0 = time.time()
    while time.time() - t0 < 90:
        if resume_log.exists() and "Done (" in resume_log.read_text(encoding="utf-8", errors="replace"):
            p2.stdin.write(b"stop\n")
            p2.stdin.flush()
            break
        time.sleep(0.5)
    rc2 = p2.wait(timeout=60)
assert rc2 == 0, f"Resume exited with {rc2}"

subprocess.run([sys.executable, str(source/"r105/tests/walk.py"), str(trial)], check=True)
print("FULL_CMEND108_NATIVE PASS serverBots=10 waves=7 phases=4 radii=", phases, "grips=", counts, "music=6+ tab=OK endOpen=true coldRestart=PASS clientLaunched=false")
