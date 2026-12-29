"""Pinned R120 + only existing brewing UI hints. No recipe, routing, item or persistence changes."""
from pathlib import Path
import os,sys,zipfile,json,hashlib,subprocess,tempfile
base=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve();src=Path(__file__).parent
sha=lambda b:hashlib.sha256(b).hexdigest()
prior='3a54ba96d6f5aad6a228a4f98425b67d5b5b198787759c34203d982743ba6d2c'
assert sha(base.read_bytes())==prior
lab=Path(os.environ['COPIMINE_LAB_ROOT']);jdk=Path(os.environ['JAVA_HOME'])/'bin'
libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
cp=os.pathsep.join(map(str,[base,*libs]));packages='src/me/copimine/fabric/brew/'
allowed={'me/copimine/fabric/brew/'+n+'.class' for n in ('BrewLabModule','BranchSlots','InlineTaps')};marker='META-INF/copimine-brew-hint-revision.json'
oldsrc=[src.parent/rev/packages/file for rev,file in [('r114','BrewLabModule.java'),('r107','InlineTaps.java'),('r105','BranchSlots.java')]]
with tempfile.TemporaryDirectory() as work:
    work=Path(work);old=work/'old';old.mkdir();new=work/'new';new.mkdir();classes=work/'classes';classes.mkdir();tool=work/'tool';tool.mkdir()
    for dest,files in ((old,oldsrc),(new,sorted((src/'src').rglob('*.java')))):
        subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(dest),'-cp',cp,*map(str,files)],check=True)
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-d',str(tool),'-cp',cp,str(src/'tools/Bind121.java')],check=True)
    res=subprocess.run([str(jdk/'java.exe'),'-cp',os.pathsep.join((str(tool),cp)),'Bind121',str(base),str(old),str(new),str(classes)])
    if res.returncode:
        for f in classes.glob('*.txt'):
            (src/f.name).write_bytes(f.read_bytes())
        raise SystemExit(res.returncode)
    changed={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')};assert set(changed)==allowed
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out.with_suffix('.partial'),'w') as b:
        for i in a.infolist():
            data=a.read(i)
            if i.filename in changed:data=changed.pop(i.filename)
            elif i.filename=='fabric.mod.json':
                meta=json.loads(data);meta.setdefault('custom',{})['copimine:brew_hint_revision']='R121';data=json.dumps(meta,ensure_ascii=False,indent=2).encode()
            b.writestr(i,data)
        changed[marker]=(json.dumps({'release':'R121','prior':prior,'scope':'existing brewing status and route hints only, includes R120 Phase IV cues'},sort_keys=True)+'\n').encode()
        for n,data in sorted(changed.items()):
            i=zipfile.ZipInfo(n,(2026,12,30,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;b.writestr(i,data)
    out.with_suffix('.partial').replace(out)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
    assert set(a.namelist())<=set(b.namelist())
    actual={n for n in b.namelist() if n not in a.namelist() or a.read(n)!=b.read(n)}
    assert actual==allowed|{'fabric.mod.json',marker},actual
    print('Changed',sorted(actual))
print(out,sha(out.read_bytes()),out.stat().st_size)
