"""Probe registered server items, displayed names and default use/equip behavior, without fake/player auth."""
from pathlib import Path
import tempfile,subprocess,re,shutil,sys,os,csv,zipfile,json
lab,mod=map(lambda x:Path(x).resolve(strict=True),sys.argv[1:]);src=Path(__file__).parent
jdk=Path(os.environ["JAVA_HOME"])/"bin"
with tempfile.TemporaryDirectory(prefix="copimine-items-review-") as tmp:
 t=Path(tmp);(t/"mods").mkdir();shutil.copyfile(mod,t/"mods"/"CopiMine.jar");shutil.copyfile(lab/"eula.txt",t/"eula.txt")
 (t/"server.properties").write_text("online-mode=true\nserver-ip=127.0.0.1\nserver-port=0\nenable-rcon=false\nlevel-type=minecraft:flat\ngenerate-structures=false\nview-distance=2\nsimulation-distance=2\n",encoding="ascii")
 cp=[p for d in ('versions','libraries') for p in (lab/d).rglob("*.jar")]
 apicp=[*cp,mod,*list((lab/'api').rglob('*.jar'))]
 rows=[list(r.values()) for r in csv.DictReader((src/'items-ru.csv').open(encoding='utf-8-sig'),delimiter=';')]
 productnames={r[0].split('narcotic_')[-1]:r[1] for r in rows if r[2].startswith('продукт:')}
 exp=[]
 for r in rows:
  if r[2] not in ('артефакт','предмет валюты','предмет ивента','предмет награды','служебный блок') and not r[2].startswith('продукт:'):continue
  id=r[0].split(':')[1];name=r[1]
  if id.startswith('artifact_narcotic_recipe_'):name='Обрывок из книги рецептов • '+productnames[id.split('_recipe_')[-1]]
  use={'продукт: флакон':'drink','продукт: таблетка':'eat','продукт: порошок':'brush'}.get(r[2],'')
  exp.append('\t'.join([id,name,use]))
 (t/'expected.tsv').write_text('\n'.join(exp),encoding='utf8')
 cl=t/'classes';cl.mkdir()
 subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(cl),'-cp',os.pathsep.join(map(str,apicp)),str(src/'NativeItemProbe.java')],check=True)
 with zipfile.ZipFile(t/'mods/item-probe.jar','w') as f:
  f.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'copimine_item_review','version':'1','name':'Local registry review fixture','environment':'server','entrypoints':{'server':['review.NativeItemProbe']}}))
  for p in cl.rglob('*.class'):f.write(p,p.relative_to(cl).as_posix())
 cmd=[str(jdk/'java.exe'),"-XX:ActiveProcessorCount=2","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,cp)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
 env={k:os.environ[k] for k in ('SystemRoot','PATH','TEMP','TMP','USERNAME','USERPROFILE','APPDATA','LOCALAPPDATA') if k in os.environ}
 env.update(COPIMINE_FEED_PORT="0",COPIMINE_SITE_BRIDGE_PORT="0")
 if os.environ.get('REVIEW_PRODUCT_LOOK')=='1':cmd.insert(1,'-Dreview.productLook=true')
 r=subprocess.run(cmd,cwd=t,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=140,env=env)
 log=r.stdout.decode("utf8",errors="replace")
 for l in log.splitlines():
  if 'R121_REVIEW_NATIVE_ITEMS ' in l or ('Exception:' in l and 'auth' not in l.lower()):print(l[:400])
 assert "R121_REVIEW_NATIVE_ITEMS PASS" in log and "R121_REVIEW_NATIVE_ITEMS FAIL" not in log and r.returncode==0

