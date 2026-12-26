from pathlib import Path
import hashlib
import io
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
JAVA = str(JDK25_BIN / "java.exe")
JAR = str(JDK25_BIN / "jar.exe")

R78_SHA256 = "22326fcd499eb201b4e520d612e4ac26fc5c638d01bd90f2f5aef2745165e725"
R76_SHA256 = "38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f"
CLIENT_API_SHA1 = "4c2bf9e253762186ec9d85a4583ace96caa2a82e"
ZIP_TIME = (2026, 12, 27, 0, 0, 0)

ALLOWED_ASSET_PREFIXES = ("assets/copimine/", "assets/copimineclient/")
ALLOWED_ASSET_EXTS = (".json", ".fsh", ".vsh", ".png")
FORBIDDEN_CIVIC_PREFIXES = (
    "me/copimine/fabric/election/",
    "me/copimine/fabric/platform/NativeSiteModule",
)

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

FORBIDDEN_TEST_NAMES = (
    "NativePhaseThreeTrial",
    "FullBridgeTrial",
    "MapTrial",
    "RouteTrial",
    "CivicBridgeTest",
    "VerifyMotion",
    "WaveCold",
    "BrewLabTrial",
)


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


def main() -> None:
    base = Path(__file__).resolve().parents[1]
    os.chdir(base)

    ver = subprocess.run([JAVA, "-version"], capture_output=True, text=True, check=True)
    print("JDK:", (ver.stdout + ver.stderr).strip().splitlines()[0])

    r78 = (base / "CopiMine-R78.jar").resolve()
    r76 = (base / "CopiMine-R76.jar").resolve()
    client_api = (base / "map74/client-api.jar").resolve()
    assert sha256_file(r78) == R78_SHA256, f"Unexpected R78 SHA: {sha256_file(r78)}"
    assert sha256_file(r76) == R76_SHA256, f"Unexpected R76 SHA: {sha256_file(r76)}"
    assert sha1_file(client_api) == CLIENT_API_SHA1, f"Unexpected client-api SHA-1: {sha1_file(client_api)}"

    lab = base / "lab"
    cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

    out = base / "classes79"
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)

    tools = base / "tools79-classes"
    if tools.exists():
        shutil.rmtree(tools)
    tools.mkdir(parents=True)

    # 1. Compile server/shared sources
    src_files = sorted(Path("r79/src").rglob("*.java"))
    print(f"Compiling {len(src_files)} R79 server/shared sources...")
    compile_java(src_files, out, r78, cp)

    # 2. Compile client sources (BrewLabClient, BrewSteamState, shader mixins)
    client_files = sorted(Path("r79/client").rglob("*.java"))
    print(f"Compiling {len(client_files)} R79 client sources...")
    compile_java(client_files, out, r78, cp, extra=[out, client_api])

    # 3. Surgical ASM patch on Laboratory.lambda$register$6
    patch_cp = os.pathsep.join(map(str, [tools, out, r78, client_api, *cp]))
    print("Compiling & running LabPatch...")
    compile_java([Path("r79/LabPatch.java")], tools, r78, cp, extra=[out, client_api])
    subprocess.run([JAVA, "-cp", patch_cp, "LabPatch", str(r78), str(out)], check=True)

    # 4. Collect overlays
    class_overlay = {p.relative_to(out).as_posix(): p.read_bytes() for p in sorted(out.rglob("*.class"))}
    assert class_overlay, "No compiled classes in classes79/"
    asset_overlay: dict[str, bytes] = {}
    assets_root = Path("r79/assets")
    if assets_root.is_dir():
        for p in sorted(assets_root.rglob("*")):
            if not p.is_file():
                continue
            rel = f"assets/{p.relative_to(assets_root).as_posix()}"
            assert rel.startswith(ALLOWED_ASSET_PREFIXES), f"Forbidden asset path: {rel}"
            assert p.suffix.lower() in ALLOWED_ASSET_EXTS, f"Forbidden asset ext: {rel}"
            raw = p.read_bytes()
            if p.suffix.lower() == ".json":
                json.loads(raw.decode("utf-8"))
            asset_overlay[rel] = raw

    mixin_cfg_name = "copimine.brewing.client.mixins.json"
    mixin_cfg_raw = Path(f"r79/{mixin_cfg_name}").read_bytes()
    json.loads(mixin_cfg_raw.decode("utf-8"))

    # Update fabric.mod.json cleanly to register BrewWire$Init, BrewLabModule, BrewLabClient, and mixin config
    with zipfile.ZipFile(r78) as z:
        meta = json.loads(z.read("fabric.mod.json").decode("utf-8"))
    for scope, entry in (
        ("main", "me.copimine.fabric.brew.BrewWire$Init"),
        ("server", "me.copimine.fabric.brew.BrewLabModule"),
        ("client", "me.copimine.client.brew.BrewLabClient"),
    ):
        if entry not in meta["entrypoints"][scope]:
            meta["entrypoints"][scope].append(entry)
    mixin_entry = {"config": mixin_cfg_name, "environment": "client"}
    if not any((x == mixin_cfg_name or (isinstance(x, dict) and x.get("config") == mixin_cfg_name)) for x in meta["mixins"]):
        meta["mixins"].append(mixin_entry)
    meta_raw = (json.dumps(meta, ensure_ascii=False, indent=2) + "\n").encode("utf-8")

    overlay: dict[str, bytes] = {
        **class_overlay,
        **asset_overlay,
        mixin_cfg_name: mixin_cfg_raw,
        "fabric.mod.json": meta_raw,
    }

    for n in class_overlay:
        assert not n.startswith(FORBIDDEN_CIVIC_PREFIXES), f"FORBIDDEN civic modification: {n}"
        assert not any(t in n for t in FORBIDDEN_TEST_NAMES), f"FORBIDDEN test class: {n}"

    # 5. Write CopiMine-R79.jar
    target = base / "CopiMine-R79.jar"
    with zipfile.ZipFile(r78) as z, zipfile.ZipFile(target, "w") as dest:
        names = z.namelist() + sorted(set(overlay) - set(z.namelist()))
        for n in names:
            data = overlay[n] if n in overlay else z.read(n)
            dest.writestr(zipfile.ZipInfo(n, ZIP_TIME), data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=7)

    # 6. Strict verification vs R78 and R76
    with zipfile.ZipFile(r78) as z78, zipfile.ZipFile(r76) as z76, zipfile.ZipFile(target) as d:
        assert d.testzip() is None, "Corrupt zip!"
        names_d = d.namelist()
        set_d = set(names_d)
        assert len(names_d) == len(set_d), "Duplicate zip entries!"
        changed = sorted(n for n in z78.namelist() if z78.read(n) != d.read(n))
        added = sorted(set_d - set(z78.namelist()))
        assert set(changed + added) <= set(overlay), "Unexpected entry changed/added!"
        for n in R76_CIVIC_CLASSES:
            assert d.read(n) == z76.read(n) == z78.read(n), f"Civic class changed: {n}"
        for n in set_d:
            assert not any(t in n for t in FORBIDDEN_TEST_NAMES), f"Test class leaked: {n}"
        print(f"Changed ({len(changed)}):", changed)
        print(f"Added ({len(added)}):", len(added), "entries")
        for n in added:
            print("  +", n)
        print("Verified 25/25 R76 civic/platform classes byte-identical to R76 & R78.")

    sha = sha256_file(target)
    size = target.stat().st_size
    print(f"CopiMine-R79.jar size={size} sha256={sha}")

    release_dir = base / "release79"
    release_dir.mkdir(parents=True, exist_ok=True)
    release_jar = release_dir / "CopiMine-0.15.2-rift-R79-26.4.jar"
    shutil.copy2(target, release_jar)
    assert sha256_file(release_jar) == sha
    rel_json = release_dir / "release.json"
    rel_meta = {
        "version": "0.15.2-rift-r79",
        "filename": release_jar.name,
        "old": R78_SHA256,
        "sha": sha,
        "notes": "Ванильная многоблочная варка: свободные котлы 1–9, медные трубы до 24 блоков, 3D-вентиль и манометр, вытяжка/подводный сброс, сменные модули (бочка с выдержкой I–III, лоток порошка, сушилка, пресс таблеток), Room Merge на 20+ установок, клиентский пар/налёт, шейдер lab_steam.fsh и перегрев до взрыва 5 ТНТ.",
    }
    rel_json.write_text(json.dumps(rel_meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"Staged {release_jar} + {rel_json}")


if __name__ == "__main__":
    main()
