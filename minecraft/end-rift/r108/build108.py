from pathlib import Path
import hashlib, json, os, subprocess, sys, tempfile, zipfile
root=Path(__file__).resolve().parent
base=Path(sys.argv[1]).resolve(); lab=Path(sys.argv[2]).resolve(); output=Path(sys.argv[3]).resolve()
assert output != base, 'Never overwrite the baseline'
workspace=tempfile.TemporaryDirectory(prefix='cmend-build-',dir=output.parent)
work=Path(workspace.name)
assert hashlib.sha256(base.read_bytes()).hexdigest()=='359d25b8013037c60cb347a60d4df26737fa2040c7618b174c50700630860aa8'
java=Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin')
libs=[p for d in ('api','libraries','versions') for p in (lab/d).rglob('*.jar')]
classes=work/'classes'; tools=work/'tools'; classes.mkdir(exist_ok=True);tools.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,[base,*libs])); subprocess.run([str(java/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(classes),'-cp',cp,*map(str,(root/'src').rglob('*.java'))],check=True)
subprocess.run([str(java/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(tools),'-cp',cp,str(root/'tools/Bind108.java')],check=True)
subprocess.run([str(java/'java.exe'),'-cp',os.pathsep.join(map(str,[tools,base,*libs])),'Bind108',str(base),str(classes)],check=True)
changes={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
with zipfile.ZipFile(base) as old:
 meta=json.loads(old.read('fabric.mod.json')); meta['entrypoints']['server'].append('me.copimine.fabric.event.CmEndCommands');meta.setdefault('custom',{})['copimine:command_revision']='R108'
 changes['fabric.mod.json']=json.dumps(meta,ensure_ascii=False,indent=2).encode()
 with zipfile.ZipFile(output,'w') as new:
  for i in old.infolist():
   if i.filename in changes:new.writestr(i,changes.pop(i.filename))
   else:new.writestr(i,old.read(i))
  for name,data in sorted(changes.items()):new.writestr(name,data,compress_type=zipfile.ZIP_DEFLATED)
  new.comment=old.comment
with zipfile.ZipFile(output) as z: assert z.testzip() is None
print(output,hashlib.sha256(output.read_bytes()).hexdigest())
