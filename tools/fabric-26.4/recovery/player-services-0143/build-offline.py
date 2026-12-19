#!/usr/bin/env python3
"""Build the pinned source-only UI overlay. No download, no deployment, no framework modifications."""
from pathlib import Path
import argparse, hashlib, json, subprocess, tempfile, zipfile

repo = Path(__file__).resolve().parent
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--base', type=Path, required=True)
p.add_argument('--javac', type=Path, required=True)
p.add_argument('--classpath', required=True, help='Exact 26.4 client/server, Fabric Loader/API compile jars, and their fixed libraries.')
p.add_argument('--output', type=Path, required=True)
a = p.parse_args()

def sha(x): return hashlib.sha256(x).hexdigest()

def write(z,n,b):
    info=zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)); info.compress_type=zipfile.ZIP_DEFLATED; info.external_attr=0o644<<16
    z.writestr(info,b,compresslevel=9)

m=json.loads((repo/'jar-manifest.json').read_text())
if sha(a.base.read_bytes())!=m['base']: raise SystemExit('Wrong exact base')
with tempfile.TemporaryDirectory() as td:
    out=Path(td)
    files=sorted((repo/'src').rglob('*.java'))
    subprocess.run([str(a.javac),'--release','25','-proc:none','-encoding','UTF-8','-cp',str(a.base)+':'+a.classpath,'-d',str(out),*map(str,files)],check=True)
    changes={f.relative_to(out).as_posix():f.read_bytes() for f in out.rglob('*.class')}
    changes.update({f.relative_to(repo/'resources').as_posix():f.read_bytes() for f in (repo/'resources').rglob('*') if f.is_file()})
    changes['fabric.mod.json']=(repo/'fabric.mod.json').read_bytes()
    known={n['name']:n['new'] for n in m['changes']}|{n['name']:n['sha256'] for n in m['additions']}
    for key,expected in known.items():
        if key not in changes or sha(changes[key])!=expected: raise SystemExit('Unexpected change: '+key)
    with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.output,'w') as w:
        for n in z.namelist():
            value=z.read(n); added=changes.pop(n,value)
            if value!=added and n not in known:raise SystemExit('Unauthorized replacement: '+n)
            write(w,n,added)
        for n,b in sorted(changes.items()):
            if n not in known: raise SystemExit('Unexpected new entry: '+n)
            write(w,n,b)
if sha(a.output.read_bytes())!=m['jar']:raise SystemExit('Whole JAR differs; use the pinned JDK 25 and runtime compile jars')
print('COPIMINE_PLAYER_NATIVE_REPRODUCED_PASS '+m['jar'])
