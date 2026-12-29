"""JDK 25. Unified CopiMine R107 builder on top of verified CopiMine-R106.jar.
Includes:
  - Unified In-Game Admin Hub GUI (/cmadmin, /admin, /cmworld, /cmhub) with 7 tabs & ItemStack icons
  - 24/7 Authenticated Website -> Fabric Server Console & Live Telemetry Bridge (no fake bot needed)
  - Brewing Visual & Mechanical Polish:
      * Thinner assembled copper pipes (3.5px straight, 4.5px junctions + flange collars)
      * Redesigned industrial exhaust flue/chimney (7.6px duct + riveted collars + 4-post rain-hood cowl)
      * Custom industrial rotary pipe shutoff valves (bolted body + 90 deg emerald/crimson T-handle)
      * Casing-mounted barometers & steam relief valves working on ANY face of boiler/module casings (incl. masonry & top faces!)
"""
import hashlib, json, os, subprocess, tempfile, zipfile
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"
JAVA = str(JDK25_BIN / "java.exe") if (JDK25_BIN / "java.exe").is_file() else "java"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path("release106/CopiMine-0.15.2-rift-R106-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R106.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "a1f0b246bad8955cba8e2192ee0e55963909693f056a900bd431cefb6b696ed3"
target = Path("CopiMine-R107.jar")

libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
extra_client = [p for p in (Path("map74/client-api.jar"), Path("isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar")) if p.is_file()]

with tempfile.TemporaryDirectory() as work:
    out = Path(work) / "classes"
    tools_out = Path(work) / "tools"
    out.mkdir()
    tools_out.mkdir()

    # 1. Compile server/common sources
    server_sources = sorted((src / "src").rglob("*.java"))
    cp_server = [out, base, *libs]
    subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", str(out),
                    "-cp", os.pathsep.join(map(str, cp_server)), *map(str, server_sources)], check=True)

    # 2. Compile client sources
    client_sources = sorted((src / "client").rglob("*.java"))
    cp_client = [out, base, *extra_client, *libs]
    subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", str(out),
                    "-cp", os.pathsep.join(map(str, cp_client)), *map(str, client_sources)], check=True)

    # 3. Compile and run Bind107 ASM binder onto CopiMine-R106.jar
    subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", str(tools_out),
                    "-cp", os.pathsep.join(map(str, libs)), str(src / "tools/Bind107.java")], check=True)
    subprocess.run([JAVA, "-cp", os.pathsep.join(map(str, [tools_out, *libs])),
                    "Bind107", str(base), str(out)], check=True)

    files = {p.relative_to(out).as_posix(): (p.read_bytes(), zipfile.ZIP_DEFLATED) for p in out.rglob("*.class")}
    assert files and all(k.startswith("me/copimine/") for k in files)

    # 4. Update fabric.mod.json revision tags cleanly (preserving all R106 mixins!)
    with zipfile.ZipFile(base) as old:
        mod_json = json.loads(old.read("fabric.mod.json").decode("utf-8"))
        custom = mod_json.setdefault("custom", {})
        custom["copimine:factory_revision"] = "R107"
        custom["copimine:event_revision"] = "R107"
        custom["copimine:admin_hub"] = "R107"
        files["fabric.mod.json"] = (json.dumps(mod_json, indent=2, ensure_ascii=False).encode("utf-8"), zipfile.ZIP_DEFLATED)

        partial = target.with_suffix(".partial")
        with zipfile.ZipFile(partial, "w") as new:
            for i in old.infolist():
                if i.filename in files:
                    data, comp = files.pop(i.filename)
                    zi = zipfile.ZipInfo(i.filename, (2026, 12, 29, 0, 0, 0))
                    zi.compress_type = comp
                    new.writestr(zi, data, compress_type=comp)
                else:
                    new.writestr(i, old.read(i))
            for k in sorted(files):
                data, comp = files[k]
                zi = zipfile.ZipInfo(k, (2026, 12, 29, 0, 0, 0))
                zi.compress_type = comp
                new.writestr(zi, data, compress_type=comp)
            new.comment = old.comment
        partial.replace(target)

print(target, hashlib.sha256(target.read_bytes()).hexdigest(), f"({target.stat().st_size / 1048576:.2f} MB)")
