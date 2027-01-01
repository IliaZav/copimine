"""Build the R132 server/client overlay from the verified R131 jar and Fabric 26.4 lab."""
from pathlib import Path
import argparse, hashlib, os, subprocess, tempfile, zipfile

BASE_SHA = 'c8e914e730da8a5396f7bcf3cca8800ab058def9a81a079ab2f3ff4d2bfe4300'
ROOT = Path(__file__).resolve().parent

def compile_java(jdk, lab, base, sources, out):
    deps = [p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
    subprocess.run([str(jdk/'bin/javac'), '-J-Xmx384m', '-J-XX:ActiveProcessorCount=2',
                    '--release','25','-proc:none','-encoding','UTF-8',
                    '-cp',os.pathsep.join(map(str,[base,*deps])), '-d',str(out),
                    *map(str,sources)], check=True)

def build(args):
    with args.base.open('rb') as f:
        if hashlib.file_digest(f,'sha256').hexdigest() != BASE_SHA:
            raise ValueError('Expected production R131')
    if args.base.resolve() == args.out.resolve():
        raise ValueError('Output must differ from input')
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.out.parent) as tmp:
        classes = Path(tmp)/'classes'
        sources = sorted((ROOT/'src').rglob('*.java'))
        compile_java(args.jdk, args.lab, args.base, sources, classes)
        names = {p.relative_to(ROOT/'src').with_suffix('').as_posix() for p in sources}
        candidate = Path(tmp)/'candidate.jar'
        with zipfile.ZipFile(args.base) as src, zipfile.ZipFile(candidate,'w',zipfile.ZIP_DEFLATED) as dst:
            for name in names:
                assert name+'.class' in src.namelist() and (classes/(name+'.class')).exists()
            for item in src.infolist():
                key = item.filename
                if key.endswith('.class') and key[:-6].split('$')[0] in names:
                    continue
                data = src.read(item)
                dst.writestr(item,data)
            for path in sorted(classes.rglob('*.class')):
                dst.write(path,path.relative_to(classes).as_posix())
        with zipfile.ZipFile(candidate) as z, zipfile.ZipFile(args.base) as src:
            assert len(z.namelist()) == len(set(z.namelist())) and z.testzip() is None
            for key in src.namelist():
                if not (key.endswith('.class') and key[:-6].split('$')[0] in names):
                    assert src.read(key) == z.read(key), key
        candidate.replace(args.out)
    with args.out.open('rb') as f:
        print(args.out.name, hashlib.file_digest(f,'sha256').hexdigest())

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    for arg in ('base','lab','jdk','out'):
        parser.add_argument('--'+arg,type=Path,required=True)
    build(parser.parse_args())
