import pathlib,subprocess,sys,os,zipfile,json,hashlib
q=pathlib.Path(__file__).parent
lab=pathlib.Path(r'D:\Desktop\Copimine\event-2612\lab')
prev=pathlib.Path(r'D:\Desktop\Copimine\dot-grim-noslow-20270102')
jdk=pathlib.Path(r'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot')
base=pathlib.Path(sys.argv[1]).resolve(); output=pathlib.Path(sys.argv[2]).resolve()
assert hashlib.file_digest(base.open('rb'),'sha256').hexdigest()=='a074e59f2ba73ad57405183679b0e4e532fe110d30bb58e6d42f0e3347ab69c1'
assert base!=output and not output.exists()
libs=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
extra=[p for p in prev.glob('*.jar') if not p.name.startswith('CopiMine')]
classes=q/'patch-classes';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'bin'/'javac'),'-J-Xmx384m','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[base,*libs,*extra])),'-d',str(classes),*map(str,(q/'src').rglob('*.java'))],check=True)
config='copimine.pe-carrier-geometry.server.mixins.json'
add={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
add[config]=json.dumps(dict(required=True,minVersion='0.8',package='me.copimine.fabric.anticheat.carriermixin',compatibilityLevel='JAVA_25',plugin='me.copimine.fabric.anticheat.carriermixin.CarrierCompatibilityPlugin',mixins=['CarrierEntityTypeMixin','CarrierDimensionsMixin','CarrierInterpolationMixin'],injectors={'defaultRequire':1}),indent=2).encode()
with zipfile.ZipFile(base) as z, zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED) as out:
 m=json.loads(z.read('fabric.mod.json')); m['mixins'].append(dict(config=config,environment='server'))
 m['entrypoints']['server'].append('me.copimine.fabric.anticheat.CarrierRegistrySnapshot')
 assert not set(add).intersection(z.namelist())
 for info in z.infolist():out.writestr(info,json.dumps(m,indent=2,ensure_ascii=False).encode() if info.filename=='fabric.mod.json' else z.read(info))
 for name,data in sorted(add.items()): out.writestr(zipfile.ZipInfo(name),data,zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(output) as b:
 assert len(set(b.namelist()))==len(b.namelist()) and b.testzip() is None
 changed=[x for x in a.namelist() if a.read(x)!=b.read(x)]
 assert changed==['fabric.mod.json'] and set(b.namelist())-set(a.namelist())==set(add)
 print('CHANGED',changed,'ADDED',sorted(add))
print('SHA256',hashlib.file_digest(output.open('rb'),'sha256').hexdigest(),output)
