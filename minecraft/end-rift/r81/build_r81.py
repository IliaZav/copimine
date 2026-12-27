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

R80_SHA256 = "32b2dcfd775d238179819ec78cb06ff6a6d39ab2bc7532263646263be30a04ef"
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



base=Path(__file__).resolve().parents[1]
os.chdir(base)
jar=base/'CopiMine-R80.jar'
api=Path('map74/client-api.jar')
assert sha256_file(jar)==R80_SHA256 and sha256_file(Path('CopiMine-R76.jar'))==R76_SHA256
assert sha1_file(api)==GAME_JAR_SHA1
cp=[p for d in ('versions','libraries','api') for p in sorted((Path('lab')/d).rglob('*.jar'))]
out=Path('classes81')
if out.exists(): shutil.rmtree(out)
compile_java(Path('r81/src').rglob('*.java'),out,jar,cp)
compile_java(Path('r81/client').rglob('*.java'),out,jar,cp,extra=[out,api])
target=Path("CopiMine-R81.jar")
overlay={p.relative_to(out).as_posix():p for p in sorted(out.rglob('*.class'))}
for p in sorted(Path('r81/assets').rglob('*')):
 if not p.is_file():continue
 n=p.relative_to('r81').as_posix()
 assert n.startswith(ALLOWED_ASSET_PREFIXES) and p.suffix in ALLOWED_ASSET_EXTS and '/blockstates/' not in n
 overlay[n]=p
with zipfile.ZipFile(jar) as source:
 meta=json.loads(source.read('fabric.mod.json'))
 for kind,name in [('main','ArenaFrame$Init'),('server','ArenaResonance'),('client','ArenaSpectacle')]:
  meta['entrypoints'][kind].append(('me.copimine.client.' if kind=='client' else 'me.copimine.fabric.event.')+name)
 Path('classes81/fabric.mod.json').write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding="utf-8",newline="\n")
 overlay['fabric.mod.json']=Path('classes81/fabric.mod.json')
assert not any(k.startswith(FORBIDDEN_CIVIC_PREFIXES) or any(t in k for t in FORBIDDEN_TEST_NAMES) for k in overlay)
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(target,'w') as dst:
 for n in z.namelist()+sorted(set(overlay)-set(z.namelist())):
  data=overlay[n].read_bytes() if n in overlay else z.read(n)
  dst.writestr(zipfile.ZipInfo(n,ZIP_TIME),data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=7)
with zipfile.ZipFile(jar) as z,zipfile.ZipFile(target) as dst,zipfile.ZipFile('CopiMine-R76.jar') as ref:
 assert set(z.namelist())|set(overlay)==set(dst.namelist())
 assert len(R76_CIVIC_CLASSES)==25 and all(z.read(n)==ref.read(n)==dst.read(n) for n in R76_CIVIC_CLASSES)
 assert all(z.read(n)==dst.read(n) for n in z.namelist() if n not in overlay)
 print('R81',sha256_file(target),'entries',len(dst.namelist()),'civic=25/25')
Path('release81').mkdir(exist_ok=True)
Path('release81/overlay.txt').write_text(''.join(n+'\n' for n in overlay if n.endswith('.class')))
if "qa" in sys.argv[1:]:
        qa_dir = Path("source/R71/event-dev/review/boss71/observer/qa/me/copimine/fabric/event")
        qa_out = base / "qa81-classes"
        if qa_out.exists():
            shutil.rmtree(qa_out)
        qa_out.mkdir(parents=True)
        qa_srcs = [
            Path("r81/tests/NativePhaseThreeTrial.java") if n == "NativePhaseThreeTrial" else qa_dir / f"{n}.java"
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
        subprocess.run([JAR, "cf", "test-only.jar", "-C", str(qa_out), "."], check=True)
        print(f"Built test-only.jar ({Path('test-only.jar').stat().st_size} bytes)")
