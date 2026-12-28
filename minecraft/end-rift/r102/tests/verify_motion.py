from pathlib import Path
import os, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

out = Path("motion-verify")
out.mkdir(exist_ok=True)
cp = [
    "CopiMine-R102.jar",
    "map74/client-api.jar",
    str(out),
] + [str(p) for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

for cmd in (
    [str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", str(out), "-classpath", os.pathsep.join(cp), "r102/tests/VerifyMotion.java"],
    [str(JDK25_BIN / "java.exe"), "-Xverify:all", "-cp", os.pathsep.join(cp), "me.copimine.client.VerifyMotion"],
):
    if subprocess.run(cmd).returncode:
        raise SystemExit(1)
