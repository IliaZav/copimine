#!/usr/bin/env python3
"""Pin the unchanged observation binary to the reviewed CopiMine release (metadata only)."""
from pathlib import Path
import copy,hashlib,sys,zipfile
baseline,out=map(Path,sys.argv[1:])
sha=lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
assert sha(baseline)=='4ea8cc5a0734fe490ac419cb98aeeb74f797566a72f0d96eb61a6f58be39173e'
with zipfile.ZipFile(baseline) as a, zipfile.ZipFile(out,'x') as b:
    for info in a.infolist():
        data=a.read(info)
        if info.filename=='fabric.mod.json':
            before=b'"copimine_rift": "0.14.9+26.4"'
            assert data.count(before)==1
            data=data.replace(before,b'"copimine_rift": "0.15.0+26.4"')
        b.writestr(copy.copy(info),data)
with zipfile.ZipFile(baseline) as a, zipfile.ZipFile(out) as b:
    assert a.namelist()==b.namelist() and b.testzip() is None
    assert {n for n in a.namelist() if a.read(n)!=b.read(n)}=={'fabric.mod.json'}
assert sha(out)=='525e91ada62cb372b8520bfd5dffd30c7e73a286328653c24bb85405e59a4d22'
print(sha(out),out)
