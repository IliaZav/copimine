"""R115 minimal signed-launch protocol update on exact verified R114. No gameplay changes."""
from pathlib import Path
import hashlib,zipfile,tempfile,subprocess,os,sys,json
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
assert hashlib.sha256(base.read_bytes()).hexdigest()=='f44b83b73d127db91aaf51a221f62d5e1f8a5e767dbe5538931a79b63590fbda'
lab=Path(os.environ['COPIMINE_LAB_ROOT']);jdk=Path(os.environ.get('JAVA_HOME',r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot'))/'bin/javac.exe'; javac=str(jdk) if jdk.exists() else 'javac'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
pe=Path(os.environ['COPIMINE_PE_API_JAR']).resolve()
assert hashlib.sha256(pe.read_bytes()).hexdigest()=='84b1e3d77d600da703033c013ca246f8385676c8c6acbe6a0632919f3c9f087b'
pe_key=Path(os.environ['COPIMINE_PE_KEY_JAR']).resolve()
assert hashlib.sha256(pe_key.read_bytes()).hexdigest()=='23617ecb49c400672988503ee53afc21955bab402983ef3ef737eaee70e7bc35'
with tempfile.TemporaryDirectory() as work:
 subprocess.run([javac,'--release','25','-proc:none','-encoding','UTF-8','-d',work,'-cp',os.pathsep.join(map(str,[base,pe,pe_key,*libs])),*sorted((src/'src').rglob('*.java'))],check=True)
 subprocess.run([javac,'--release','25','-proc:none','-encoding','UTF-8','-d',work,'-cp',os.pathsep.join(map(str,[work,base,lab.parent/'map74/client-api.jar',*libs])),*sorted((src/'client').rglob('*.java'))],check=True)
 files={p.relative_to(work).as_posix():p.read_bytes() for p in Path(work).rglob('*.class')}
 allowed=('me/copimine/fabric/anticheat/LaunchAccess','me/copimine/client/admin/AdminHubScreen','me/copimine/client/auth/AuthPromptClient','me/copimine/fabric/narcotics/NarcoticsModule','me/copimine/fabric/narcotics/NarcoticsAdminApi','me/copimine/fabric/admin/AdminHubServer','me/copimine/fabric/anticheat/PacketEventsBridgeBootstrap','me/copimine/fabric/anticheat/PacketEventsItemRegistryBridge')
 assert all(any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in files),list(files)
 assert all(x+'.class' in files for x in allowed)
 with zipfile.ZipFile(base) as old,zipfile.ZipFile(out.with_suffix('.partial'),'w') as new:
  meta=json.loads(old.read('fabric.mod.json'));meta.setdefault('custom',{})['copimine:launcher_protocol_revision']='R115';meta['custom']['copimine:admin_hub']='R115';meta['custom']['copimine:auth_ui_revision']='R115';meta['entrypoints']['server'].append('me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap');meta['custom']['copimine:packetevents_registry_revision']='R115';files['fabric.mod.json']=json.dumps(meta,ensure_ascii=False,indent=2).encode()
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
