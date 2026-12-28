from pathlib import Path
import json, os, subprocess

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

qa = Path("route-classes")
compile_java([Path("r102/tests/RouteTrial.java")], qa, [Path("classes102")])
(qa / "fabric.mod.json").write_text(
    json.dumps(
        dict(
            schemaVersion=1,
            id="route_native_fixture",
            version="0.1.0",
            environment="server",
            entrypoints={"server": ["me.copimine.fabric.event.RouteTrial"]},
        )
    ),
    encoding="utf-8",
)
subprocess.run([str(JDK25_BIN / "jar.exe"), "cf", "r102-route-only.jar", "-C", str(qa), "."], check=True)
