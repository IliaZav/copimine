"""Pure CopiMine server-only registry adapter overlay. No Grim/PE files modified."""
import pathlib,subprocess,sys,os,zipfile,json,hashlib,argparse
q=pathlib.Path(__file__).parent
parser=argparse.ArgumentParser(description=__doc__)
for arg in ('base','out','lab','jdk','dependencies'):parser.add_argument('--'+arg,type=lambda v:pathlib.Path(v).resolve(),required=True)
a=parser.parse_args(); lab=a.lab;jdk=a.jdk;base=a.base;output=a.out
assert hashlib.file_digest(base.open('rb'),'sha256').hexdigest()=='8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403'
assert base!=output and not output.exists()
libs=[p for d in ('versions','libraries','api') for p in (lab/d).rglob('*.jar')]
extra=[p for p in a.dependencies.glob('*.jar') if not p.name.startswith('CopiMine')]
classes=q/'patch-classes';classes.mkdir(exist_ok=False)
subprocess.run([str(jdk/'bin'/'javac'),'-J-Xmx384m','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[base,*libs,*extra])),'-d',str(classes),*map(str,(q/'src').rglob('*.java'))],check=True)
config='copimine.grim-native-registry.server.mixins.json'
add={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
add[config]=json.dumps(dict(required=True,minVersion='0.8',package='me.copimine.fabric.anticheat.grimmixin',compatibilityLevel='JAVA_25',plugin='me.copimine.fabric.anticheat.grimmixin.GrimNativeConversionPlugin',mixins=['NativeInventoryConversionMixin'],injectors={'defaultRequire':1}),indent=2).encode()
with zipfile.ZipFile(base) as z, zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED) as out:
 m=json.loads(z.read('fabric.mod.json')); m['mixins'].append(dict(config=config,environment='server'))
 assert not set(add).intersection(z.namelist())
 for info in z.infolist():out.writestr(info,json.dumps(m,indent=2,ensure_ascii=False).encode() if info.filename=='fabric.mod.json' else z.read(info))
 for name,data in sorted(add.items()): out.writestr(zipfile.ZipInfo(name),data,zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(output) as b:
 assert len(set(b.namelist()))==len(b.namelist()) and b.testzip() is None
 changed=[x for x in a.namelist() if a.read(x)!=b.read(x)]
 assert changed==['fabric.mod.json'] and set(b.namelist())-set(a.namelist())==set(add)
 print('CHANGED',changed,'ADDED',sorted(add))
print('SHA256',hashlib.file_digest(output.open('rb'),'sha256').hexdigest(),output)