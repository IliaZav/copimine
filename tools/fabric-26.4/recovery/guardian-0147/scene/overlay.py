#!/usr/bin/env python3
"""Apply the approved visual-only families without touching manifest or server/wire bytes."""
from pathlib import Path
import hashlib, re, sys, zipfile

base, classes, out = map(Path, sys.argv[1:]); assert base.resolve()!=out.resolve()
client=classes/'me/copimine/client'; patch={}
family=re.compile(r'(SealArenaRevealRenderer|SealArenaRevealMesh|SealCeilingRift|SealVictoryMesh|SealCollapseDebrisLease)(?:\$[A-Za-z0-9_]+)?\.class\Z')
for p in client.glob('*.class'):
    if family.fullmatch(p.name):patch['me/copimine/client/'+p.name]=p.read_bytes()
assert {n.split('/')[-1].split('$')[0].removesuffix('.class') for n in patch}==set(family.pattern.split('(')[1].split(')')[0].split('|'))
with zipfile.ZipFile(base) as old, zipfile.ZipFile(out,'w') as new:
    was=set(old.namelist()); assert len(was)==len(old.namelist()),'duplicate input entries'
    for member in old.infolist():
        new.writestr(member,patch.get(member.filename) or old.read(member))
    for name in sorted(patch.keys()-was):
        f=zipfile.ZipInfo(name,(1980,1,1,0,0,0));f.compress_type=zipfile.ZIP_DEFLATED;f.external_attr=0o644<<16
        new.writestr(f,patch[name])
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out) as new:
    expected={n for n in patch if n not in old.namelist() or old.read(n)!=patch[n]}
    changed={n for n in new.namelist() if n not in old.namelist() or old.read(n)!=new.read(n)}
    assert changed==expected and all(family.fullmatch(n.split('/')[-1]) for n in changed)
    assert set(old.namelist()).issubset(new.namelist())
    assert old.read('fabric.mod.json')==new.read('fabric.mod.json')
    print('PHASE_IV_CLIENT_OVERLAY_PASS',len(changed),'entries changed; no server/wire/resources/manifest changes')
    for n in sorted(changed): print(n)
with out.open('rb') as f: print('PHASE_IV_CLIENT_ARTIFACT_SHA256',hashlib.file_digest(f,'sha256').hexdigest())
