"""Full R114 static + bytecode + frame + AntiCheatCheck113 + PhaseFourR112Contract + R114PolishContract + all 14 legacy contracts verification suite."""
from pathlib import Path
import ast, hashlib, json, os, re, subprocess, zipfile

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

jar = Path("CopiMine-R114-26.4.jar")
base = Path("release113/CopiMine-R113-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R113-26.4.jar")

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
    assert mod["custom"]["copimine:command_revision"] == "R114"
    assert mod["custom"]["copimine:event_revision"] == "R114"
    assert mod["custom"]["copimine:brew_revision"] == "R114"
    changed = [n for n in files if n not in orig.NameToInfo or z.read(n) != orig.read(n)]
    for n in changed:
        assert (n.startswith("me/copimine/") and n.endswith(".class")) or n == "fabric.mod.json", n
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(MapTrial|LaneWalker|Hands105|BrewLabTrial|NativePhaseThreeTrial|BrewMeshCheck|CivicBridgeTest|FullBridgeTrial|PersonalWaveReviewServer|MatrixHeadless|BytecodeCheck|AntiCheatCheck|AntiCheatCheck113|AntiCheatTrial|AntiCheatTrial113|AdminHubTrial107|BrewUpgradeTrial107|SignedAdminTrial|AdminR111Trial|PhaseFourR112Contract|PhaseFourR112Trial|R114PolishContract)[$.])", name), name
print(f"PACKAGE114 PASS {len(files)} entries {len(data)} JSON {len(changed)} changed; civic 25/25; assets identical; sha256 {digest(jar)}", flush=True)

# 2. JVM_LINK + JVM_FRAME_AUDIT (-Xverify:all) + AntiCheatCheck113 + PhaseFourR112Contract + R114PolishContract
out = Path("verify114")
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"))
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next(Path("lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [jar, "map74/client-api.jar", out, voice, extra, *libs]))
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
                "r105/tests/VerifyClasses.java", "r105/FrameAudit.java",
                "r113/tests/AntiCheatCheck113.java", "r112/tests/PhaseFourR112Contract.java",
                "r114/tests/R114PolishContract.java"], check=True)
for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, test, str(jar)], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.fabric.anticheat.AntiCheatCheck113", str(jar)], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.client.PhaseFourR112Contract"], check=True)
subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, "me.copimine.client.R114PolishContract"], check=True)

# 3. All 14 legacy release contracts against R114 (including NEW r114 BrewLabClient in InstrumentCpu!)
v110 = Path("r110/tests/verify_release110.py").read_text(encoding="utf-8-sig")
v114 = (v110
    .replace("CopiMine-R110-26.4.jar", "CopiMine-R114-26.4.jar")
    .replace("r107/client/me/copimine/client/brew/BrewLabClient.java", "r114/client/me/copimine/client/brew/BrewLabClient.java")
    .replace("verify110qa", "verify114qa")
    .replace("VERIFY_RELEASE_110", "VERIFY_RELEASE_114"))
exec(compile(v114, "verify_release114.py", "exec"), {"__file__": __file__})
print("VERIFY_R114_STATIC PASS", flush=True)
