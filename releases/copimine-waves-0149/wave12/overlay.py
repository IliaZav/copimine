from pathlib import Path
import hashlib,json,sys,zipfile,copy
base,classes,resources,out=map(Path,sys.argv[1:])
assert not out.exists()
allowed={
 'me/copimine/fabric/event/ChargeChannel.class','me/copimine/fabric/event/ChargeChannel$Hold.class',
 'me/copimine/fabric/event/ChargeChannel$Progress.class',
 'me/copimine/fabric/waves12/FocusMaterial.class','me/copimine/fabric/waves12/WatcherDeathVisibility.class',
 'me/copimine/fabric/waves12/mixin/RiftEarlyWaveMixin.class',
 'me/copimine/fabric/waves12/mixin/WatcherRuptureVisibilityMixin.class',
 'me/copimine/client/CarrierThreadMesh.class','me/copimine/client/RuptureAshMesh.class',
 'me/copimine/client/waves12mixin/CarrierThreadMixin.class','me/copimine/client/waves12mixin/WatcherAshMeshMixin.class',
 'me/copimine/client/waves12mixin/WatcherSceneClockMixin.class',
 'me/copimine/client/waves12mixin/WatcherRuptureClockClientMixin.class',
}
configs={f'copimine.waves12-0149.{side}.mixins.json':side for side in ('server','client')}
updates={f.relative_to(classes).as_posix():f.read_bytes() for f in classes.rglob('*.class')}
assert set(updates)==allowed,(set(updates)-allowed,allowed-set(updates))
updates.update((n,(resources/n).read_bytes()) for n in configs)
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out,'x',compression=zipfile.ZIP_DEFLATED) as new:
    names=set(old.namelist());assert len(names)==len(old.namelist())
    for i in old.infolist():
        b=updates.get(i.filename,old.read(i))
        if i.filename=='fabric.mod.json':
            m=json.loads(b);m['mixins'].extend(dict(config=n,environment=s) for n,s in configs.items())
            b=(json.dumps(m,indent=2,ensure_ascii=False)+'\n').encode()
        new.writestr(copy.copy(i),b)
    for n in sorted(updates.keys()-names):
        i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED
        new.writestr(i,updates[n])
with zipfile.ZipFile(base) as old,zipfile.ZipFile(out) as new:
    assert new.testzip() is None
    diff=sorted(n for n in new.namelist() if n!='fabric.mod.json' and (n not in old.namelist() or old.read(n)!=new.read(n)))
    assert set(diff)<=set(updates) and set(old.namelist())<=set(new.namelist())
    s=hashlib.sha256(out.read_bytes()).hexdigest()
    result=dict(layer='wave12',sha256=s,jar=str(out),paths=diff,registrations=configs)
    print(json.dumps(result));out.with_suffix('.json').write_text(json.dumps(result,indent=2)+'\n')
