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
jar = base / "release101F-dot-checkpoint/CopiMine-R101F.jar"
assert sha256_file(jar)=="a2b50fc84dac9d2be80d8fda7fbc3427524b270ed089a4f9d9ef075dea0f4020"
api=Path("map74/client-api.jar")
assert sha256_file(Path("CopiMine-R76.jar")) == R76_SHA256
assert sha1_file(api) == GAME_JAR_SHA1
cp = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
out = Path("classes102")
tools_out = Path("classes102-tools")
assert sha256_file(Path("CopiMine-R90.jar"))=="4695d1e7f42e785a43e32d02c7dc0bd4c0bf3baa3214e0ffce749d150486e8ad"
for d in (out, tools_out):
    if d.exists():
        shutil.rmtree(d)

print("[1/4] Compiling R102 server Java sources...")
compile_java(Path("r102/src").rglob("*.java"), out, jar, cp)
print("[2/4] Compiling R102 client Java sources...")
voice_jar = Path("isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar")
compile_java(Path("r102/client").rglob("*.java"), out, jar, cp, extra=[out, api, voice_jar])
target=Path("CopiMine-R102.jar")
overlay={p.relative_to(out).as_posix():p for p in sorted(out.rglob("*.class"))}
with zipfile.ZipFile(jar) as source:
    meta=json.loads(source.read("fabric.mod.json"))
    meta["custom"]["copimine:event_revision"]="R102"
    (out/"fabric.mod.json").write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding="utf-8",newline="\n")
    overlay["fabric.mod.json"]=out/"fabric.mod.json"
    remove=set()
    klass="me/copimine/client/ChameleonGuardianGeometry.class"
    code=source.read(klass)
    for part in ("Heat","Band","Crust"):
        key="rift_kiln/"+part+".json"
        name="assets/copimineclient/models/entity/"+key
        assert name in source.namelist() and name.lower() not in source.namelist() and key.encode() in code
        code=code.replace(key.encode(),key.lower().encode())
        dest=out/(part+".json")
        dest.write_bytes(source.read(name))
        overlay[name.lower()]=dest
        remove.add(name)
    (out/"guardian.bin").write_bytes(code)
    overlay[klass]=out/"guardian.bin"
assert "me/copimine/client/OverloadSceneRenderer.class" not in overlay, "must preserve R84 OverloadSceneRenderer byte-for-byte"
assert not any(
    k.startswith(FORBIDDEN_CIVIC_PREFIXES) or any(t in k for t in FORBIDDEN_TEST_NAMES)
    for k in overlay
)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target, "w") as dst:
    for n in z.namelist() + sorted(set(overlay) - set(z.namelist())):
        if n in remove:continue
        data = overlay[n].read_bytes() if n in overlay else z.read(n)
        dst.writestr(zipfile.ZipInfo(n, ZIP_TIME), data, compress_type=zipfile.ZIP_STORED if n.endswith((".ogg",".jar")) else zipfile.ZIP_DEFLATED, compresslevel=7)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target) as dst, zipfile.ZipFile("CopiMine-R76.jar") as ref, zipfile.ZipFile("CopiMine-R84.jar") as r84:
    assert (set(z.namelist())-remove) | set(overlay) == set(dst.namelist())
    assert len(R76_CIVIC_CLASSES) == 25 and all(z.read(n) == ref.read(n) == dst.read(n) for n in R76_CIVIC_CLASSES)
    assert dst.read("me/copimine/client/OverloadSceneRenderer.class") == r84.read("me/copimine/client/OverloadSceneRenderer.class")
    assert all(z.read(n) == dst.read(n) for n in z.namelist() if n not in overlay and n not in remove)
    print("R102", sha256_file(target), "entries", len(dst.namelist()), "overlay", len(overlay), "civic=25/25", "overload=R84_IDENTICAL")

Path("release102").mkdir(exist_ok=True)
shutil.copy2(target, Path("release102/CopiMine-0.15.2-rift-R102-26.4.jar"))
Path("release102/overlay.txt").write_text("".join(n + "\n" for n in sorted(overlay) if n.endswith(".class")))

with zipfile.ZipFile(target) as new, zipfile.ZipFile("CopiMine-R90.jar") as old, zipfile.ZipFile(jar) as baseline:
    assert not set(old.namelist())-set(new.namelist())-remove
    for name in ("GuardianHazardSafety","InfernoController"):
        key="me/copimine/fabric/event/"+name+".class"
        assert new.read(key)==baseline.read(key)

import sys
JAR=str(Path(JAVAC).with_name("jar.exe"))
if "qa" in sys.argv[1:]:
        qa_dir = Path("source/R71/event-dev/review/boss71/observer/qa/me/copimine/fabric/event")
        qa_out = base / "qa102-classes"
        if qa_out.exists():
            shutil.rmtree(qa_out)
        qa_out.mkdir(parents=True)
        qa_srcs = [
            Path("r102/tests/NativePhaseThreeTrial.java") if n == "NativePhaseThreeTrial" else qa_dir / f"{n}.java"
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
        subprocess.run([JAR, "cf", "r102-test-only.jar", "-C", str(qa_out), "."], check=True)
        print(f"Built r102-test-only.jar ({Path('r102-test-only.jar').stat().st_size} bytes)")
