#!/usr/bin/env python3
import hashlib, json, pathlib, sys, zipfile
p=pathlib.Path
BASE='8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df'
scope={'me/copimine/client/'+n for n in ('WaveFiveFogMesh','WaveFiveFogRenderer','WaveFiveFogClock')}
scope.add('me/copimine/fabric/event/WaveFiveEncounter')
base, classes, out=map(p,sys.argv[1:]); sha=lambda b:hashlib.sha256(b).hexdigest()
assert base.is_file() and sha(base.read_bytes())==BASE,'wrong live baseline'
assert not out.exists(),'avoid overwriting an existing candidate'
compiled={str(c.relative_to(classes)):c.read_bytes() for c in sorted(classes.rglob('*.class'))}
def root(n):return n[:-6].split('$')[0]
assert compiled and all(root(n) in scope for n in compiled),set(compiled)
# The private holders and public geometry value records have unchanged
# fields and behavior. Only their owning implementations are replaced.
patch={n:v for n,v in compiled.items() if '$' not in n}
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as new:
    seen=set(old.namelist()); assert len(seen)==len(old.namelist())
    own={n for n in seen if n.endswith('.class') and root(n) in scope}
    assert own<=set(compiled),(own-set(compiled))
    assert set(compiled)-own=={'me/copimine/client/WaveFiveFogClock.class'},set(compiled)-own
    assert set(patch)=={n+'.class' for n in scope}
    for i in old.infolist():new.writestr(i,patch.get(i.filename,old.read(i)))
    for n in sorted(set(patch)-seen):
        i=zipfile.ZipInfo(n);i.compress_type=zipfile.ZIP_DEFLATED;new.writestr(i,patch[n])
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out) as new:
    assert new.testzip() is None
    oldn,newn=set(old.namelist()),set(new.namelist());assert not oldn-newn
    delta={n for n in sorted(newn) if n not in oldn or old.read(n)!=new.read(n)}
    assert delta<=set(patch) and all(new.read(n)==patch[n] for n in patch)
    vals={n:sha(new.read(n)) for n in sorted(delta)}
print(json.dumps({'baseSha256':BASE,'candidateSha256':sha(out.read_bytes()),'changed':vals},indent=2))
