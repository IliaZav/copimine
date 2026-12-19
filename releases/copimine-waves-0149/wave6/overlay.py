#!/usr/bin/env python3
'''Only four reviewed Wave VI class families; never modify release metadata or assets.'''
from pathlib import Path
import hashlib, json, zipfile, sys
BASE='8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df'
FAMILIES={
 'me/copimine/fabric/SiegeBattery.class',
 'me/copimine/fabric/SiegeBattery$Contact.class',
 'me/copimine/fabric/SiegeBattery$Shot.class',
 'me/copimine/fabric/SiegeBatteryWarning.class',
 'me/copimine/client/SiegeBatteryTellMesh.class',
 'me/copimine/client/SiegeSpellMesh.class',
}
def digest(data):return hashlib.sha256(data).hexdigest()
base,classes,out=map(Path,sys.argv[1:]);assert digest(base.read_bytes())==BASE,'wrong official input'
patch={f.relative_to(classes).as_posix():f.read_bytes() for f in classes.rglob('*.class')}
assert set(patch)==FAMILIES,(FAMILIES-set(patch),set(patch)-FAMILIES)
# The Contact record was not edited; retain its exact existing bytecode.
del patch['me/copimine/fabric/SiegeBattery$Contact.class']
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out,'x',compression=zipfile.ZIP_DEFLATED) as new:
    names=set(old.namelist());assert len(names)==len(old.namelist()) and {k for k in FAMILIES if k not in {'me/copimine/fabric/SiegeBatteryWarning.class','me/copimine/client/SiegeBatteryTellMesh.class'}}<=names
    for entry in old.infolist():new.writestr(entry,patch.get(entry.filename,old.read(entry)))
    for name in sorted(patch.keys()-names):
        entry=zipfile.ZipInfo(name,(1980,1,1,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED
        new.writestr(entry,patch[name])
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out) as new:
    original=set(old.namelist());assert new.testzip() is None and original<=set(new.namelist())
    changed={name:digest(new.read(name)) for name in new.namelist() if name not in original or new.read(name)!=old.read(name)}
    assert set(changed)==set(patch),changed
    print(json.dumps({'baseSha':BASE,'layerSha':digest(out.read_bytes()),'changed':changed},sort_keys=True))
