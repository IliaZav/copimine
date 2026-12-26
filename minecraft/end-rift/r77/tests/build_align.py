from pathlib import Path
import os, shutil, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "jar.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

base = Path.cwd()
jar = base / "CopiMine-R77.jar"
lab = base / "lab"
cp = [p for d in ("versions", "libraries", "api") for p in sorted((lab / d).rglob("*.jar"))]

def compile_java(files, output, extra=()):
    Path(output).mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", os.pathsep.join(map(str, [*extra, jar, *cp])), "-d", str(output), *map(str, files)],
        check=True,
    )

src = next(Path("full-src").rglob("WaveSixNativeTrial.java"))
trial = Path("wave-align") / src.name
trial.parent.mkdir(exist_ok=True)
s = src.read_text(encoding="utf-8").replace("tick rate 60", "tick rate 300")
s = s.replace(
    "var goal=goal(ram,main,p.p);",
    """var goal=goal(ram,main,p.p);
if(ram.armour()>0 && main.form()==5 ){
    var target = main.position();
    var line = horizontal(target.subtract(ram.position())).normalize();
    var aim = target.add(line.scale(8.7));
    if(radius(aim)<25.0) goal=aim;
}""",
)
trial.write_text(s, encoding="utf-8")
qa = Path("wave-align-classes")
shutil.copytree("wave-classes", qa, dirs_exist_ok=True)
compile_java([trial], qa, [Path("classes77"), qa])
subprocess.run([str(JDK25_BIN / "jar.exe"), "cf", "wave-align.jar", "-C", str(qa), "."], check=True)
