from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import zipfile

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

R83_SHA256 = "2d4c66f567ac82c65e2cd039c9b371bf0fbc2c603d438961854636d7ddb6de6a"
R76_SHA256 = "38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f"
GAME_JAR_SHA1 = "4c2bf9e253762186ec9d85a4583ace96caa2a82e"
ZIP_TIME = (2026, 12, 27, 0, 0, 0)

R76_CIVIC_CLASSES = (
    "me/copimine/fabric/election/CivicStateStore$OpRecord.class",
    "me/copimine/fabric/election/CivicStateStore$Persisted.class",
    "me/copimine/fabric/election/CivicStateStore$Receipt.class",
    "me/copimine/fabric/election/CivicStateStore.class",
    "me/copimine/fabric/election/ElectionModule$VoteReceipt.class",
    "me/copimine/fabric/election/CivicSiteRoutes.class",
    "me/copimine/fabric/election/ElectionLedger$Data.class",
    "me/copimine/fabric/election/ElectionLedger$Decision.class",
    "me/copimine/fabric/election/ElectionLedger$Entry.class",
    "me/copimine/fabric/election/ElectionLedger$Mandate.class",
    "me/copimine/fabric/election/ElectionLedger$Operation.class",
    "me/copimine/fabric/election/ElectionLedger$Reply.class",
    "me/copimine/fabric/election/ElectionLedger$Request.class",
    "me/copimine/fabric/election/ElectionLedger$Round.class",
    "me/copimine/fabric/election/ElectionLedger$Tally.class",
    "me/copimine/fabric/election/ElectionLedger$View.class",
    "me/copimine/fabric/election/ElectionLedger.class",
    "me/copimine/fabric/election/ElectionModule$1.class",
    "me/copimine/fabric/election/ElectionModule$BridgeReply.class",
    "me/copimine/fabric/election/ElectionModule$History.class",
    "me/copimine/fabric/election/ElectionModule$Phase.class",
    "me/copimine/fabric/election/ElectionModule.class",
    "me/copimine/fabric/platform/NativeSiteModule$Receipt.class",
    "me/copimine/fabric/platform/NativeSiteModule$Result.class",
    "me/copimine/fabric/platform/NativeSiteModule.class",
)

def sha256_file(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()

def sha1_file(p: Path) -> str:
    return hashlib.sha1(p.read_bytes()).hexdigest()

base = Path(__file__).resolve().parents[1]
os.chdir(base)
jar = base / "CopiMine-R83.jar"
api = Path("map74/client-api.jar")
assert sha256_file(jar) == R83_SHA256
assert sha256_file(Path("CopiMine-R76.jar")) == R76_SHA256
assert sha1_file(api) == GAME_JAR_SHA1

cp_jars = [str(jar), str(api)] + [str(p) for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
qa_dir = Path("r84/qa")
out_dir = Path("classes84")
if out_dir.exists():
    shutil.rmtree(out_dir)
qa_dir.mkdir(parents=True, exist_ok=True)
out_dir.mkdir(parents=True, exist_ok=True)

cp = os.pathsep.join(cp_jars)
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(qa_dir), "r84/FixOverloadFrames.java", "r84/FrameAudit.java"], check=True)
subprocess.run([JAVA, "-cp", f"{qa_dir}{os.pathsep}{cp}", "FixOverloadFrames", str(jar), str(out_dir)], check=True)

overlay = {p.relative_to(out_dir).as_posix(): p for p in sorted(out_dir.rglob("*.class"))}
assert list(overlay.keys()) == ["me/copimine/client/OverloadSceneRenderer.class"]

target = Path("CopiMine-R84.jar")
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target, "w") as dst:
    for n in z.namelist():
        data = overlay[n].read_bytes() if n in overlay else z.read(n)
        dst.writestr(zipfile.ZipInfo(n, ZIP_TIME), data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=7)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target) as dst, zipfile.ZipFile("CopiMine-R76.jar") as ref:
    assert z.namelist() == dst.namelist()
    assert all(z.read(n) == ref.read(n) == dst.read(n) for n in R76_CIVIC_CLASSES)
    assert all(z.read(n) == dst.read(n) for n in z.namelist() if n not in overlay)
    print("R84", sha256_file(target), "entries", len(dst.namelist()), "overlay", len(overlay), "civic=25/25")

# Strict JVM §4.10.1.4 StackMapTable audit on the finished R84 JAR!
cp84 = os.pathsep.join([str(target)] + cp_jars[1:])
subprocess.run([JAVA, "-cp", f"{qa_dir}{os.pathsep}{cp84}", "FrameAudit", str(target)], check=True)

Path("release84").mkdir(exist_ok=True)
Path("release84/overlay.txt").write_text("".join(n + "\n" for n in sorted(overlay)))
