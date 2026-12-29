"""JDK 25. Unified CopiMine R106 builder on top of published CopiMine-R105.jar.
Includes:
  - R106 modular brewing (arbitrary casings, separated masonry flues, valves, spouts)
  - Boss Phase IV grand specials upgrade, fast admin commands, & full-arena EventMusic engine
  - 4 composer master boss phase tracks (Vorbis OGG)
  - Custom CopiMine TAB overlay + silver pixel-art logo
  - Login screen live Win32 keyboard layout & Caps Lock (JNA)
  - Hardened Anti-Cheat (Supreme Admins unbannable + Freecam allowed + severe-cheat kick,
    low-CPU BadPackets/Blink checks, 60s behavior timeline & opt-in appeal dossiers, launcher 2.0.15)
"""
import hashlib, json, os, subprocess, tempfile, zipfile
from pathlib import Path

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"
JAVA = str(JDK25_BIN / "java.exe") if (JDK25_BIN / "java.exe").is_file() else "java"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path("CopiMine-R105.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "c7dbbcc6f2dacd1a7e509e206c4251f9c20c6bfc0401e862668ee51711a7f2e7"
target = Path("CopiMine-R106.jar")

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

    # 3. Compile and run Bind106 ASM binder onto CopiMine-R105.jar
    subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", str(tools_out),
                    "-cp", os.pathsep.join(map(str, libs)), str(src / "tools/Bind106.java")], check=True)
    subprocess.run([JAVA, "-cp", os.pathsep.join(map(str, [tools_out, *libs])),
                    "Bind106", str(base), str(out)], check=True)

    files = {p.relative_to(out).as_posix(): (p.read_bytes(), zipfile.ZIP_DEFLATED) for p in out.rglob("*.class")}
    assert files and all(k.startswith("me/copimine/") for k in files)

    # 4. Collect R106 mixin configs & assets (composer tracks + silver TAB logo)
    res_dir = src / "resources"
    if res_dir.is_dir():
        for p in sorted(res_dir.rglob("*")):
            if p.is_file():
                rel = p.relative_to(res_dir).as_posix()
                files[rel] = (p.read_bytes(), zipfile.ZIP_DEFLATED)

    assets_dir = src / "assets"
    if assets_dir.is_dir():
        for p in sorted(assets_dir.rglob("*")):
            if p.is_file():
                rel = "assets/" + p.relative_to(assets_dir).as_posix()
                comp = zipfile.ZIP_STORED if p.suffix.lower() in (".ogg", ".png") else zipfile.ZIP_DEFLATED
                files[rel] = (p.read_bytes(), comp)

    # 5. Update fabric.mod.json cleanly to register R106 mixins & revision tags
    with zipfile.ZipFile(base) as old:
        mod_json = json.loads(old.read("fabric.mod.json").decode("utf-8"))
        mixins = mod_json.setdefault("mixins", [])
        r106_mixins = [
            {"config": "copimine.r106.server.mixins.json", "environment": "server"},
            {"config": "copimine.r106.client.mixins.json", "environment": "client"},
        ]
        existing_cfgs = {m if isinstance(m, str) else m.get("config") for m in mixins}
        for m in r106_mixins:
            if m["config"] not in existing_cfgs:
                mixins.append(m)
        custom = mod_json.setdefault("custom", {})
        custom["copimine:factory_revision"] = "R106"
        custom["copimine:event_revision"] = "R106"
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
