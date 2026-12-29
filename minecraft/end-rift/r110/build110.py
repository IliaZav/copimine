"""Compile surgical R110 fixes on top of exact verified CopiMine-R109-26.4.jar:
  - BrewLabModule: restore package-private visibility on broadcastStill & sendEvent (fixes BranchSlots IllegalAccessError!)
  - AdminHubServer & AdminHubScreen: direct in-game Approve/Reject on Anti-Cheat Appeals + whitelist reload & Spark profiler tools
"""
from pathlib import Path
import tempfile, hashlib, zipfile, subprocess, os, sys, json

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("release109/CopiMine-R109-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R109-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "963141d9a5341dc80dc3914d883a1b99be11eea7d1bb6e9e0897f480f474792a"

target = Path("CopiMine-R110-26.4.jar")
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        cp = [work, base, *(["map74/client-api.jar"] if folder == "client" else []), *libs]
        subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", work,
                        "-cp", os.pathsep.join(map(str, cp)), *sorted((src / folder).rglob("*.java"))], check=True)
    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}
    assert "me/copimine/fabric/brew/BrewLabModule.class" in files
    assert "me/copimine/fabric/admin/AdminHubServer.class" in files
    assert "me/copimine/client/admin/AdminHubScreen.class" in files

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json"))
        meta.setdefault("custom", {})["copimine:command_revision"] = "R110"
        meta["custom"]["copimine:factory_revision"] = "R110"
        files["fabric.mod.json"] = json.dumps(meta, ensure_ascii=False, indent=2).encode("utf-8")
        for i in old.infolist():
            if i.filename in files:
                zi = zipfile.ZipInfo(i.filename, (2026, 12, 29, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                new.writestr(zi, files.pop(i.filename), compress_type=zipfile.ZIP_DEFLATED)
            else:
                new.writestr(i, old.read(i))
        for k in sorted(files):
            zi = zipfile.ZipInfo(k, (2026, 12, 29, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            new.writestr(zi, files[k], compress_type=zipfile.ZIP_DEFLATED)
        new.comment = old.comment
    target.with_suffix(".partial").replace(target)

print(target, hashlib.sha256(target.read_bytes()).hexdigest(), f"({target.stat().st_size / 1048576:.2f} MB)")
