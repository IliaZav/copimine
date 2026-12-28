from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import zipfile

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

os.environ["JAVA_HOME"] = str(JDK25_BIN.parent)
os.environ["PATH"] = f"{JDK25_BIN}{os.pathsep}{os.environ.get('PATH', '')}"

JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

R85_SHA256 = "c5931bdd97c0cf4d0b99eb47f0565104471b43b853e8f5f9215bc7be168ddb28"
R76_SHA256 = "38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f"
GAME_JAR_SHA1 = "4c2bf9e253762186ec9d85a4583ace96caa2a82e"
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
    "TripDspCheck",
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


base = Path(__file__).resolve().parents[1]
os.chdir(base)
jar = base / "CopiMine-R85.jar"
api = Path("map74/client-api.jar")
assert sha256_file(jar) == R85_SHA256, f"R85 sha mismatch: {sha256_file(jar)}"
assert sha256_file(Path("CopiMine-R76.jar")) == R76_SHA256
assert sha1_file(api) == GAME_JAR_SHA1
cp = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
out = Path("classes93")
tools_out = Path("classes93-tools")
assert sha256_file(Path("CopiMine-R90.jar"))=="4695d1e7f42e785a43e32d02c7dc0bd4c0bf3baa3214e0ffce749d150486e8ad"
for d in (out, tools_out):
    if d.exists():
        shutil.rmtree(d)

print("[1/4] Compiling R93 server Java sources...")
compile_java(Path("r93/src").rglob("*.java"), out, jar, cp)
print("[2/4] Compiling R93 client Java sources...")
voice_jar = Path("isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar")
compile_java(Path("r93/client").rglob("*.java"), out, jar, cp, extra=[out, api, voice_jar])
print("[3/4] Compiling & running PatchR93 ASM hooks...")
compile_java([Path("r93/PatchR88.java")], tools_out, jar, cp)
asm_cp = os.pathsep.join(map(str, [tools_out, *cp]))
subprocess.run([JAVA, "-cp", asm_cp, "PatchR88", str(jar), str(out)], check=True)

print("[4/4] Packaging CopiMine-R93.jar & verifying invariants...")
target = Path("CopiMine-R93.jar")
overlay = {p.relative_to(out).as_posix(): p for p in sorted(out.rglob("*.class"))}
for p in sorted(Path("r93/assets").rglob("*")):
    if not p.is_file():
        continue
    n = p.relative_to("r93").as_posix()
    assert n.startswith(ALLOWED_ASSET_PREFIXES) and p.suffix in ALLOWED_ASSET_EXTS and "/blockstates/" not in n
    overlay[n] = p

with zipfile.ZipFile(jar) as source:
    meta = json.loads(source.read("fabric.mod.json"))
    conf="copimine.pack.server.mixins.json"
    (out/conf).write_text(json.dumps(dict(required=True,package="me.copimine.fabric.packmixin",compatibilityLevel="JAVA_25",server=["PackStatusMixin","WorkerBrainMixin"])),encoding="utf-8")
    overlay[conf]=out/conf
    meta["mixins"].append({"config":conf,"environment":"server"})
    main_eps = list(meta.get("entrypoints", {}).get("main", []))
    if "me.copimine.fabric.auth.AuthWire$Init" not in main_eps:
        main_eps.append("me.copimine.fabric.auth.AuthWire$Init")
    meta["entrypoints"]["main"] = main_eps

    server_eps = list(meta.get("entrypoints", {}).get("server", []))
    for ep in (
        "me.copimine.fabric.event.EventAdminCommands",
        "me.copimine.fabric.brew.BrewBlueprintModule",
    ):
        if ep not in server_eps:
            server_eps.append(ep)
    meta["entrypoints"]["server"] = server_eps

    client_eps = list(meta.get("entrypoints", {}).get("client", []))
    for ep in (
        "me.copimine.client.auth.AuthPromptClient",
        "me.copimine.client.brew.BrewBlueprintClient",
    ):
        if ep not in client_eps:
            client_eps.append(ep)
    meta["entrypoints"]["client"] = client_eps

    (out / "fabric.mod.json").write_text(
        json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8", newline="\n"
    )
    overlay["fabric.mod.json"] = out / "fabric.mod.json"

assert "me/copimine/client/OverloadSceneRenderer.class" not in overlay, "must preserve R84 OverloadSceneRenderer byte-for-byte"
assert not any(
    k.startswith(FORBIDDEN_CIVIC_PREFIXES) or any(t in k for t in FORBIDDEN_TEST_NAMES)
    for k in overlay
)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target, "w") as dst:
    for n in z.namelist() + sorted(set(overlay) - set(z.namelist())):
        data = overlay[n].read_bytes() if n in overlay else z.read(n)
        dst.writestr(zipfile.ZipInfo(n, ZIP_TIME), data, compress_type=zipfile.ZIP_STORED if n.endswith((".ogg",".jar")) else zipfile.ZIP_DEFLATED, compresslevel=7)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target) as dst, zipfile.ZipFile("CopiMine-R76.jar") as ref, zipfile.ZipFile("CopiMine-R84.jar") as r84:
    assert set(z.namelist()) | set(overlay) == set(dst.namelist())
    assert len(R76_CIVIC_CLASSES) == 25 and all(z.read(n) == ref.read(n) == dst.read(n) for n in R76_CIVIC_CLASSES)
    assert dst.read("me/copimine/client/OverloadSceneRenderer.class") == r84.read("me/copimine/client/OverloadSceneRenderer.class")
    assert all(z.read(n) == dst.read(n) for n in z.namelist() if n not in overlay)
    print("R93", sha256_file(target), "entries", len(dst.namelist()), "overlay", len(overlay), "civic=25/25", "overload=R84_IDENTICAL")

Path("release93").mkdir(exist_ok=True)
shutil.copy2(target, Path("release93/CopiMine-0.15.2-rift-R93-26.4.jar"))
Path("release93/overlay.txt").write_text("".join(n + "\n" for n in sorted(overlay) if n.endswith(".class")))

with zipfile.ZipFile(target) as new, zipfile.ZipFile("CopiMine-R90.jar") as old, zipfile.ZipFile(jar) as baseline:
    assert not set(old.namelist())-set(new.namelist())
    for name in ("GuardianHazardSafety","InfernoController"):
        key="me/copimine/fabric/event/"+name+".class"
        assert new.read(key)==baseline.read(key)

import sys
JAR=str(Path(JAVAC).with_name("jar.exe"))
if "qa" in sys.argv[1:]:
        qa_dir = Path("source/R71/event-dev/review/boss71/observer/qa/me/copimine/fabric/event")
        qa_out = base / "qa93-classes"
        if qa_out.exists():
            shutil.rmtree(qa_out)
        qa_out.mkdir(parents=True)
        qa_srcs = [
            Path("r93/tests/NativePhaseThreeTrial.java") if n == "NativePhaseThreeTrial" else qa_dir / f"{n}.java"
            for n in ("FurnaceFixture", "NativePhaseThreeTrial", "PersonalWaveReviewServer")
        ]
        compile_java(qa_srcs, qa_out, target, cp, extra=[out])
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
        subprocess.run([JAR, "cf", "r93-test-only.jar", "-C", str(qa_out), "."], check=True)
        print(f"Built r93-test-only.jar ({Path('r93-test-only.jar').stat().st_size} bytes)")
