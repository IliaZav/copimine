#!/usr/bin/env python3
"""Overlay independently compiled additive Java classes and register one server-only config."""
import hashlib
import json
import os
from pathlib import Path
import sys
import zipfile

HERE = Path(__file__).resolve().parent
BASE = '5a229a6389caa8c061a0c796153c14259ed07425619ccfb951228c2afddf28d4'
if len(sys.argv) not in (3, 4):
    raise SystemExit('usage: overlay.py input.jar output.jar [approved-integration-sha256]')
src, dst = map(Path, sys.argv[1:3])
expected = sys.argv[3] if len(sys.argv) == 4 else BASE
if hashlib.file_digest(src.open('rb'), 'sha256').hexdigest() != expected or src.resolve() == dst.resolve():
    raise SystemExit('unexpected input JAR or matching output path')
classes = Path(os.environ.get('COPIMINE_ARENA_CLASSES', HERE / 'class-final'))
resource = 'copimine.seal-collapse.server.mixins.json'
extra = {str(f.relative_to(classes)): f.read_bytes() for f in (classes / 'me').rglob('*.class')
         if f.name not in {'SealPresentationRoofTest.class', 'SealCollapseNativeFixture.class'}}
extra[resource] = (HERE / 'resources' / resource).read_bytes()
if len(extra) != 8:
    raise SystemExit(f'expected exactly seven classes and one config; found {list(extra)}')
with zipfile.ZipFile(src) as old:
    if extra.keys() & set(old.namelist()):
        raise SystemExit('overlay unexpectedly replaces existing classes or mixins')
    metadata = json.loads(old.read('fabric.mod.json'))
    metadata['mixins'].append({'config': resource, 'environment': 'server'})
    with zipfile.ZipFile(dst, 'w', compression=zipfile.ZIP_DEFLATED) as out:
        for i in old.infolist():
            content = (json.dumps(metadata, ensure_ascii=False, indent=2) + '\n').encode() if i.filename == 'fabric.mod.json' else old.read(i)
            out.writestr(i, content)
        for k, v in sorted(extra.items()):
            i = zipfile.ZipInfo(k)
            i.compress_type = zipfile.ZIP_DEFLATED
            out.writestr(i, v)
print(f'{hashlib.file_digest(dst.open("rb"), "sha256").hexdigest()}  {dst}')
