"""Compile auditable R133 auth-only overlay against the exact R132 release."""
from pathlib import Path
import argparse, hashlib, os, subprocess, zipfile
ROOT=Path(__file__).resolve().parent
BASE_SHA='ce1fcb9a1758ef07192b74cda42d10bca4f686ccd9751fdccb447eff3bf3637d'
FAMILY='me/copimine/fabric/anticheat/LaunchAccess'
def digest(path):
    with path.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def belongs(name):
    return name.endswith('.class') and name[:-6].split('$')[0]==FAMILY
def build(base,jdk,lab,out):
    base=base.resolve();out=out.resolve()
    if digest(base)!=BASE_SHA: raise ValueError('not verified R132 source JAR')
    if out==base or out.exists():raise ValueError('refuse overwrite')
    deps=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
    cp=os.pathsep.join(map(str,[base,*deps]))
    classes=ROOT/'classes'; classes.mkdir(exist_ok=True)
    subprocess.run([str(jdk/'bin/javac'), '--release','25','-proc:none','-encoding','UTF-8',
                    '-cp',cp,'-d',str(classes),str(ROOT/'src'/Path(FAMILY+'.java'))],check=True)
    new={p.relative_to(classes).as_posix():p for p in classes.rglob('*.class')}
    assert set(new)=={FAMILY+'.class',FAMILY+'$Proof.class'},list(new)
    with zipfile.ZipFile(base) as src,zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as dst:
        assert {k for k in src.namelist() if belongs(k)}==set(new)
        for info in src.infolist():
            dst.writestr(info,new[info.filename].read_bytes() if info.filename in new else src.read(info))
    with zipfile.ZipFile(base) as src,zipfile.ZipFile(out) as dst:
        assert dst.testzip() is None and src.namelist()==dst.namelist()
        for k in src.namelist():
            if k not in new: assert src.read(k)==dst.read(k),k
        assert all(dst.read(k)==p.read_bytes() for k,p in new.items())
    print('AUTH_OVERLAY',out.name,digest(out))
    for k,p in sorted(new.items()):print(k,digest(p))
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','jdk','lab','out'):p.add_argument('--'+arg,type=Path,required=True)
    a=p.parse_args();build(a.base,a.jdk,a.lab,a.out)
