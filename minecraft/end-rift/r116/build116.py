"""R116 authoritative suspicion watchlist; base exact R115. No sanctions or gameplay changes."""
from pathlib import Path
import hashlib,zipfile,tempfile,subprocess,os,sys,json
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
assert hashlib.sha256(base.read_bytes()).hexdigest()=='c0013fec71e312085f358eea6c639c64b568af0686388711112578439ee280ae'
lab=Path(os.environ['COPIMINE_LAB_ROOT']);jdk=Path(os.environ.get('JAVA_HOME',r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot'))/'bin/javac.exe'; javac=str(jdk) if jdk.exists() else 'javac'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
with tempfile.TemporaryDirectory() as work:
 subprocess.run([javac,'--release','25','-proc:none','-encoding','UTF-8','-d',work,'-cp',os.pathsep.join(map(str,[base,*libs])),*sorted((src/'src').rglob('*.java'))],check=True)
 files={p.relative_to(work).as_posix():p.read_bytes() for p in Path(work).rglob('*.class')}
 allowed=('me/copimine/fabric/anticheat/ServerAntiCheat','me/copimine/fabric/anticheat/AppealBridgeServer','me/copimine/fabric/anticheat/WatchlistStore')
 assert all(any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in files),list(files)
 assert all(x+'.class' in files for x in allowed)
 with zipfile.ZipFile(base) as old,zipfile.ZipFile(out.with_suffix('.partial'),'w') as new:
  meta=json.loads(old.read('fabric.mod.json'));meta.setdefault('custom',{})['copimine:server_watchlist']='R116';files['fabric.mod.json']=json.dumps(meta,ensure_ascii=False,indent=2).encode()
  for i in old.infolist():
   if i.filename in files:
    info=zipfile.ZipInfo(i.filename,(2026,12,29,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;new.writestr(info,files.pop(i.filename))
   else:new.writestr(i,old.read(i))
  for k in sorted(files):
   info=zipfile.ZipInfo(k,(2026,12,29,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;new.writestr(info,files[k])
  new.comment=old.comment
 out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
 assert set(a.namelist())<=set(b.namelist())
 diff={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
 assert all(n=='fabric.mod.json' or any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in diff),diff
 print('Exact diff',sorted(diff))
print(out,hashlib.sha256(out.read_bytes()).hexdigest(),out.stat().st_size)
