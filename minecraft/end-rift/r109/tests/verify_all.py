"""Link every CopiMine class under -Xverify:all, without initializing game code."""
from pathlib import Path
import os, subprocess, zipfile

root = Path(__file__).resolve().parents[2]
os.chdir(root)
jdk = Path(os.environ["JAVA_HOME"]) / 'bin'
target = Path("CopiMine-R109-26.4.jar")
out = Path("verify109")
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"))
assert voice.is_file()
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next(Path("lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [target, "map74/client-api.jar", out, voice, extra, *libs]))
subprocess.run([jdk / "javac.exe", "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", out,
                "r105/tests/VerifyClasses.java", "r105/FrameAudit.java"], check=True)
for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([jdk / "java.exe", "-Xmx768m", "-Xverify:all", "-cp", cp, test, target], check=True)
