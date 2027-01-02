"""Reproduce the exact scoped R141 dungeon/admin overlay on a verified composed R140 input."""
import argparse,hashlib,os,subprocess,zipfile,json,tempfile,shutil,sys
sys.dont_write_bytecode=True
from pathlib import Path
from build import compile_java
p=argparse.ArgumentParser()
for key in ('jar','jdk','lab','out'):p.add_argument('--'+key,type=lambda s:Path(s).resolve(),required=True)
p.add_argument('--sha',required=True)
a=p.parse_args()
assert hashlib.sha256(a.jar.read_bytes()).hexdigest().lower()==a.sha.lower(),'wrong composed input'
# Full-source replacement only for these exact R140 classes; refuse to overwrite
# independent edits to the client builder or logic engine.
expected_full={
 'me/copimine/fabric/dungeon/BuilderScreen.class':'67d7cee536d3269219f7c2182d27c813af8f616432ac2a9e9dc69cb18b79dade',
 'me/copimine/fabric/dungeon/BuilderScreen$ParsedZone.class':'0d7bd52e7dacc0430457ebbf74483a03efbc66618d3fd09cb44ac4edce68b237',
 'me/copimine/fabric/dungeon/BuilderScreen$NavState.class':'638d0db2f207513021d58e3dc21c5b86826c4220103f8ed3c8021a1e17f28211',
 'me/copimine/fabric/dungeon/DungeonLogicEngine.class':'cb1b636766a98e6274ca14a00685f366b29523146709bc9b0d7d855565e1d754',
 'me/copimine/fabric/dungeon/DungeonLogicEngine$LiveSlot.class':'2dad2a52da89ea6e0e534683f5e490f6702ab7fae953606f25fd65de98abb326',
}
with zipfile.ZipFile(a.jar) as base:
    for name,expected in expected_full.items():
        assert hashlib.sha256(base.read(name)).hexdigest()==expected,'independent full-source overlap: '+name

root=Path(__file__).resolve().parent
src=root/'src'; a.out.parent.mkdir(parents=True,exist_ok=True); build=Path(tempfile.mkdtemp(prefix='r141-dungeon-build-',dir=a.out.parent)); classes=build/'output'; tool=build/'tool'; classes.mkdir(parents=True,exist_ok=True)
libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
asm=[p for p in libs if '/org/ow2/asm/' in p.as_posix()]
compile_java(a.jdk,[a.lab/'client-api.jar',a.jar,*libs],[src/'DungeonLogicEngine.java',src/'BuilderScreen.java'],classes,build/'engine.args')
compile_java(a.jdk,asm,[src/'PatchDungeonAdmin.java'],tool,build/'patch.args')
subprocess.run([str(a.jdk/'bin'/('java.exe' if os.name=='nt' else 'java')),'-Xmx384m','-XX:ActiveProcessorCount=2','-cp',os.pathsep.join(map(str,[tool,*asm])),'PatchDungeonAdmin',str(a.jar),str(classes)],check=True)
patch={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
with zipfile.ZipFile(a.jar) as base:
    patch={name:b for name,b in patch.items() if b!=base.read(name)}
# Added source fields shift the ParsedZone record's line numbers only. Preserve
# its exact shipped bytes after verifying executable instructions/descriptors.
name='me/copimine/fabric/dungeon/BuilderScreen$ParsedZone.class'
if name in patch:
    javap=a.jdk/'bin'/('javap.exe' if os.name=='nt' else 'javap')
    class_name=name.removesuffix('.class').replace('/','.')
    old_code=subprocess.check_output([str(javap),'-p','-c','-classpath',str(a.jar),class_name])
    new_code=subprocess.check_output([str(javap),'-p','-c','-classpath',str(classes),class_name])
    assert old_code==new_code,'inner record actually changed'
    patch.pop(name)

assert set(patch)=={'me/copimine/fabric/dungeon/DungeonModule.class','me/copimine/fabric/dungeon/DungeonLogicEngine.class','me/copimine/fabric/dungeon/DungeonLogicEngine$LiveSlot.class','me/copimine/fabric/dungeon/BuilderScreen.class','me/copimine/client/admin/AdminHubScreen.class','me/copimine/fabric/admin/AdminHubServer.class'},set(patch)
with zipfile.ZipFile(a.jar) as old,zipfile.ZipFile(a.out,'w') as new:
    for info in old.infolist():new.writestr(info,patch.get(info.filename) if info.filename in patch else old.read(info))
with zipfile.ZipFile(a.out) as new,zipfile.ZipFile(a.jar) as old:
    changed={name for name in old.namelist() if old.read(name)!=new.read(name)}
    assert changed==set(patch),changed
    assert old.namelist()==new.namelist()
print("R141_DUNGEON_ARTIFACT",hashlib.sha256(a.out.read_bytes()).hexdigest(),json.dumps(sorted(patch)),flush=True)

shutil.rmtree(build) # only this invocation's fresh private build directory
