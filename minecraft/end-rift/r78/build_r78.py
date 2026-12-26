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

# Prepend JDK 25 to PATH so no subprocess ever hits JDK 21.
os.environ["JAVA_HOME"] = str(JDK25_BIN.parent)
os.environ["PATH"] = f"{JDK25_BIN}{os.pathsep}{os.environ.get('PATH', '')}"

JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")
JAR = str(JDK25_BIN / "jar.exe")

R77_SHA256 = "0afd13456778cfa3dcb6d5f31b29bd436f453c630f59b3704d1ca9e2000963f6"
R76_SHA256 = "38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f"
CLIENT_API_SHA1 = "4c2bf9e253762186ec9d85a4583ace96caa2a82e"
ZIP_TIME = (2026, 12, 26, 0, 0, 0)

ALLOWED_ASSET_PREFIXES = (
    "assets/copimine/",
    "assets/copimineclient/",
)
ALLOWED_ASSET_EXTS = (
    ".json",
    ".fsh",
    ".vsh",
    ".png",
)
FORBIDDEN_ASSET_PATHS = (
    "assets/copimine/blockstates/kiln_wall_breach.json",
)

FORBIDDEN_CIVIC_PREFIXES = (
    "me/copimine/fabric/election/",
    "me/copimine/fabric/platform/NativeSiteModule",
)

# Exact 25 R76 civic/platform classes (5 added + 20 changed vs R75).
R76_CIVIC_CLASSES = (
    # 5 added
    "me/copimine/fabric/election/CivicStateStore$OpRecord.class",
    "me/copimine/fabric/election/CivicStateStore$Persisted.class",
    "me/copimine/fabric/election/CivicStateStore$Receipt.class",
    "me/copimine/fabric/election/CivicStateStore.class",
    "me/copimine/fabric/election/ElectionModule$VoteReceipt.class",
    # 20 changed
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
)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def sha1_file(path: Path) -> str:
    return hashlib.sha1(path.read_bytes()).hexdigest()


def ensure_api_jars(base_jar: Path, lab: Path) -> None:
    api = lab / "api"
    api.mkdir(parents=True, exist_ok=True)
    dungeon = api / "dungeon.jar"
    existing_fabric = list(api.glob("fabric-*.jar"))
    if dungeon.is_file() and existing_fabric:
        return
    with zipfile.ZipFile(base_jar) as z:
        if not dungeon.is_file():
            dungeon.write_bytes(z.read("META-INF/jars/copimine-dungeon-workshop-d16.jar"))
        fabric_entry = next(n for n in z.namelist() if n.startswith("META-INF/jars/fabric-api-"))
        with zipfile.ZipFile(io.BytesIO(z.read(fabric_entry))) as a:
            for n in a.namelist():
                if n.endswith(".jar"):
                    dest = api / Path(n).name
                    if not dest.is_file():
                        dest.write_bytes(a.read(n))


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


def verify_jdk25() -> None:
    res = subprocess.run([JAVA, "-version"], capture_output=True, text=True, check=True)
    ver_out = (res.stdout + "\n" + res.stderr).strip()
    if '"25.' not in ver_out and 'version "25"' not in ver_out:
        raise SystemExit(f"Expected JDK 25, got:\n{ver_out}")
    print("JDK:", ver_out.splitlines()[0])


def collect_asset_overlay(assets_root: Path) -> dict[str, Path]:
    asset_overlay: dict[str, Path] = {}
    if not assets_root.is_dir():
        return asset_overlay
    for p in sorted(assets_root.rglob("*")):
        if not p.is_file():
            continue
        rel = f"assets/{p.relative_to(assets_root).as_posix()}"
        assert rel.startswith(ALLOWED_ASSET_PREFIXES), f"FORBIDDEN asset namespace/path: {rel}"
        assert p.suffix.lower() in ALLOWED_ASSET_EXTS, f"FORBIDDEN asset extension: {rel}"
        assert rel not in FORBIDDEN_ASSET_PATHS, f"FORBIDDEN blockstate/asset override: {rel}"
        if p.suffix.lower() == ".json":
            raw = p.read_bytes()
            try:
                json.loads(raw.decode("utf-8"))
            except Exception as exc:
                raise SystemExit(f"Invalid JSON in asset overlay {rel}: {exc}") from exc
        asset_overlay[rel] = p
    return asset_overlay


def main() -> None:
    base = Path(__file__).resolve().parents[1]
    os.chdir(base)
    verify_jdk25()

    r77 = (base / "CopiMine-R77.jar").resolve()
    assert r77.is_file(), f"Missing base JAR: {r77}"
    actual_r77 = sha256_file(r77)
    assert actual_r77 == R77_SHA256, f"Unexpected R77 SHA-256: {actual_r77}"

    r76 = (base / "CopiMine-R76.jar").resolve()
    assert r76.is_file(), f"Missing reference JAR: {r76}"
    actual_r76 = sha256_file(r76)
    assert actual_r76 == R76_SHA256, f"Unexpected R76 SHA-256: {actual_r76}"

    lab = base / "lab"
    ensure_api_jars(r77, lab)
    cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

    out = base / "classes78"
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)

    tools = base / "tools78-classes"
    if tools.exists():
        shutil.rmtree(tools)
    tools.mkdir(parents=True)

    # 1. Compile r78/src/**/*.java -> classes78/
    src_files = sorted(Path("r78/src").rglob("*.java"))
    print(f"Compiling {len(src_files)} server/shared Java sources...")
    compile_java(src_files, out, r77, cp)

    # 2. Compile r78/client/**/*.java (rglob covers me.copimine.ivlight!) -> classes78/
    client_api = base / "map74/client-api.jar"
    assert client_api.is_file(), f"Missing client API JAR: {client_api}"
    actual_client_sha1 = sha1_file(client_api)
    assert actual_client_sha1 == CLIENT_API_SHA1, f"Unexpected client-api.jar SHA-1: {actual_client_sha1}"
    client_files = sorted(Path("r78/client").rglob("*.java"))
    print(f"Compiling {len(client_files)} client Java sources...")
    compile_java(client_files, out, r77, cp, extra=[out, client_api])

    # 3. Conditionally compile & run R78 bytecode patches against CopiMine-R77.jar -> classes78/
    #    Do NOT re-run R77's DirectorySyncPatch, MotionPatch, BossAnimPatch, or WavePatch.
    patch_cp = os.pathsep.join(map(str, [tools, out, r77, client_api, *cp]))
    for patch_name in ("PhaseThreePatch", "PhaseFourScalePatch", "AnimaticsPatch"):
        patch_src = Path(f"r78/{patch_name}.java")
        if patch_src.is_file():
            print(f"Compiling & running {patch_src}...")
            compile_java([patch_src], tools, r77, cp, extra=[out, client_api])
            subprocess.run([JAVA, "-cp", patch_cp, patch_name, str(r77), str(out)], check=True)

    # 4. Collect classes78/**/*.class and selective r78/assets/** overlay
    class_overlay = {p.relative_to(out).as_posix(): p for p in sorted(out.rglob("*.class"))}
    assert class_overlay, "No compiled classes found in classes78/"
    asset_overlay = collect_asset_overlay(Path("r78/assets"))
    assert not (set(class_overlay) & set(asset_overlay)), "Unexpected overlap between class and asset overlays"
    overlay = {**class_overlay, **asset_overlay}

    for n in class_overlay:
        assert not n.startswith(FORBIDDEN_CIVIC_PREFIXES), f"FORBIDDEN civic/platform class in overlay: {n}"
        assert not any(t in n for t in FORBIDDEN_TEST_NAMES), f"FORBIDDEN test class in overlay: {n}"
    for n in FORBIDDEN_ASSET_PATHS:
        assert n not in overlay, f"FORBIDDEN asset override in overlay: {n}"

    # 5. Overlay onto CopiMine-R77.jar -> CopiMine-R78.jar
    target = base / "CopiMine-R78.jar"
    with zipfile.ZipFile(r77) as z, zipfile.ZipFile(target, "w") as dest:
        names = z.namelist() + sorted(set(overlay) - set(z.namelist()))
        for n in names:
            data = overlay[n].read_bytes() if n in overlay else z.read(n)
            info = zipfile.ZipInfo(n, ZIP_TIME)
            dest.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=7)

    # 6. STRICT SAFETY ASSERTIONS
    with zipfile.ZipFile(r77) as z, zipfile.ZipFile(r76) as z76, zipfile.ZipFile(target) as d:
        assert d.testzip() is None, "Corrupt ZIP entry in CopiMine-R78.jar"
        z_names = set(z.namelist())
        z76_names = set(z76.namelist())
        d_names = set(d.namelist())
        assert z_names | set(overlay) == d_names, "Unexpected archive entry mismatch"
        assert len(d.namelist()) == len(d_names), "Duplicate entries in CopiMine-R78.jar"

        all_changed = sorted(n for n in z.namelist() if z.read(n) != d.read(n))
        all_added = sorted(d_names - z_names)

        assert set(all_changed) <= set(overlay), "Non-overlay entry changed!"
        assert set(all_added) <= set(overlay), "Non-overlay entry added!"
        for n in all_changed + all_added:
            assert not n.startswith(FORBIDDEN_CIVIC_PREFIXES), f"FORBIDDEN civic/platform modification: {n}"
            assert n not in FORBIDDEN_ASSET_PATHS, f"FORBIDDEN blockstate/asset modification: {n}"
        for n in d_names:
            assert not any(t in n for t in FORBIDDEN_TEST_NAMES), f"FORBIDDEN test class in output JAR: {n}"
        for n in FORBIDDEN_ASSET_PATHS:
            if n in z_names:
                assert n in d_names and z.read(n) == d.read(n), f"FORBIDDEN blockstate/asset changed: {n}"

        for civic_cls in R76_CIVIC_CLASSES:
            assert civic_cls in z_names and civic_cls in z76_names and civic_cls in d_names, (
                f"Missing R76 civic/platform class: {civic_cls}"
            )
            data_out = d.read(civic_cls)
            assert data_out == z.read(civic_cls), f"R76 civic/platform class modified vs R77: {civic_cls}"
            assert data_out == z76.read(civic_cls), f"R76 civic/platform class modified vs R76: {civic_cls}"

        changed_classes = [n for n in all_changed if n in class_overlay]
        added_classes = [n for n in all_added if n in class_overlay]
        changed_assets = [n for n in all_changed if n in asset_overlay]
        added_assets = [n for n in all_added if n in asset_overlay]
        asset_entries = [(n, "changed") for n in changed_assets] + [(n, "added") for n in added_assets]

    sha = sha256_file(target)
    size = target.stat().st_size

    print(f"Changed ({len(changed_classes)}):")
    for n in changed_classes:
        print(f"  {n}")
    print(f"Added ({len(added_classes)}):")
    for n in added_classes:
        print(f"  {n}")
    print(f"Assets ({len(asset_entries)}):")
    for n, state in sorted(asset_entries):
        print(f"  [{state}] {n}")
    print(f"Verified {len(R76_CIVIC_CLASSES)}/25 R76 civic/platform classes byte-for-byte identical to R77 and R76.")
    print(f"CopiMine-R78.jar size={size} sha256={sha}")

    # Copy to release78/CopiMine-0.15.2-rift-R78-26.4.jar
    release_dir = base / "release78"
    release_dir.mkdir(parents=True, exist_ok=True)
    release_jar = release_dir / "CopiMine-0.15.2-rift-R78-26.4.jar"
    shutil.copy2(target, release_jar)
    assert sha256_file(release_jar) == sha, "Release JAR copy SHA-256 mismatch!"
    print(f"Copied to {release_jar}")

    # Fill SHA-256 in release78/release.json if present
    release_json = release_dir / "release.json"
    if release_json.is_file():
        meta = json.loads(release_json.read_text(encoding="utf-8"))
        meta["sha"] = sha
        release_json.write_text(json.dumps(meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
        print(f"Updated {release_json} sha={sha}")

    # 7. Optional QA fixture build: test-only.jar against classes78 + CopiMine-R77.jar
    if "qa" in sys.argv[1:]:
        qa_dir = Path("source/R71/event-dev/review/boss71/observer/qa/me/copimine/fabric/event")
        qa_out = base / "qa-classes"
        if qa_out.exists():
            shutil.rmtree(qa_out)
        qa_out.mkdir(parents=True)
        qa_srcs = [
            Path("r78/tests/NativePhaseThreeTrial.java") if n == "NativePhaseThreeTrial" else qa_dir / f"{n}.java"
            for n in ("FurnaceFixture", "NativePhaseThreeTrial", "PersonalWaveReviewServer")
        ]
        compile_java(qa_srcs, qa_out, r77, cp, extra=[out])
        (qa_out / "fabric.mod.json").write_text(
            json.dumps(
                {
                    "schemaVersion": 1,
                    "id": "boss_iii_native_fixture",
                    "version": "0.1.0",
                    "environment": "server",
                    "entrypoints": {"server": ["me.copimine.fabric.event.NativePhaseThreeTrial"]},
                }
            ),
            encoding="utf-8",
        )
        subprocess.run([JAR, "cf", "test-only.jar", "-C", str(qa_out), "."], check=True)
        print(f"Built test-only.jar ({Path('test-only.jar').stat().st_size} bytes)")


if __name__ == "__main__":
    main()
