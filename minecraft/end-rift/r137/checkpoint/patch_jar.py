from pathlib import Path
import argparse,hashlib,subprocess,zipfile,os,tempfile,json
from build import compile_java,ROOT
BASE_SHA='a074e59f2ba73ad57405183679b0e4e532fe110d30bb58e6d42f0e3347ab69c1'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def run(a):
    assert not a.out.exists() and a.base.resolve()!=a.out.resolve()
    if not a.integration: assert sha(a.base)==BASE_SHA
    deps=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    asm=[p for p in deps if p.name.startswith('asm') and 'org' in p.parts]
    assert asm
    with tempfile.TemporaryDirectory(dir=ROOT) as td:
        tmp=Path(td);classes=tmp/'classes';tools=tmp/'tools'
        # Server-neutral channel and wire plus server helper.
        source=[ROOT/'src'/n for n in ('ChargeChannel.java','CheckpointWire.java','CheckpointServer.java')]
        compile_java(a.jdk,[a.base,*deps],source,classes,tmp/'server.args')
        compile_java(a.jdk,[classes,a.base,a.client_jar,*deps,*a.client_libs.rglob('*.jar')],[ROOT/'src/CheckpointHud.java'],classes,tmp/'client.args')
        compile_java(a.jdk,asm,[ROOT/'tools/PatchCheckpoint.java'],tools,tmp/'patch.args')
        replacements={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
        ops={'service':'me/copimine/fabric/event/RiftService.class','hud':'me/copimine/client/EventHud.class'}
        with zipfile.ZipFile(a.base) as z:
            assert z.testzip() is None
            for op,entry in ops.items():
                source=tmp/(op+'.input.class');dest=tmp/(op+'.output.class')
                source.write_bytes(z.read(entry))
                subprocess.run([str(a.jdk/'bin/java.exe'),'-cp',os.pathsep.join(map(str,[tools,*asm])),'PatchCheckpoint',op,str(source),str(dest)],check=True)
                replacements[entry]=dest.read_bytes()
            # Preserve public ABI; no replacement or config outside these classes.
            expect_changed={'me/copimine/fabric/event/ChargeChannel.class','me/copimine/fabric/event/ChargeChannel$Hold.class','me/copimine/fabric/event/ChargeChannel$Progress.class',*ops.values()}
            expect_added={'me/copimine/fabric/event/CheckpointWire.class','me/copimine/fabric/event/CheckpointServer.class','me/copimine/client/CheckpointHud.class'}
            assert set(replacements)==expect_changed|expect_added
            assert not (set(z.namelist())&expect_added)
            # Do not silently overwrite a different ChargeChannel from another patch.
            if a.integration:
                with zipfile.ZipFile(a.reference) as ref:
                    for n in expect_changed-set(ops.values()):assert z.read(n)==ref.read(n),n+' differs from R136'
            with zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
                for i in z.infolist():out.writestr(i,replacements.get(i.filename,z.read(i)))
                for n in sorted(expect_added):out.writestr(n,replacements[n])
                out.comment=z.comment
        with zipfile.ZipFile(a.base) as old,zipfile.ZipFile(a.out) as new:
            x,y=set(old.namelist()),set(new.namelist())
            assert new.testzip() is None and len(new.namelist())==len(y)
            delta={'added':sorted(y-x),'removed':sorted(x-y),'modified':sorted(n for n in x&y if old.read(n)!=new.read(n))}
            assert not delta['removed'] and set(delta['added'])==expect_added and set(delta['modified'])<=expect_changed
            assert set(ops.values())<=set(delta['modified'])
            report={'base':sha(a.base),'candidate':sha(a.out),**delta}
            print(json.dumps(report,indent=2));a.out.with_suffix('.entries.json').write_text(json.dumps(report,indent=2)+'\n','utf8')
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','out','jdk','lab','client-jar','client-libs'):p.add_argument('--'+arg,type=Path,required=True)
    p.add_argument('--integration',action='store_true');p.add_argument('--reference',type=Path)
    a=p.parse_args()
    if a.integration:assert a.reference is not None and sha(a.reference)==BASE_SHA
    run(a)
