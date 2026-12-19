#!/usr/bin/env python3
"""Add the scoped server-only moderation layer without overwriting existing code."""
import copy, hashlib, json, os, sys, tempfile, zipfile
from pathlib import Path
src,dst,classes,resources=map(Path,sys.argv[1:])
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
original=sha(src)
if original not in (
    '8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df',
    'd0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02',
):raise SystemExit('unexpected base JAR')
if dst.exists():raise SystemExit('output already exists')
entries={}
for root in (classes,resources):
    for p in root.rglob('*'):
        if p.is_file():entries[str(p.relative_to(root))]=p.read_bytes()
cfg='copimine.moderation.server.mixins.json'
manifest='fabric.mod.json'
assert cfg in entries and all(n==cfg or n.startswith('me/copimine/fabric/moderation/') and n.endswith('.class') for n in entries)
fd,temp=tempfile.mkstemp(prefix='.'+dst.name,dir=dst.parent);os.close(fd);temp=Path(temp)
try:
    with zipfile.ZipFile(src) as old:
        assert not set(old.namelist())&entries.keys() and len(old.namelist())==len(set(old.namelist()))
        meta=json.loads(old.read(manifest))
        assert meta['id']=='copimine_rift' and meta['version'] in ('0.14.8+26.4','0.14.9+26.4')
        meta['entrypoints']['server'].append('me.copimine.fabric.moderation.ModerationModule')
        meta['mixins'].append({'config':cfg,'environment':'server'})
        with zipfile.ZipFile(temp,'w') as new:
            for info in old.infolist():
                new.writestr(copy.copy(info),(json.dumps(meta,indent=2,ensure_ascii=False)+'\n').encode()
                             if info.filename==manifest else old.read(info))
            for n,payload in sorted(entries.items()):
                i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED
                new.writestr(i,payload)
        with zipfile.ZipFile(temp) as new:
            assert new.testzip() is None and json.loads(new.read(manifest))==meta
            actual={n for n in new.namelist() if n not in old.namelist() or n==manifest or new.read(n)!=old.read(n)}
            assert actual==set(entries)|{manifest}
    os.link(temp,dst)
    print(json.dumps({'baseSha256':original,'candidateSha256':sha(dst),'changed':sorted(entries.keys()|{manifest})},indent=2))
finally:temp.unlink(missing_ok=True)
