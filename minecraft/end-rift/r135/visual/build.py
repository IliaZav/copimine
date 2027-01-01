from pathlib import Path
import argparse, hashlib, subprocess, zipfile, os, tempfile, json
ROOT=Path(__file__).parent
BASE_SHA='eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038'
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def javac(jdk,cp,sources,dst,tmp,tag):
    dst.mkdir(parents=True,exist_ok=True)
    argfile=tmp/(tag+'.args')
    quote=lambda p:'"'+str(p).replace('\\','/')+'"'
    argfile.write_text('\n'.join(['--release','25','-proc:none','-encoding','UTF-8','-cp',quote(os.pathsep.join(map(str,cp))),'-d',quote(dst),*map(quote,sources)]),'utf8')
    subprocess.run([str(jdk/'bin/javac'),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','@'+str(argfile)],check=True)
def main(a):
    assert sha(a.base)==BASE_SHA,'wrong R134'
    assert not a.out.exists() and a.out.resolve()!=a.base.resolve()
    deps=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    asm=[p for p in deps if p.name.startswith('asm') and 'org' in p.parts]
    assert asm
    with tempfile.TemporaryDirectory(dir=a.out.parent) as temp:
        temp=Path(temp);classes=temp/'classes';tools=temp/'tools';compiled={}
        javac(a.jdk,[a.base,*deps],sorted((ROOT/'src').rglob('*.java')),classes,temp,'server')
        javac(a.jdk,[a.base,a.client_jar,classes,*deps,*a.client_libs.rglob('*.jar')],sorted((ROOT/'client').rglob('*.java')),classes,temp,'client')
        javac(a.jdk,asm,[ROOT/'tools/PatchWaveOneVisual.java'],tools,temp,'patch')
        target='me/copimine/fabric/event/WaveOneRitual.class'
        old=temp/'WaveOneRitual.class'
        with zipfile.ZipFile(a.base) as z:old.write_bytes(z.read(target))
        patched=classes/target;patched.parent.mkdir(parents=True,exist_ok=True)
        subprocess.run([str(a.jdk/'bin/java'),'-cp',os.pathsep.join(map(str,[tools,*asm])),'PatchWaveOneVisual',str(old),str(patched)],check=True)
        compiled={p.relative_to(classes).as_posix():p for p in classes.rglob('*.class')}
        # These two original nested layer classes remain byte-for-byte, unregistered. Source
        # retains their private member ABI and nest membership for archive compatibility.
        for n in ('MoltLayer','VeinLayer'):
            key='me/copimine/client/RiftRenderers$CarrierRenderer$'+n+'.class'
            assert key in compiled; del compiled[key]
        with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
            for info in z.infolist():
                key=info.filename
                if key not in compiled:out.writestr(info,z.read(info))
            for n,path in sorted(compiled.items()):out.write(path,n)
    with zipfile.ZipFile(a.base) as old, zipfile.ZipFile(a.out) as new:
        x,y=set(old.namelist()),set(new.namelist())
        assert len(y)==len(new.namelist()) and new.testzip() is None
        delta={'added':sorted(y-x),'removed':sorted(x-y),'modified':sorted(n for n in x&y if old.read(n)!=new.read(n))}
        assert not delta['removed'] and all(n.endswith('.class') for n in delta['added']+delta['modified'])
        assert all(n in compiled for n in delta['added']+delta['modified'])
        for n,digest in {'end_rift_user_enderman':'a9a154f232919627451431e3f3874c9e850f23e531eae2cfe2a4a9cc16edf447','end_rift_user_enderman_scream':'94e5da3293de4c95ea975eddb9b24a62b816616d0eb7fbddf007c33f506563cd'}.items():
            data=new.read('assets/copimineclient/textures/entity/'+n+'.png')
            assert hashlib.sha256(data).hexdigest()==digest
    report={'base':BASE_SHA,'candidate':sha(a.out),**delta}
    print(json.dumps(report,indent=2));a.out.with_suffix('.entries.json').write_text(json.dumps(report,indent=2)+'\n','utf8')
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','out','jdk','lab','client-jar','client-libs'):p.add_argument('--'+arg,type=Path,required=True)
    main(p.parse_args())
