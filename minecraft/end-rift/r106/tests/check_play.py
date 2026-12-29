from pathlib import Path
import hashlib, subprocess, os, types, contextlib
from unittest.mock import patch

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

raw = Path("r106/delivery/play.py.inc").read_text(encoding="utf-8")
scope = dict(time=types.SimpleNamespace(time=lambda: 1800000000), Request=object,
             _auth_launcher_session=lambda *a: ({"id": "fixture"}, {}),
             _safe_profile=lambda *a: dict(blocked=False, mcName="Tester"),
             _collect_user_bans=lambda *a: [], throttle=lambda *a: None,
             JSONResponse=lambda body, **kw: body, Path=Path)
exec(raw[raw.index("def launcher_play"):], scope)
jar = Path("CopiMine-R106.jar")
sha = hashlib.sha256(jar.read_bytes()).hexdigest()
scope["get_active_releases"] = lambda db: dict(mod={"sha256": sha}, launcher={"version": "2.0.15"})
obj = types.SimpleNamespace
request = obj(app=obj(state=obj(database=obj(transaction=contextlib.nullcontext))))
with patch.object(Path, "read_bytes", return_value=bytes(32)), patch("secrets.token_hex", return_value="a" * 32):
    result = scope["launcher_play"](request, dict(version="2.0.15", name="Tester", sha=sha))
cp = os.pathsep.join(map(str, ["verify106qa", jar, *[p for d in ("versions", "libraries", "api") for p in (Path("lab") / d).rglob("*.jar")]]))
Path("verify106qa").mkdir(parents=True, exist_ok=True)
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-cp", cp, "-d", "verify106qa", "r106/tests/LaunchProofCheck106.java"], check=True)
subprocess.run([JAVA, "-cp", cp, "me.copimine.fabric.anticheat.LaunchProofCheck106", str(jar),
                "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"],
               input=result["launch"].split(".")[-1] + "\n", text=True, check=True)
