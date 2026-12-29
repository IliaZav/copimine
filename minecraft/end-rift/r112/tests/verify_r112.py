"""Full R112 static + bytecode + frame + panel + Phase IV R112 contract + all 14 legacy contracts verification suite."""
from pathlib import Path
import ast, hashlib, json, os, re, subprocess, zipfile

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

jar = Path("CopiMine-R112-26.4.jar")
base = Path("release111/CopiMine-R111-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R111-26.4.jar")

def digest(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()

# 1. Package & 25/25 R76 civic class identity audit
raw = ast.parse(Path("r105/build_r102.py").read_text(encoding="utf-8"))
names = next(ast.literal_eval(n.value) for n in raw.body if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "R76_CIVIC_CLASSES")
assert len(set(names)) == 25
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(base) as orig, zipfile.ZipFile("CopiMine-R76.jar") as civic, zipfile.ZipFile("CopiMine-R79.jar") as brew:
    files = set(z.namelist())
    assert len(files) == len(z.namelist()) >= 3500 and files.issuperset(orig.namelist()) and z.testzip() is None
    for name in names:
        assert civic.read(name) == brew.read(name) == orig.read(name) == z.read(name), name
    data = {name: json.loads(z.read(name).decode("utf-8-sig")) for name in files if name.endswith(".json")}
    mod = data["fabric.mod.json"]
    assert mod["custom"]["copimine:command_revision"] == "R112"
    assert mod["custom"]["copimine:event_revision"] == "R112"
    changed = [n for n in files if n not in orig.NameToInfo or z.read(n) != orig.read(n)]
    for n in changed:
        assert (n.startswith("me/copimine/") and n.endswith(".class")) or n == "fabric.mod.json", n
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(MapTrial|LaneWalker|Hands105|BrewLabTrial|NativePhaseThreeTrial|BrewMeshCheck|CivicBridgeTest|FullBridgeTrial|PersonalWaveReviewServer|MatrixHeadless|BytecodeCheck|AntiCheatCheck|AntiCheatTrial|AdminHubTrial107|BrewUpgradeTrial107|SignedAdminTrial|AdminR111Trial|PhaseFourR112Contract|PhaseFourR112Trial)[$.])", name), name
print(f"PACKAGE112 PASS {len(files)} entries {len(data)} JSON {len(changed)} changed; civic 25/25; assets identical; sha256 {digest(jar)}", flush=True)

# 2. JVM_LINK + JVM_FRAME_AUDIT (-Xverify:all)
out = Path("verify112")
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"))
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next(Path("lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [jar, "map74/client-api.jar", out, voice, extra, *libs]))
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
                "r105/tests/VerifyClasses.java", "r105/FrameAudit.java", "r112/tests/PhaseFourR112Contract.java"], check=True)
for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, test, str(jar)], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.client.PhaseFourR112Contract"], check=True)

# 3. All 14 legacy release contracts against R112
v110 = Path("r110/tests/verify_release110.py").read_text(encoding="utf-8-sig")
v112 = v110.replace("CopiMine-R110-26.4.jar", "CopiMine-R112-26.4.jar").replace("verify110qa", "verify112qa").replace("VERIFY_RELEASE_110", "VERIFY_RELEASE_112")
exec(compile(v112, "verify_release112.py", "exec"), {"__file__": __file__})

# 4. Panel contract across 5 widths using R112 AdminHubScreen
p111 = Path("r111/tests/verify_r111.py").read_text(encoding="utf-8-sig")
panel_start = p111.index("# 3. Full R111 Panel Contract")
panel_code = p111[panel_start:].replace("r111/client/me/copimine/client/admin/AdminHubScreen.java", "r112/client/me/copimine/client/admin/AdminHubScreen.java").replace("PANELS111", "PANELS112").replace("VERIFY_R111_STATIC", "VERIFY_R112_STATIC")
exec(compile(panel_code, "panels112.py", "exec"), {"Path": Path, "re": re, "subprocess": subprocess, "tempfile": __import__("tempfile"), "JAVAC": JAVAC, "JAVA": JAVA})
