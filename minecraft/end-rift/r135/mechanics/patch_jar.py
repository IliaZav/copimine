"""Apply Wave I method-specific patches to exact release or already merged visual candidate.

No in-place write, no new config, preserve every other ZIP entry byte-for-byte.
"""
import argparse,hashlib,os,subprocess,tempfile,zipfile
from pathlib import Path
from build import compile_java,ROOT
BASE_SHA='eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def run(a):
    assert a.base.resolve()!=a.out.resolve() and not a.out.exists()
    if not a.integration: assert sha(a.base)==BASE_SHA,'Expected exact R134 base; --integration allows already patched visual candidate'
    libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    asm=[p for p in libs if p.name.startswith('asm-') or p.name.startswith('asm.')]
    assert any(p.name.startswith('asm-tree-') for p in asm) and any(p.name.startswith('asm-9') for p in asm)
    with tempfile.TemporaryDirectory(dir=ROOT) as td:
        tmp=Path(td); helper=tmp/'helper'; patcher=tmp/'patcher'
        compile_java(a.jdk,[a.base,*libs],[ROOT/'src/WaveOneHordeBudget.java'],helper,tmp/'helper.args')
        compile_java(a.jdk,asm,[ROOT/'buildtool/PatchWaveOneHorde.java'],patcher,tmp/'patcher.args')
        java=str(a.jdk/'bin/java.exe')
        ops={'escort':'me/copimine/fabric/event/WaveOneRitual.class',
             'hunters':'me/copimine/fabric/event/ChargePursuit.class'}
        if not a.counts_only: ops['damage']='me/copimine/fabric/RiftServer.class'
        entries={}
        with zipfile.ZipFile(a.base) as z:
            assert z.testzip() is None
            for op,entry in ops.items():
                source=tmp/(op+'.input.class');dest=tmp/(op+'.output.class')
                source.write_bytes(z.read(entry))
                subprocess.run([java,'-cp',os.pathsep.join(map(str,[patcher,*asm])),'PatchWaveOneHorde',op,str(source),str(dest)],check=True)
                entries[entry]=dest.read_bytes()
            new='me/copimine/fabric/event/WaveOneHordeBudget.class'
            assert new not in z.namelist(),'Already patched base'
            entries[new]=(helper/new).read_bytes()
            with zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
                for i in z.infolist():out.writestr(i,entries.pop(i.filename,z.read(i)))
                for n,b in entries.items():out.writestr(n,b)
                out.comment=z.comment
        with zipfile.ZipFile(a.base) as base,zipfile.ZipFile(a.out) as out:
            assert out.testzip() is None and len(out.namelist())==len(set(out.namelist()))
            changed=set(n for n in base.namelist() if base.read(n)!=out.read(n))
            added=set(out.namelist())-set(base.namelist())
            assert changed==set(ops.values()) and added=={new}
            print('BASE_SHA',sha(a.base),'CANDIDATE_SHA',sha(a.out))
            for n in sorted(changed):print('CHANGE',n)
            for n in sorted(added):print('ADD',n)
            print('REMOVE none')
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','out','jdk','lab'):p.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--integration',action='store_true')
    p.add_argument('--counts-only',action='store_true')
    run(p.parse_args())
