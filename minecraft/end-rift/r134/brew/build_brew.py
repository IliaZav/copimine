from pathlib import Path
import argparse, hashlib, subprocess, zipfile, os, sys, tempfile, json
from build import compile_java
BASE_SHA='42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f'
ROOT=Path(__file__).parent
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def main(args):
    if sha(args.base)!=BASE_SHA:raise ValueError('expected verified R133 input')
    if args.out.exists() or args.out.resolve()==args.base.resolve():raise ValueError('new output only')
    with tempfile.TemporaryDirectory(dir=args.out.parent) as tmp:
        tmp=Path(tmp);classes=tmp/'classes'; classes.mkdir()
        sources=sorted((ROOT/'src').rglob('*.java'))
        compile_java(args.jdk,args.lab,args.base,sources,classes)
        client=sorted((ROOT/'client').rglob('*.java'))
        if client:
            # Client jar must precede server jar, as shared classes may differ by environment.
            cp=[args.base,args.client_jar,classes]
            cp.extend(p for group in ('libraries','api') for p in (args.lab/group).rglob('*.jar'))
            cp.extend(sorted(args.client_libs.rglob('*.jar')))
            quote=lambda s:'"'+str(s).replace('\\','/')+'"'
            flags=['--release','25','-proc:none','-encoding','UTF-8','-cp',quote(os.pathsep.join(map(str,cp))),'-d',quote(classes),*map(quote,client)]
            argfile=tmp/'javac.args';argfile.write_text('\n'.join(flags),'utf8')
            subprocess.run([str(args.jdk/'bin/javac'),'-J-Xmx512m','-J-XX:ActiveProcessorCount=2','@'+str(argfile)],check=True)
        changed={p.relative_to(ROOT/'src').with_suffix('').as_posix() for p in sources}|{p.relative_to(ROOT/'client').with_suffix('').as_posix() for p in client}
        compiled={p.relative_to(classes).as_posix():p for p in classes.rglob('*.class')}
        def owned(x):return x.endswith('.class') and x[:-6].split('$')[0] in changed
        assert all(owned(k) for k in compiled)
        with zipfile.ZipFile(args.base) as src,zipfile.ZipFile(args.out,'x',zipfile.ZIP_DEFLATED) as dst:
            for info in src.infolist():
                if not owned(info.filename):dst.writestr(info,src.read(info))
            for k,p in sorted(compiled.items()):dst.write(p,k)
        with zipfile.ZipFile(args.base) as old,zipfile.ZipFile(args.out) as new:
            a,b=set(old.namelist()),set(new.namelist())
            assert new.testzip() is None and len(b)==len(new.namelist())
            delta={'added':sorted(b-a),'removed':sorted(a-b),'modified':sorted(x for x in a&b if old.read(x)!=new.read(x))}
            assert all(owned(x) for k in delta.values() for x in k)
        metadata={'base':sha(args.base),'candidate':sha(args.out),**delta}
        print(json.dumps(metadata,indent=2))
        args.out.with_suffix('.entries.json').write_text(json.dumps(metadata,indent=2)+'\n','utf8')
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','out','jdk','lab','client-jar','client-libs'):p.add_argument('--'+arg,type=Path,required=True)
    main(p.parse_args())
