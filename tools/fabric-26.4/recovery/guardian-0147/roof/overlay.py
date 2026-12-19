#!/usr/bin/env python3
'''One scoped patch, with pinned new-entry metadata for bit-for-bit release replay.'''
from pathlib import Path
import sys, zipfile
base,klass,config,out=map(Path,sys.argv[1:]);name='me/copimine/fabric/event/mixin/SealDirectorRoofSweepMixin.class'
conf='copimine.seal-collapse.server.mixins.json'
with zipfile.ZipFile(base) as old, zipfile.ZipFile(out,'x',compression=zipfile.ZIP_DEFLATED) as new:
    assert name not in old.namelist() and conf in old.namelist()
    for i in old.infolist():
        data=config.read_bytes() if i.filename==conf else old.read(i)
        new.writestr(i,data)
    i=zipfile.ZipInfo(name,(2026,12,19,15,27,30));i.compress_type=zipfile.ZIP_DEFLATED;i.external_attr=0x81a40000
    new.writestr(i,klass.read_bytes())
