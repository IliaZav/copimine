from pathlib import Path
import hashlib, subprocess, os, types, contextlib
from unittest.mock import patch

raw = Path("r105/delivery/play.py.inc").read_text()
scope = dict(time=types.SimpleNamespace(time=lambda:1800000000),Request=object,
             _auth_launcher_session=lambda *a:({"id":"fixture"},{}),
             _safe_profile=lambda *a:dict(blocked=False,mcName="Tester"),
             _collect_user_bans=lambda *a:[],throttle=lambda *a:None,
             JSONResponse=lambda body,**kw:body,Path=Path)
exec(raw[raw.index("def launcher_play"):],scope)
jar=Path("CopiMine-R105.jar")
sha=hashlib.sha256(jar.read_bytes()).hexdigest()
scope["get_active_releases"]=lambda db:dict(mod={"sha256":sha},launcher={"version":"2.0.14"})
obj=types.SimpleNamespace
request=obj(app=obj(state=obj(database=obj(transaction=contextlib.nullcontext))))
with patch.object(Path,"read_bytes",return_value=bytes(32)),patch("secrets.token_hex",return_value="a"*32):
    result=scope["launcher_play"](request,dict(version="2.0.14",name="Tester",sha=sha))
cp=os.pathsep.join(map(str,["verify105qa",jar,*[p for d in ("versions","libraries","api") for p in (Path("lab")/d).rglob("*.jar")]]))
subprocess.run(["javac","--release","25","-proc:none","-cp",cp,"-d","verify105qa","r105/tests/LaunchProofCheck.java"],check=True)
subprocess.run(["java","-cp",cp,"me.copimine.fabric.anticheat.LaunchProofCheck",str(jar),
                "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"],
               input=result["launch"].split(".")[-1]+"\n",text=True,check=True)
