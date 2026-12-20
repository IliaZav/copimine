"""Build the 26.4 patch with JDK 25 from the installed, pinned combined mod."""
from pathlib import Path
import tempfile, hashlib, subprocess, sys, json, zipfile, os
lib, base = [Path(p).resolve() for p in sys.argv[1:]]
if hashlib.sha256(base.read_bytes()).hexdigest() != '09ace174ac0ec9e268a3f6fd80e872c5f1491bbba2cceefa769f68ffbfdc2574':
    raise ValueError('Expected the signed-off 0.15.0 combined build')
root = Path(__file__).resolve().parent
repo = root.parents[1]
elections = root.parent/'copimine-platform-0150/elections/src/me/copimine/fabric/election'
admin = repo/'tools/fabric-26.4/recovery/platform-quality-0148/runtime/me/copimine/client/AdminScreen.java'
out = base.with_name("CopiMine-0.15.1+26.4.jar")
sources = [repo/'tools/fabric-26.4/src/TripVisuals.java',admin, elections/'ElectionModule.java', elections/'ElectionMenus.java', *sorted((root/'src').rglob('*.java'))]
recovery = repo/'tools/fabric-26.4/recovery'
sources.extend([recovery/'guardian-0147/scene/src/SealCeilingRift.java',
                recovery/'player-services-0143/src/me/copimine/fabric/LabScreen.java',
                recovery/'gameplay-0146/bank/src/me/copimine/fabric/ServiceScreen.java'])
def encode(o):
    return json.dumps(o, ensure_ascii=False, indent=2).encode()
with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(base) as old:
    work = Path(tmp)
    classes = work/'classes'
    cp = [base, lib/'client.jar', *sorted((lib/'libraries').rglob('*.jar'))]
    for jar in [lib/'server.jar',lib/'fabric-api-0.169.4+26.4.jar']:
        with zipfile.ZipFile(jar) as z:
            for n in z.namelist():
                if n.endswith('.jar') and n.startswith(('META-INF/libraries/','META-INF/jars/')):
                    path = work/f'{len(cp)}.jar'
                    path.write_bytes(z.read(n))
                    cp.append(path)
    subprocess.run(['javac','--release','25','-encoding','UTF-8','-proc:none','-g:none','-cp',
                    os.pathsep.join(map(str,cp)),'-d',str(classes),*map(str,sources)],check=True)
    files = {path.relative_to(folder).as_posix():path.read_bytes()
             for folder in [classes, root/'resources'] for path in sorted(folder.rglob('*')) if path.is_file()}
    meta = json.loads(old.read('fabric.mod.json'))
    meta['version'] = '0.15.1+26.4'
    for side in ['client','server']:
        name = f'copimine.civic151.{side}.mixins.json'
        if name in files:
            meta['mixins'].append(dict(config=name,environment=side))
    files['fabric.mod.json'] = encode(meta)
    for name in old.namelist():
        if not name.endswith('/'):
            files.setdefault(name, old.read(name))
    with zipfile.ZipFile(out,'w') as new:
        for name,data in sorted(files.items()):
            new.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=7)
print(out, hashlib.sha256(out.read_bytes()).hexdigest())
