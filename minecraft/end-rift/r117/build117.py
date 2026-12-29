"""R117: studio usability and read-only previews on exact R116/D16; no game rule changes."""
from pathlib import Path
import os,sys,zipfile,io,json,hashlib,subprocess,tempfile
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
sha=lambda b:hashlib.sha256(b).hexdigest()
prior='ea58c4f49e60ac8d8813fe32ffff105811f1e658ed311c92aaad839ede2980fd'
assert sha(base.read_bytes())==prior
nested_name='META-INF/jars/copimine-dungeon-workshop-d16.jar'
marker='META-INF/copimine-dungeon-studio.json'
old_nested='e7baf9e4e10e22678ef5c4877c4174c300f7c8a7be602778e3e44f75714056db'
with zipfile.ZipFile(base) as z: nested=z.read(nested_name)
assert sha(nested)==old_nested
lab=Path(os.environ['COPIMINE_LAB_ROOT'])
jdk=Path(os.environ['JAVA_HOME'])/'bin/javac.exe'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
allowed=tuple('me/copimine/fabric/dungeon/'+v for v in ('StudioScreen','StudioClient','ZoneViewer','ZoneInspector'))
with tempfile.TemporaryDirectory() as work:
    work=Path(work);nh=work/'D16.jar';nh.write_bytes(nested);classes=work/'classes';classes.mkdir()
    cp=os.pathsep.join(map(str,[nh,base,lab.parent/'map74/client-api.jar',*libs]))
    subprocess.run([str(jdk),'--release','25','-proc:none','-encoding','UTF-8','-d',str(classes),'-cp',cp,*map(str,sorted((src/'client').rglob('*.java'))),*map(str,sorted((src/'src').rglob('*.java')))],check=True)
    changed={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
    assert all(any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in changed)
    assert all(x+'.class' in changed for x in allowed)
    mem=io.BytesIO()
    with zipfile.ZipFile(nh) as a,zipfile.ZipFile(mem,'w') as b:
        for i in a.infolist():
            if i.filename in changed:
                info=zipfile.ZipInfo(i.filename,(2026,12,30,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;b.writestr(info,changed.pop(i.filename))
            else:b.writestr(i,a.read(i))
        for k,v in sorted(changed.items()):
            info=zipfile.ZipInfo(k,(2026,12,30,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;b.writestr(info,v)
    new_nested=mem.getvalue()
    with zipfile.ZipFile(nh) as a,zipfile.ZipFile(io.BytesIO(new_nested)) as b:
        assert set(a.namelist())<=set(b.namelist())
        diff={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
        assert all(any(n==x+'.class' or n.startswith(x+'$') for x in allowed) for n in diff)
        print('Nested exact changed files',sorted(diff))
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out.with_suffix('.partial'),'w') as b:
        for i in a.infolist():
            data=a.read(i)
            if i.filename==nested_name:data=new_nested
            elif i.filename==marker:
                meta=json.loads(data);meta.update(release='0.15.2-dungeon-r117',prior=prior,nestedSha256=sha(new_nested));data=(json.dumps(meta,sort_keys=True)+'\n').encode()
            elif i.filename=='fabric.mod.json':
                meta=json.loads(data);meta.setdefault('custom',{})['copimine:dungeon_studio_revision']='R117';data=json.dumps(meta,ensure_ascii=False,indent=2).encode()
            b.writestr(i,data)
    out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
    assert set(a.namelist())==set(b.namelist())
    assert {n for n in a.namelist() if a.read(n)!=b.read(n)}=={nested_name,marker,'fabric.mod.json'}
print(out,sha(out.read_bytes()),out.stat().st_size,'D16 nested SHA',sha(new_nested))

