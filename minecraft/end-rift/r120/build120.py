"""Pinned R119; client visuals only. Preserve all original server gameplay and assets."""
from pathlib import Path
import os,sys,zipfile,json,hashlib,subprocess,tempfile
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
sha=lambda b:hashlib.sha256(b).hexdigest()
prior='60f5c9cbe1fc61cb8e6d23cd25b8065126744c2905adc5421aa47d49cd14ccd2'
assert sha(base.read_bytes())==prior
lab=Path(os.environ['COPIMINE_LAB_ROOT']);jdk=Path(os.environ['JAVA_HOME'])/'bin'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
client=lab.parent/'map74/client-api.jar'
allowed=set('me/copimine/client/'+n+'.class' for n in ('PhaseFourCueClock','PhaseFourMotion','LivingGrip','SealBodySweepClient'))
marker='META-INF/copimine-phase4-cue-sync.json'
with tempfile.TemporaryDirectory() as work:
    work=Path(work);classes=work/'classes';classes.mkdir();tool=work/'tool';tool.mkdir()
    cp=os.pathsep.join(map(str,[base,client,*libs]))
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(classes),'-cp',cp,*map(str,sorted((src/'client').rglob('*.java')))],check=True)
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-d',str(tool),'-cp',cp,str(src/'tools/Bind120.java')],check=True)
    subprocess.run([str(jdk/'java.exe'),'-cp',os.pathsep.join((str(tool),cp)),'Bind120',str(base),str(classes)],check=True)
    changed={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
    with zipfile.ZipFile(base) as z:
        for n in list(changed):
            if n not in allowed:
                assert n in ("me/copimine/client/LivingGrip$SmoothState.class","me/copimine/client/PhaseFourMotion$Spell.class") or changed[n]==z.read(n),n
                assert n in z.namelist(),n
                changed.pop(n)
    assert set(changed)==allowed
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out.with_suffix('.partial'),'w') as b:
        for i in a.infolist():
            data=a.read(i)
            if i.filename in changed:data=changed.pop(i.filename)
            elif i.filename=='fabric.mod.json':
                meta=json.loads(data);meta.setdefault('custom',{})['copimine:phase4_cue_revision']='R120';data=json.dumps(meta,ensure_ascii=False,indent=2).encode()
            b.writestr(i,data)
        changed[marker]=(json.dumps({'release':'R120','prior':prior,'scope':'existing Phase IV client motion timing, signed physical rails unchanged'},sort_keys=True)+'\n').encode()
        for n,data in sorted(changed.items()):
            i=zipfile.ZipInfo(n,(2026,12,30,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;b.writestr(i,data)
    out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
    assert set(a.namelist())<=set(b.namelist())
    actual={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
    assert actual==allowed|{'fabric.mod.json',marker},actual
    print('Changed',sorted(actual))
print(out,sha(out.read_bytes()),out.stat().st_size)
