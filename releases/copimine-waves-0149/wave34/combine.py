from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys
baseline,layer,result=map(Path,sys.argv[1:])
with ZipFile(baseline) as old, ZipFile(layer) as update, ZipFile(result,'w',ZIP_DEFLATED) as out:
    scoped={n:update.read(n) for n in update.namelist()}
    for f in old.infolist():
        out.writestr(f,scoped.pop(f.filename) if f.filename in scoped else old.read(f))
    for n,data in scoped.items():out.writestr(n,data)
