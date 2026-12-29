"""Compile only the administration, editor route guide and practice restoration on the exact R108 release."""
from pathlib import Path
import tempfile,hashlib,zipfile,subprocess,os,sys,json
src=Path(__file__).resolve().parent
base=Path(sys.argv[1])
target=Path("CopiMine-R109-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest()=="47bd9cce8dea4f2dae81320e5351cf222567670908316bbe86363fdfe262b6b4"
libs=[p for d in ("versions","libraries","api") for p in sorted((Path("lab")/d).rglob("*.jar"))]
with tempfile.TemporaryDirectory() as work:
    for folder in ("src","client"):
        cp=[work,base,*(["map74/client-api.jar"] if folder=="client" else []),*libs]
        subprocess.run(["javac","--release","25","-proc:none","-encoding","UTF-8","-d",work,"-cp",os.pathsep.join(map(str,cp)),*sorted((src/folder).rglob("*.java"))],check=True)
    files={p.relative_to(work).as_posix():p.read_bytes() for p in Path(work).rglob("*.class")}
    with zipfile.ZipFile(base) as old,zipfile.ZipFile(target.with_suffix('.partial'),'w') as new:
        meta=json.loads(old.read('fabric.mod.json'))
        meta['custom']['copimine:command_revision']='R109'
        files['fabric.mod.json']=json.dumps(meta,ensure_ascii=False,indent=2).encode()
        for i in old.infolist():
            new.writestr(i,files.pop(i.filename,old.read(i)))
        for k in sorted(files):
            new.writestr(zipfile.ZipInfo(k,(2026,12,29,0,0,0)),files[k],compress_type=8)
        new.comment=old.comment
    target.with_suffix('.partial').replace(target)
print(target,hashlib.sha256(target.read_bytes()).hexdigest())
