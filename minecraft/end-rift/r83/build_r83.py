from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import sys
import zipfile

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file() or not (JDK25_BIN / "jar.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

os.environ["JAVA_HOME"] = str(JDK25_BIN.parent)
os.environ["PATH"] = f"{JDK25_BIN}{os.pathsep}{os.environ.get('PATH', '')}"

JAVAC = str(JDK25_BIN / "javac.exe")
JAR = str(JDK25_BIN / "jar.exe")

R82_SHA256 = "af261a576387de1dd7ed26c92a5e254f8aeb5d1fd0924c6944bbb2a1e12a0680"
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

FORBIDDEN_PREFIXES = (
    "me/copimine/fabric/election/",
    "me/copimine/fabric/platform/NativeSiteModule",
)
FORBIDDEN_TESTS = ("BrewLabTrial", "BrewMeshCheck", "NativePhaseThreeTrial", "CivicBridgeTest")


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def sha1_file(path: Path) -> str:
    return hashlib.sha1(path.read_bytes()).hexdigest()


def compile_java(files, output: Path, base_jar: Path, cp, extra=()) -> None:
    files = [str(f) for f in sorted(files)]
    if not files:
        return
    output.mkdir(parents=True, exist_ok=True)
    classpath = os.pathsep.join(map(str, [*extra, base_jar, *cp]))
    subprocess.run(
        [JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", classpath, "-d", str(output), *files],
        check=True,
    )


base = Path(__file__).resolve().parents[1]
os.chdir(base)
jar = base / "CopiMine-R82.jar"
api = Path("map74/client-api.jar")
assert sha256_file(jar) == R82_SHA256, f"R82 SHA mismatch: {sha256_file(jar)}"
assert sha256_file(Path("CopiMine-R76.jar")) == R76_SHA256
assert sha1_file(api) == GAME_JAR_SHA1
cp = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

out = Path("classes83")
if out.exists():
    shutil.rmtree(out)

# Only recompile brew server & client classes cleanly on top of verified R82!
brew_src = list(Path("r83/src/me/copimine/fabric/brew").glob("*.java"))
brew_cli = list(Path("r83/client/me/copimine/client/brew").rglob("*.java"))
compile_java(brew_src, out, jar, cp)
compile_java(brew_cli, out, jar, cp, extra=[out, api])

target = Path("CopiMine-R83.jar")
overlay = {p.relative_to(out).as_posix(): p for p in sorted(out.rglob("*.class"))}
assert not any(k.startswith(FORBIDDEN_PREFIXES) or any(t in k for t in FORBIDDEN_TESTS) for k in overlay)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target, "w") as dst:
    for n in z.namelist() + sorted(set(overlay) - set(z.namelist())):
        data = overlay[n].read_bytes() if n in overlay else z.read(n)
        dst.writestr(zipfile.ZipInfo(n, ZIP_TIME), data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=7)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target) as dst, zipfile.ZipFile("CopiMine-R76.jar") as ref:
    assert set(z.namelist()) | set(overlay) == set(dst.namelist())
    assert len(R76_CIVIC_CLASSES) == 25 and all(z.read(n) == ref.read(n) == dst.read(n) for n in R76_CIVIC_CLASSES)
    assert all(z.read(n) == dst.read(n) for n in z.namelist() if n not in overlay)
    print("R83", sha256_file(target), "entries", len(dst.namelist()), "overlay", len(overlay), "civic=25/25")

Path("release83").mkdir(exist_ok=True)
Path("release83/overlay.txt").write_text("".join(n + "\n" for n in sorted(overlay)))
