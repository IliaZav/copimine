"""Run complete R126 Mod server verification suite against CopiMine-R126-26.4.jar:
1. AntiCheatTrial113 (regression)
2. LiveAntiCheatTrial124 (live heartbeat, GrimAC SQLite, 6 R124 checks, zero FP)
3. R126FullTrial (live tray enforcement, Supreme Admin unbannable, AppealDossier consent scoping, pardon, boss KB grace)
"""
import json
import os
import shutil
import socket
import sqlite3
import subprocess
import time
import uuid
import zipfile
from pathlib import Path

_JDK25_DIR = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")
if not _JDK25_DIR.is_dir():
    _JDK25_DIR = Path(r"C:\Program Files\Java\jdk-26")
JAVA = str(_JDK25_DIR / "bin" / "java.exe")
JAVAC = str(_JDK25_DIR / "bin" / "javac.exe")
JAR = str(_JDK25_DIR / "bin" / "jar.exe")

event_root = Path(r"D:\Desktop\Copimine\event-2612")
r126_tests = Path(__file__).resolve().parent
mod = event_root / "release126" / "CopiMine-R126-26.4.jar"
assert mod.is_file(), f"Missing {mod}"
sqlite_mod = event_root / "release102" / "copimine-sqlite-jdbc.jar"
assert sqlite_mod.is_file(), f"Missing {sqlite_mod}"

cp = [p for d in ("versions", "libraries", "api") for p in sorted((event_root / "lab" / d).rglob("*.jar"))]
run_cp = [p for d in ("versions", "libraries") for p in (event_root / "lab" / d).rglob("*.jar")]


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def seed_grim_db(trial_dir: Path):
    db_path = trial_dir / "config" / "GrimAC" / "data" / "history.v1.db"
    db_path.parent.mkdir(parents=True, exist_ok=True)
    con = sqlite3.connect(str(db_path))
    con.executescript("""
        CREATE TABLE grim_checks (
            stable_key TEXT NOT NULL PRIMARY KEY,
            check_id INTEGER NOT NULL,
            display TEXT,
            description TEXT,
            introduced_version TEXT,
            introduced_at INTEGER NOT NULL
        );
        CREATE TABLE grim_violations (
            id BLOB NOT NULL PRIMARY KEY,
            session_id BLOB NOT NULL,
            player_uuid BLOB NOT NULL,
            check_id INTEGER NOT NULL,
            vl REAL NOT NULL,
            occurred_at INTEGER NOT NULL,
            verbose BLOB,
            verbose_format INTEGER NOT NULL
        );
    """)
    now_ms = int(time.time() * 1000)
    con.execute("INSERT INTO grim_checks VALUES ('grim.combat.reach', 2, 'Reach', 'Attacked too far', '2.3.75', ?)", (now_ms,))
    con.execute("INSERT INTO grim_checks VALUES ('grim.movement.sim', 72, 'Simulation', 'Movement mismatch', '2.3.75', ?)", (now_ms,))
    p_bytes = uuid.UUID("11111111-2222-3333-4444-555555555555").bytes
    for i in range(5):
        vid = uuid.uuid4().bytes
        sid = uuid.uuid4().bytes
        cid = 2 if i < 3 else 72
        con.execute("INSERT INTO grim_violations VALUES (?, ?, ?, ?, ?, ?, ?, 0)", (vid, sid, p_bytes, cid, float(i + 1), now_ms - i * 5000, b""))
    con.commit()
    con.close()


def verify_jar_mixins_and_r126_classes():
    print("=== Verifying R126 JAR structure & BuilderScreen.init() mixin anchor ===", flush=True)
    with zipfile.ZipFile(mod, "r") as zf:
        names = set(zf.namelist())
        for req in [
            "me/copimine/client/admin/WorkshopScreen.class",
            "me/copimine/client/admin/AdminHubScreen.class",
            "me/copimine/fabric/dungeon/BuilderScreen.class",
            "me/copimine/fabric/admin/AdminHubServer.class",
            "me/copimine/fabric/admin/AdminBridgeOps.class",
            "me/copimine/fabric/anticheat/AppealDossier.class",
            "me/copimine/fabric/anticheat/AppealView.class",
            "me/copimine/fabric/anticheat/AppealBridgeServer.class",
            "me/copimine/fabric/anticheat/ServerAntiCheat.class",
            "me/copimine/fabric/anticheat/ServerCheatGuard.class",
            "META-INF/jars/copimine-dungeon-workshop-d16.jar",
        ]:
            assert req in names, f"Missing expected entry in R126 JAR: {req}"
    javap = str(_JDK25_DIR / "bin" / "javap.exe")
    out = subprocess.check_output([javap, "-p", "-cp", str(mod), "me.copimine.fabric.dungeon.BuilderScreen"], text=True)
    assert "protected void init();" in out, f"BuilderStudioMixin anchor missing in BuilderScreen:\n{out}"
    print("R126_JAR_STRUCTURE_AND_MIXIN_ANCHOR PASS", flush=True)


def run_trial(tag: str, java_src: str, entry_cls: str, pass_marker: str, with_grim_and_bridge: bool = False):
    print(f"=== Running {tag} ===", flush=True)
    qa = event_root / f"{tag}-qa-classes"
    if qa.exists():
        shutil.rmtree(qa)
    qa.mkdir(parents=True)
    subprocess.run(
        [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
         "-cp", os.pathsep.join(map(str, [mod, *cp])),
         "-d", str(qa), java_src],
        check=True,
    )
    (qa / "fabric.mod.json").write_text(json.dumps({
        "schemaVersion": 1,
        "id": f"{tag}_fixture",
        "version": "0.1.0",
        "environment": "server",
        "entrypoints": {"server": [entry_cls]},
    }), encoding="utf-8")
    trial_jar = event_root / f"{tag}-only.jar"
    subprocess.run([JAR, "cf", str(trial_jar), "-C", str(qa), "."], check=True)

    trial = event_root / f"{tag}Run"
    if trial.exists():
        assert not trial.is_symlink() and trial.resolve().parent == event_root and (trial / "loopback-fixture.marker").is_file()
        shutil.rmtree(trial)
    (trial / "mods").mkdir(parents=True)
    (trial / "loopback-fixture.marker").touch()
    (trial / "config/copimine").mkdir(parents=True)
    (trial / "config/copimine/auth.properties").write_text("enabled=false\n")
    shutil.copy(event_root / "lab/eula.txt", trial)
    shutil.copy(event_root / "handoff104j-codex/config/copimine/alchemy.json", trial / "config/copimine/alchemy.json")
    shutil.copy(mod, trial / "mods/CopiMine.jar")
    shutil.copy(trial_jar, trial / "mods/trial-only.jar")
    if with_grim_and_bridge:
        shutil.copy(sqlite_mod, trial / "mods/copimine-sqlite-jdbc.jar")
        seed_grim_db(trial)

    port = free_port()
    props = next((event_root / "source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port", str(port))
    assert "server-ip=127.0.0.1" in props
    (trial / "server.properties").write_text(props)
    (trial / "fixture.bin").write_bytes(bytes(32))

    cmd = [
        JAVA, "-Dcopimine.ac.testMode=true", "-Dcopimine.ac.attestTimeoutTicks=40", "-Dcopimine.play.path=fixture.bin",
        "-XX:ActiveProcessorCount=4", "-Xms256m", "-Xmx1400m",
        "-Djava.net.preferIPv4Stack=true",
        "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
        "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
        "-Dminecraft.api.discovery.host=http://127.0.0.1:9",
        "-Dfabric.gameJarPath=" + str(next((event_root / "lab/versions").rglob("*.jar"))),
        "-cp", os.pathsep.join(map(str, run_cp)),
        "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui",
    ]
    env = {k: v for k, v in os.environ.items() if not k.startswith("COPIMINE_")}
    env["JAVA_HOME"] = str(_JDK25_DIR)
    env["PATH"] = f"{_JDK25_DIR / 'bin'}{os.pathsep}{env.get('PATH', '')}"
    env["COPIMINE_FEED_PORT"] = "0"
    env["COPIMINE_VERIFIED_OWNERS"] = "c88df564-4edb-3c73-89cc-842f480e454d=SudoKillDash9,39b7b919-c93e-310f-ae41-177d9536d862=Alvarez_227"
    env["COPIMINE_BRIDGE_PRINCIPALS"] = "owner_sudo:c88df564-4edb-3c73-89cc-842f480e454d:owner,owner_alv:39b7b919-c93e-310f-ae41-177d9536d862:owner"
    if with_grim_and_bridge:
        env["COPIMINE_SITE_BRIDGE_TOKEN"] = "r126_live_test_bridge_token_0123456789abcdef"
        env["COPIMINE_AC_APPEAL_PORT"] = str(free_port())

    log_path = trial / f"{tag}.log"
    with log_path.open("wb") as log:
        p = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=trial, env=env, stdin=subprocess.PIPE)
        rc = p.wait(timeout=180)

    text = log_path.read_text(encoding="utf-8", errors="replace")
    for line in text.splitlines():
        if any(k in line for k in (pass_marker, "COPIMINE_PLAY", "COPIMINE_AC_APPEAL_BRIDGE", "ERROR", "Exception", "VerifyError", "MixinApplyError", "AssertionError", "FAIL", "Caused by")):
            print(line, flush=True)
    print(f"{tag} EXIT={rc}", flush=True)
    if rc != 0 or pass_marker not in text:
        raise SystemExit(1)


if __name__ == "__main__":
    verify_jar_mixins_and_r126_classes()
    run_trial("ac113on126", str(event_root / "r124/tests/AntiCheatTrial113.java"),
              "me.copimine.fabric.anticheat.AntiCheatTrial113", "ANTICHEAT_TRIAL_113 PASS", with_grim_and_bridge=False)
    run_trial("live124on126", str(event_root / "r124/tests/LiveAntiCheatTrial124.java"),
              "me.copimine.fabric.anticheat.LiveAntiCheatTrial124", "LIVE_ANTICHEAT_TRIAL_124 PASS", with_grim_and_bridge=True)
    run_trial("full126", str(r126_tests / "R126FullTrial.java"),
              "me.copimine.fabric.anticheat.R126FullTrial", "R126_FULL_TRIAL PASS", with_grim_and_bridge=True)
    print("ALL_R126_SERVER_TRIALS PASS", flush=True)
