"""Reproducibly patch only grief moderation classes and two existing client UI classes in exact R133."""
import argparse,hashlib,os,subprocess,zipfile,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent
BASE_SHA='42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def compile_java(jdk,cp,src,output,argfile):
    output.mkdir(exist_ok=True,parents=True)
    args=['--release','25','-proc:none','-encoding','UTF-8',
          '-cp',os.pathsep.join(map(str,cp)),'-d',str(output),*map(str,src)]
    argfile.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in args),encoding='utf-8')
    subprocess.run([str(jdk/'bin/javac.exe'),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','@'+str(argfile)],check=True)
def main(a):
    assert sha(a.base)==BASE_SHA,'Wrong base'
    assert a.out.resolve()!=a.base.resolve() and not a.out.exists()
    libs=[p for d in ('versions','libraries','api') for p in (a.lab/d).rglob('*.jar')]
    extras=ROOT/'build-deps/mixinextras.jar';extras.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(next((a.lab/'libraries').rglob('fabric-loader-0.20.1.jar'))) as z:
        extras.write_bytes(z.read('META-INF/jars/mixinextras-fabric-0.5.5.jar'))
    with tempfile.TemporaryDirectory(dir=ROOT) as td:
        tmp=Path(td);cls=tmp/'classes'
        compile_java(a.jdk,[a.base,extras,*libs],sorted((ROOT/'src').rglob('*.java')),cls,tmp/'server.args')
        compile_java(a.jdk,[cls,a.base,a.client,extras,*libs],sorted((ROOT/'client').rglob('*.java')),cls,tmp/'client.args')
        new={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')}
        families={p.relative_to(ROOT/f).with_suffix('').as_posix()
                  for f in ('src','client') for p in (ROOT/f).rglob('*.java')}
        for n in new:
            assert n[:-6].split('$')[0] in families,n
        with zipfile.ZipFile(a.base) as src,zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as dst:
            for i in src.infolist():
                n=i.filename
                if n.endswith('.class') and n[:-6].split('$')[0] in families:continue
                dst.writestr(i,src.read(i))
            for n,b in sorted(new.items()):dst.writestr(n,b)
            dst.comment=src.comment
        with zipfile.ZipFile(a.base) as src,zipfile.ZipFile(a.out) as dst:
            assert dst.testzip() is None and len(dst.namelist())==len(set(dst.namelist()))
            for i in src.infolist():
                if i.filename.endswith('.class') and i.filename[:-6].split('$')[0] in families:continue
                assert src.read(i)==dst.read(i.filename),i.filename
        print('PATCHED',len(new),'classes; other entries preserved byte-for-byte; SHA',sha(a.out),flush=True)
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','jdk','lab','client','out'):p.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
    main(p.parse_args())
