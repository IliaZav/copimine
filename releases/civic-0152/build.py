"""Build the 26.4 patch with JDK 25 from the installed, pinned combined mod."""
from pathlib import Path
import tempfile, hashlib, subprocess, sys, json, zipfile, os
lib, base = [Path(p).resolve() for p in sys.argv[1:]]
if hashlib.sha256(base.read_bytes()).hexdigest() != 'f72ff41b92087809c72107ef68e9480e8696114c280f25d668247d3d899a4425':
    raise ValueError('Expected the signed-off 0.15.1 combined build')
root = Path(__file__).resolve().parent
repo = root.parents[1]
admin = repo/'tools/fabric-26.4/recovery/platform-quality-0148/runtime/me/copimine/client/AdminScreen.java'
out = base.with_name("CopiMine-0.15.2+26.4.jar")
sources = [admin,repo/"tools/fabric-26.4/recovery/player-services-0143/src/me/copimine/fabric/artifacts/Artifacts.java",repo/"tools/fabric-26.4/recovery/ar-audit-0144/patches/me/copimine/fabric/artifacts/ShopPowers.java",repo/"tools/fabric-26.4/src/artifacts/ShopTools.java",
           repo/"tools/fabric-26.4/recovery/guardian-0147/scene/src/SealArenaRevealMesh.java",
           *sorted((root/'src').rglob('*.java'))]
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
    meta['version'] = '0.15.2+26.4'
    meta["entrypoints"]["server"].append("me.copimine.civic.GroupActions")
    files['fabric.mod.json'] = encode(meta)
    for name in old.namelist():
        if not name.endswith('/'):
            files.setdefault(name, old.read(name))
    with zipfile.ZipFile(out,'w') as new:
        for name,data in sorted(files.items()):
            new.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=7)
print(out, hashlib.sha256(out.read_bytes()).hexdigest())
