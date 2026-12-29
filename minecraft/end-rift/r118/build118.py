"""Build exact R117-based R118. Only approved rune representation / core material artwork."""
from pathlib import Path
import os,sys,zipfile,io,json,hashlib,subprocess,tempfile
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
sha=lambda b:hashlib.sha256(b).hexdigest()
prior='f63e9089777fbd658031c682cab816d6f867f7dad5187f4b4c7b462a754cbae2'
assert sha(base.read_bytes())==prior
lab=Path(os.environ['COPIMINE_LAB_ROOT'])
jdk=Path(os.environ['JAVA_HOME'])/'bin'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
client=lab.parent/'map74/client-api.jar'
patches={'me/copimine/fabric/event/DungeonRiftEntry.class','me/copimine/fabric/event/InitialRuneMarkers.class',
'me/copimine/fabric/event/RiftService.class','me/copimine/client/RuneFloorVisual.class','me/copimine/client/CoreVoxelVisual.class',
'me/copimine/client/RiftStructures$SealRenderer.class','me/copimine/client/RiftStructures$CoreRenderer.class','me/copimine/w1vanilla/client/VanillaCoreRendererMixin.class'}
textures={'assets/copimineclient/textures/entity/'+n+'.png' for n in ('floor_rune','floor_rune_lit','rift_core_0','rift_core_1','rift_core_2','rift_core_3')}
with tempfile.TemporaryDirectory() as work:
    work=Path(work);classes=work/'classes';classes.mkdir();tool=work/'tool';tool.mkdir()
    with zipfile.ZipFile(base) as z:
        d=work/'D16.jar';d.write_bytes(z.read('META-INF/jars/copimine-dungeon-workshop-d16.jar'))
    cp=os.pathsep.join(map(str,[base,d,client,*libs]))
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(classes),'-cp',cp,*map(str,sorted((src/'client').rglob('*.java'))),*map(str,sorted((src/'src').rglob('*.java')))],check=True)
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-d',str(tool),'-cp',cp,str(src/'tools/Bind118.java')],check=True)
    subprocess.run([str(jdk/'java.exe'),'-cp',os.pathsep.join((str(tool),cp)),'Bind118',str(base),str(classes)],check=True)
    changed={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
    with zipfile.ZipFile(base) as z:
        for n in list(changed):
            if n not in patches:
                assert changed[n]==z.read(n),n
                changed.pop(n)
    assert set(changed)==patches
    for n in textures:changed[n]=(src/n).read_bytes()
    marker='META-INF/copimine-runes-core.json'
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out.with_suffix('.partial'),'w') as b:
        for i in a.infolist():
            data=a.read(i)
            if i.filename in changed:data=changed.pop(i.filename)
            elif i.filename=='fabric.mod.json':
                meta=json.loads(data);meta.setdefault('custom',{})['copimine:floor_rune_revision']='R118';data=json.dumps(meta,ensure_ascii=False,indent=2).encode()
            b.writestr(i,data)
        changed[marker]=(json.dumps({'release':'R118','prior':prior,'scope':'initial and inter-wave visual seals; core art, unchanged ritual'},sort_keys=True)+'\n').encode()
        for n,data in sorted(changed.items()):
            i=zipfile.ZipInfo(n,(2026,12,30,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;b.writestr(i,data)
    out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
    assert set(a.namelist())<=set(b.namelist())
    actual={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
    assert actual==patches|textures|{'fabric.mod.json',marker}, actual
    print('Changed',sorted(actual))
print(out,sha(out.read_bytes()),out.stat().st_size)
