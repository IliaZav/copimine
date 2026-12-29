"""Compile CopiMine R114 (Brewing + Boss Phase III & IV Visual/Animation/Cinematic/Logic Polish) on top of verified CopiMine-R113-26.4.jar."""
from pathlib import Path
import tempfile, hashlib, zipfile, subprocess, os, sys, json

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"

src = Path(__file__).resolve().parent
root = Path(os.environ.get("COPIMINE_LAB_ROOT", str(src.parent))).resolve()
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("release113/CopiMine-R113-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R113-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "55d3a6b0eb214910755469067f04e333f561e9353f73c64415d03de00c192820"

target = Path(os.environ.get("COPIMINE_R114_OUTPUT", "CopiMine-R114-26.4.jar")).resolve()
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        cp = [work, base, *(["map74/client-api.jar"] if folder == "client" else []), *libs]
        subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", work,
                        "-cp", os.pathsep.join(map(str, cp)), *sorted((src / folder).rglob("*.java"))], check=True)
    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}

    for expected in (
        "me/copimine/fabric/brew/BrewLabModule.class",
        "me/copimine/fabric/brew/BrewGolemManager.class",
        "me/copimine/client/brew/BrewLabClient.class",
        "me/copimine/client/brew/WorkerMotion.class",
        "me/copimine/fabric/event/CalderaDuel.class",
        "me/copimine/fabric/event/ForgeChains.class",
        "me/copimine/fabric/event/KilnPlate.class",
        "me/copimine/fabric/event/RaidHands.class",
        "me/copimine/fabric/event/AbyssalSpecials.class",
        "me/copimine/fabric/event/RiftEffects.class",
        "me/copimine/fabric/event/EventAdminCommands.class",
        "me/copimine/client/PhaseFourMotion.class",
        "me/copimine/client/LivingGrip.class",
        "me/copimine/client/PhaseFourSpectacle.class",
        "me/copimine/client/AbyssalSpecialRenderer.class",
    ):
        assert expected in files, f"Missing compiled class: {expected}"

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json"))
        meta.setdefault("custom", {})["copimine:command_revision"] = "R114"
        meta["custom"]["copimine:event_revision"] = "R114"
        meta["custom"]["copimine:brew_revision"] = "R114"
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
