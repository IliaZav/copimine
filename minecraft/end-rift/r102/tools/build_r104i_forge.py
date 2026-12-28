"""Reproducibly attach optional author-verified upper cells to the existing furnace lease; no changing worlds here."""
import argparse,hashlib,os,subprocess,tempfile,zipfile
from pathlib import Path
sha=lambda x:hashlib.sha256(x).hexdigest();ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--base',required=True,type=Path);ap.add_argument('--javac',default='javac');ap.add_argument('--classpath',required=True);ap.add_argument('--out',required=True,type=Path);a=ap.parse_args();r=Path(__file__).resolve().parents[1]
assert sha(a.base.read_bytes())=='95535be6b4e0e5633eb03d9b86aa6937b9e690b36a1fc13cf660e782872b9ed5' and not a.out.exists(), 'Wrong H parent or output already exists'
src='me/copimine/fabric/event/';lease=src+'FurnaceLease.class';ext=src+'UpperForgePlan.class'
with tempfile.TemporaryDirectory() as work,zipfile.ZipFile(a.base)as base:
 p=Path(work);old=base.read(lease);assert sha(old)=='20d104889dceb20e8feb91c056fcded284fd09718ceba7eb328153bf33dd5aab' and ext not in base.namelist();(p/'prior.class').write_bytes(old);subprocess.run([a.javac,'--release','25','-proc:none','-d',str(p),'-cp',str(a.base)+os.pathsep+a.classpath,str(r/'src'/ (ext[:-6]+'.java')),str(r/'tools/BindUpperForge.java')],check=True)
 java=str(Path(a.javac).with_name('java')) if Path(a.javac).parent!=Path('.') else 'java';subprocess.run([java,'-cp',str(p)+os.pathsep+a.classpath,'BindUpperForge',str(p/'prior.class'),str(p/'bound.class')],check=True)
 with zipfile.ZipFile(a.out,'x')as z:
  for info in base.infolist():z.writestr(info,(p/'bound.class').read_bytes()if info.filename==lease else base.read(info))
  inf=zipfile.ZipInfo(ext,date_time=(2026,12,28,0,0,0));inf.external_attr=0o100644<<16;inf.compress_type=zipfile.ZIP_DEFLATED;z.writestr(inf,(p/ext).read_bytes());z.comment=base.comment
print('SHA256',sha(a.out.read_bytes()),'source',sha(old),'rows=9113')
