from pathlib import Path
import os, shutil, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "jar.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

base = Path.cwd()
jar = base / "CopiMine-R105.jar"
lab = base / "lab"
cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

def compile_java(files, output, extra=()):
    Path(output).mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", os.pathsep.join(map(str, [*extra, jar, *cp])), "-d", str(output), *map(str, files)],
        check=True,
    )

qa = Path("map105-classes")
shutil.copytree("full-classes", qa, dirs_exist_ok=True)
compile_java([Path("r105/tests/MapTrial.java")], qa, [jar, qa])
import json
lane=Path("release105/LaneWalker.java")
lane.write_text(Path("r105/tests/boss/fixture/NativeSectorPositions.java.in").read_text())
compile_java([lane],qa,[jar,qa])
(qa/'r105.lane.json').write_text('{"required":true,"package":"qa.copimine.r104","compatibilityLevel":"JAVA_25","mixins":["LaneWalker"]}')
p = qa / "fabric.mod.json"
p.write_text(p.read_text(encoding="utf-8").replace("FullBridgeTrial", "MapTrial"), encoding="utf-8")
conf=json.loads(p.read_text());conf["mixins"].append("r105.lane.json");p.write_text(json.dumps(conf))
subprocess.run([str(JDK25_BIN / "jar.exe"), "cf", "r105-map-only.jar", "-C", str(qa), "."], check=True)
