"""Pinned R118+original PE 2.15.2 native state/item extension. No security bypass."""
from pathlib import Path
import os,sys,zipfile,io,json,hashlib,subprocess,tempfile
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
sha=lambda b:hashlib.sha256(b).hexdigest()
prior='721db4a3e8ea003192cf766b78769c2189a4af462441fb5a84e01cd7453ba505'
assert sha(base.read_bytes())==prior
lab=Path(os.environ['COPIMINE_LAB_ROOT']);jdk=Path(os.environ['JAVA_HOME'])/'bin'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
pe=Path(os.environ['COPIMINE_PE_API_JAR']);key=Path(os.environ['COPIMINE_PE_KEY_JAR'])
assert sha(pe.read_bytes())=='84b1e3d77d600da703033c013ca246f8385676c8c6acbe6a0632919f3c9f087b'
assert sha(key.read_bytes())=='23617ecb49c400672988503ee53afc21955bab402983ef3ef737eaee70e7bc35'
allowed=tuple('me/copimine/fabric/anticheat/'+n for n in ('NativeServiceBlockRegistry','PacketEventsItemRegistryBridge'))
with tempfile.TemporaryDirectory() as work:
    work=Path(work)
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(work),'-cp',os.pathsep.join(map(str,[base,pe,key,*libs])),*map(str,sorted((src/'src').rglob('*.java')))],check=True)
    file={p.relative_to(work).as_posix():p.read_bytes() for p in work.rglob('*.class')}
    assert all(any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in file)
    # Exact item nested classes unchanged are copied intact.
    marker='META-INF/copimine-pe-service-blocks.json'
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out.with_suffix('.partial'),'w') as b:
        for i in a.infolist():
            data=a.read(i)
            if i.filename in file:data=file.pop(i.filename)
            elif i.filename=='fabric.mod.json':
                meta=json.loads(data);meta.setdefault('custom',{})['copimine:packetevents_registry_revision']='R119';data=json.dumps(meta,ensure_ascii=False,indent=2).encode()
            b.writestr(i,data)
        file[marker]=(json.dumps({'release':'R119','prior':prior,'scope':'3 native service block state and item registries, no exemptions'},sort_keys=True)+'\n').encode()
        for n,data in sorted(file.items()):
            i=zipfile.ZipInfo(n,(2026,12,30,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;b.writestr(i,data)
    out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
    assert set(a.namelist())<=set(b.namelist())
    actual={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
    assert all(n in ('fabric.mod.json',marker) or any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in actual)
    print('Changed',sorted(actual))
print(out,sha(out.read_bytes()),out.stat().st_size)
