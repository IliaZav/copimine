#!/usr/bin/env python3
"""Add the exact tentacle strike overlay; never replace any existing class."""
import hashlib
import json
import os
from pathlib import Path
import sys
import zipfile

BASE='c5f3c7f1685cc016c98f03f8ee87df0c90a953b542afcf633bec72b467e8a663'
HERE=Path(__file__).resolve().parent
if len(sys.argv) not in (3,4):
    raise SystemExit('usage: overlay.py input.jar output.jar [approved integration input sha256]')
src,dst=map(Path,sys.argv[1:3])
with src.open('rb') as f: checksum=hashlib.file_digest(f,'sha256').hexdigest()
expected=sys.argv[3] if len(sys.argv)==4 else BASE
if checksum!=expected or src.resolve()==dst.resolve(): raise SystemExit('wrong input hash or matching output path')
classes=Path(os.environ.get('COPIMINE_LAYER_CLASSES',HERE/'classes'))
config='copimine.seal-tentacle-strike.server.mixins.json'
extra={str(p.relative_to(classes)):p.read_bytes() for p in (classes/'me/copimine/fabric').rglob('SealTentacleStrike*.class')}
extra[config]=(HERE/'resources'/config).read_bytes()
if len(extra)!=14: raise SystemExit(f'Expected 13 classes + 1 config, got {list(extra)}')
with zipfile.ZipFile(src) as old:
    if extra.keys() & set(old.namelist()): raise SystemExit('would replace production classes')
    manifest=json.loads(old.read('fabric.mod.json'))
    manifest['entrypoints']['main'].append('me.copimine.fabric.SealTentacleStrikeWire')
    manifest['mixins'].append({'config':config,'environment':'server'})
    with zipfile.ZipFile(dst,'w',compression=zipfile.ZIP_DEFLATED) as out:
        for i in old.infolist():
            content=(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n').encode() if i.filename=='fabric.mod.json' else old.read(i)
            out.writestr(i,content)
        for k,v in sorted(extra.items()):
            i=zipfile.ZipInfo(k);i.compress_type=zipfile.ZIP_DEFLATED;out.writestr(i,v)
with dst.open('rb') as f: print(f"{hashlib.file_digest(f,'sha256').hexdigest()}  {dst}")
