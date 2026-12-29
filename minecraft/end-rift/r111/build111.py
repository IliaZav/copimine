"""Compile CopiMine R111 on top of exact verified CopiMine-R110-26.4.jar:
  - NarcoticsAdminApi: clear/detox/apply real narcotic trips, GLSL shaders, VoiceChat DSP, tolerance, and give drug items into hand
  - AdminPrankEngine: 14 complex multi-stage non-destructive pranks + 15 native PrankScenes + instant stop & attribute restore
  - AdminHubServer & AdminHubScreen: 6 deep Player Card sub-tabs (Помощь, Предметы [43 artifacts + kits + hand delivery],
    Вещества [12 trips + clear + detox], Приколы [29 total], Режимы [scale/speed/gravity/godmode/glow/nv], Санкции)
"""
from pathlib import Path
import tempfile, hashlib, zipfile, subprocess, os, sys, json

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("release110/CopiMine-R110-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R110-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "7139e904415dfad43a99957256759378baa4daf692fc492e92ad14ba6ac3e08a"

target = Path("CopiMine-R111-26.4.jar")
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        cp = [work, base, *(["map74/client-api.jar"] if folder == "client" else []), *libs]
        subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", work,
                        "-cp", os.pathsep.join(map(str, cp)), *sorted((src / folder).rglob("*.java"))], check=True)
    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}
    assert "me/copimine/fabric/narcotics/NarcoticsAdminApi.class" in files
    assert "me/copimine/fabric/admin/AdminPrankEngine.class" in files
    assert "me/copimine/fabric/admin/AdminHubServer.class" in files
    assert "me/copimine/client/admin/AdminHubScreen.class" in files

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json"))
        meta.setdefault("custom", {})["copimine:command_revision"] = "R111"
        meta["custom"]["copimine:admin_hub"] = "R111"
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
