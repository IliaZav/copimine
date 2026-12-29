"""Full R110 static + bytecode + frame + contract + panel verification suite."""
from pathlib import Path
import ast, hashlib, json, os, re, subprocess, zipfile

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

jar = Path("CopiMine-R110-26.4.jar")
base = Path("release109/CopiMine-R109-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R109-26.4.jar")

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
    assert mod["custom"]["copimine:command_revision"] == "R110"
    changed = [n for n in files if n not in orig.NameToInfo or z.read(n) != orig.read(n)]
    for n in changed:
        assert (n.startswith("me/copimine/") and n.endswith(".class")) or n == "fabric.mod.json", n
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(MapTrial|LaneWalker|Hands105|BrewLabTrial|NativePhaseThreeTrial|BrewMeshCheck|CivicBridgeTest|FullBridgeTrial|PersonalWaveReviewServer|MatrixHeadless|BytecodeCheck|AntiCheatCheck|AntiCheatTrial|AdminHubTrial107|BrewUpgradeTrial107|SignedAdminTrial)[$.])", name), name
print(f"PACKAGE110 PASS {len(files)} entries {len(data)} JSON {len(changed)} changed; civic 25/25; assets identical; sha256 {digest(jar)}", flush=True)

# 2. JVM_LINK + JVM_FRAME_AUDIT (-Xverify:all)
out = Path("verify110")
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"))
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next(Path("lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [jar, "map74/client-api.jar", out, voice, extra, *libs]))
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
                "r105/tests/VerifyClasses.java", "r105/FrameAudit.java"], check=True)
for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, test, str(jar)], check=True)

# 3. Verify BrewLabModule visibility for BranchSlots
javap_out = subprocess.check_output([str(JDK25_BIN / "javap.exe"), "-p", "-cp", str(jar), "me.copimine.fabric.brew.BrewLabModule"], text=True)
assert "void broadcastStill(" in javap_out and "private void broadcastStill(" not in javap_out
assert "void sendEvent(" in javap_out and "private void sendEvent(" not in javap_out
print("BREW_VISIBILITY_FIX PASS broadcastStill=package sendEvent=package", flush=True)

# 4. Run R110 Panel Contract (5 widths, 8+7 tabs, confirm/cancel/disconnect/gate/UUID/appeals approve+reject!)
src = "\n".join([
    Path("r109/client/me/copimine/client/admin/WorkshopScreen.java").read_text(encoding="utf-8"),
    Path("r110/client/me/copimine/client/admin/AdminHubScreen.java").read_text(encoding="utf-8"),
    Path("r109/client/me/copimine/fabric/dungeon/BuilderScreen.java").read_text(encoding="utf-8"),
])
panel_py = Path("r109/tests/panel_contract.py").read_text(encoding="utf-8")
panel_py = panel_py.replace(
    'root=Path(__file__).resolve().parents[1]',
    'root=Path(r"D:\\Desktop\\Copimine\\event-2612\\r109")',
)
panel_py = panel_py.replace(
    'src="\\n".join(next((root/"client").rglob(c+".java")).read_text(encoding="utf-8") for c in ["WorkshopScreen","AdminHubScreen","BuilderScreen"])',
    'src="\\n".join([Path("r109/client/me/copimine/client/admin/WorkshopScreen.java").read_text(encoding="utf-8"), Path("r110/client/me/copimine/client/admin/AdminHubScreen.java").read_text(encoding="utf-8"), Path("r109/client/me/copimine/fabric/dungeon/BuilderScreen.java").read_text(encoding="utf-8")])',
)
tmp_panel = out / "panel_contract110.py"
tmp_panel.write_text(panel_py, encoding="utf-8")
subprocess.run(["python", str(tmp_panel)], check=True)
print("VERIFY_R110_STATIC PASS", flush=True)
