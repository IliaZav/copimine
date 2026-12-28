from pathlib import Path
import os, shutil, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "jar.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

base = Path.cwd()
jar = base / "CopiMine-R102.jar"
lab = base / "lab"
cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

def compile_java(files, output, extra=()):
    Path(output).mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", os.pathsep.join(map(str, [*extra, jar, *cp])), "-d", str(output), *map(str, files)],
        check=True,
    )

qa = Path("wave85-classes")
shutil.copytree("full-classes", qa, dirs_exist_ok=True)
for name in ("WaveSixNativeTrial","WaveSevenNativeTrial"):
    source=next(Path("full-src").rglob(name+".java"))
    accelerated=qa.parent/"wave85-src"/source.name
    accelerated.parent.mkdir(exist_ok=True)
    accelerated.write_text(source.read_text(encoding="utf-8").replace("tick rate 60","tick rate 240"),encoding="utf-8")
    compile_java([accelerated], qa, [Path("classes102"), qa])
compile_java([Path("r102/tests/WaveCold.java")], qa, [Path("classes102"), qa])
p = qa / "fabric.mod.json"
p.write_text(p.read_text(encoding="utf-8").replace("FullBridgeTrial", "WaveCold"), encoding="utf-8")
subprocess.run([str(JDK25_BIN / "jar.exe"), "cf", "wave102-only.jar", "-C", str(qa), "."], check=True)
