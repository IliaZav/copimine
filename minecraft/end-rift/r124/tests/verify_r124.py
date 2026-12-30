"""Full R124 static + package + 25/25 civic + mixin target + JVM bytecode/frame (-Xverify:all) + AntiCheatCheck113/124 suite."""
from pathlib import Path
import ast
import hashlib
import json
import os
import re
import subprocess
import zipfile

_JDK25_DIR = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")
if not _JDK25_DIR.is_dir():
    _JDK25_DIR = Path(r"C:\Program Files\Java\jdk-26")
JAVAC = str(_JDK25_DIR / "bin" / "javac.exe")
JAVA = str(_JDK25_DIR / "bin" / "java.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

jar = root / "CopiMine-R124-26.4.jar"
base = Path(r"D:\Desktop\Copimine\dot-site-r123-build\CopiMine-R123-26.4.jar")
assert jar.is_file(), f"Missing {jar}"
assert base.is_file(), f"Missing {base}"

def digest(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()

# 1. Package & 25/25 R76 civic class & exact changed-file audit
raw = ast.parse((root / "r105/build_r102.py").read_text(encoding="utf-8"))
civic_names = next(
    ast.literal_eval(n.value)
    for n in raw.body
    if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "R76_CIVIC_CLASSES"
)
assert len(set(civic_names)) == 25

ALLOWED_PREFIXES = (
    "me/copimine/fabric/anticheat/GrimLiveFeed",
    "me/copimine/fabric/anticheat/WatchlistStore",
    "me/copimine/fabric/anticheat/BlacklistRules",
    "me/copimine/fabric/anticheat/ServerCheatGuard",
    "me/copimine/fabric/anticheat/ServerAntiCheat",
    "me/copimine/fabric/anticheat/AppealBridgeServer",
    "me/copimine/client/anticheat/ClientAntiCheat",
    "me/copimine/client/anticheat/ClientModScanner",
)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(base) as orig, zipfile.ZipFile(root / "CopiMine-R76.jar") as civic:
    files = set(z.namelist())
    assert len(files) == len(z.namelist()) >= 3500
    assert z.testzip() is None
    for name in civic_names:
        assert civic.read(name) == orig.read(name) == z.read(name), f"Civic changed: {name}"
    for preserved in (
        "me/copimine/fabric/anticheat/LaunchAccess.class",
        "me/copimine/fabric/anticheat/NativeGameSetup.class",
        "me/copimine/fabric/anticheat/SupremeAdmins.class",
        "me/copimine/fabric/anticheat/FlightExemptionTracker.class",
        "me/copimine/fabric/anticheat/AntiCheatWire.class",
    ):
        assert orig.read(preserved) == z.read(preserved), f"Preserved class changed: {preserved}"

    data = {name: json.loads(z.read(name).decode("utf-8-sig")) for name in files if name.endswith(".json")}
    mod = data["fabric.mod.json"]
    assert mod["custom"]["copimine:anticheat_revision"] == "R124"
    assert mod["custom"]["copimine:live_anticheat_revision"] == "R124"

    changed = sorted(n for n in files if n not in orig.NameToInfo or z.read(n) != orig.read(n))
    for n in changed:
        assert n == "fabric.mod.json" or (n.endswith(".class") and n.startswith(ALLOWED_PREFIXES)), f"Unexpected changed entry: {n}"
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(AntiCheatCheck|AntiCheatTrial|LiveAntiCheatTrial|VerifyClasses|FrameAudit)[0-9]*[$.])", name), f"Test class leaked: {name}"

    # 2. Full client + server mixin class presence audit across ALL *.mixins.json!
    mixin_configs = mod.get("mixins", [])
    checked_mixins = 0
    for mc_entry in mixin_configs:
        cfg_name = mc_entry["config"] if isinstance(mc_entry, dict) else mc_entry
        assert cfg_name in files, f"Missing mixin config: {cfg_name}"
        cfg = data[cfg_name]
        pkg = cfg.get("package", "").replace(".", "/")
        for bucket in ("mixins", "client", "server"):
            for cls in cfg.get(bucket, []):
                full = f"{pkg}/{cls.replace('.', '/')}.class"
                assert full in files, f"Missing mixin class {full} referenced by {cfg_name}"
                checked_mixins += 1

print(f"PACKAGE124 PASS entries={len(files)} json={len(data)} changed={len(changed)} mixins_verified={checked_mixins} civic=25/25 sha256={digest(jar)}", flush=True)

# 3. JVM_LINK + JVM_FRAME_AUDIT (-Xverify:all) + AntiCheatCheck113 + AntiCheatCheck124
out = root / "verify124"
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", str(root / "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar")))
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next((root / "lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
pe_dir = Path(r"D:\Desktop\Copimine\sentational-fix-2912\qa115-prod-mods")
extra_cp = [extra]
if pe_dir.is_dir():
    for pe_jar in sorted(pe_dir.glob("inspect-*.jar")):
        extra_cp.append(pe_jar)
    for g_jar in sorted(pe_dir.glob("grimac*.jar")):
        extra_cp.append(g_jar)
libs = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [jar, root / "map74/client-api.jar", out, voice, *extra_cp, *libs]))

subprocess.run([
    JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
    str(root / "r105/tests/VerifyClasses.java"),
    str(root / "r105/FrameAudit.java"),
    str(root / "r113/tests/AntiCheatCheck113.java"),
    str(root / "r124/tests/AntiCheatCheck124.java"),
], check=True)

for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, test, str(jar)], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.fabric.anticheat.AntiCheatCheck113", str(jar)], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.fabric.anticheat.AntiCheatCheck124", str(jar)], check=True)

print("VERIFY_R124_STATIC PASS", flush=True)
