"""An intentional fail-closed boot on loopback. Missing auth storage must still prevent startup."""
from pathlib import Path
import tempfile,subprocess,re,shutil,sys,os
lab,mod=map(lambda x:Path(x).resolve(strict=True),sys.argv[1:]);java=Path(os.environ["JAVA_HOME"])/"bin/java.exe"
with tempfile.TemporaryDirectory(prefix="copimine-denied-review-") as tmp:
 t=Path(tmp);(t/"mods").mkdir();shutil.copyfile(mod,t/"mods"/"CopiMine.jar");shutil.copyfile(lab/"eula.txt",t/"eula.txt")
 (t/"server.properties").write_text("online-mode=false\nserver-ip=127.0.0.1\nserver-port=0\nenable-rcon=false\n",encoding="ascii")
 cp=[p for d in ('versions','libraries') for p in (lab/d).rglob("*.jar")]
 cmd=[str(java),"-XX:ActiveProcessorCount=2","-Xmx1200m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,cp)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
 env={k:os.environ[k] for k in ('SystemRoot','PATH','TEMP','TMP','USERNAME','USERPROFILE','APPDATA','LOCALAPPDATA') if k in os.environ}
 env.update(COPIMINE_FEED_PORT="0",COPIMINE_SITE_BRIDGE_PORT="0")
 r=subprocess.run(cmd,cwd=t,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=140,env=env)
 log=r.stdout.decode("utf8",errors="replace")
 refused=any(("offline-mode" in l.lower() or "offline mode" in l.lower()) and any(x in l.lower() for x in ("refus","auth","storage")) for l in log.splitlines())
 npe="ElixirTolerance.shutdown" in log and "NullPointerException" in log
 print("auth_refused",refused,"started",'Done (' in log,"secondary_shutdown_npe",npe)
 for l in log.splitlines():
  if ("offline-mode" in l.lower() or "offline mode" in l.lower() or "ElixirTolerance.shutdown" in l) and len(l)<520:print(l)
 assert refused and "Done (" not in log and not npe and "VerifyError" not in log

