#!/usr/bin/env python3
'''Rebuild a byte-identical release from reviewed class hashes, without copying private data.'''
from pathlib import Path
import hashlib, json, os, sys, tempfile, zipfile

def digest(value):return hashlib.sha256(value).hexdigest()
base,out,normal,stripped=map(Path,sys.argv[1:]);lock=json.loads(Path(__file__).with_name('release-lock.json').read_text())
if digest(base.read_bytes())!=lock['baseSha256'] or os.path.lexists(out):raise ValueError('incorrect baseline or output exists')
entries=lock['entryDifferences'];patch={}
for name,record in entries.items():
    choices=[(folder/name).read_bytes() for folder in (normal,stripped) if (folder/name).is_file()]
    patch[name]=next((value for value in choices if digest(value)==record['sha256']),None)
    if patch[name] is None:raise ValueError('recompilation differs: '+name)
fd,tmp=tempfile.mkstemp(prefix='.'+out.name+'.',dir=out.parent);os.close(fd);tmp=Path(tmp)
try:
    with zipfile.ZipFile(base) as old,zipfile.ZipFile(tmp,'w',compression=zipfile.ZIP_DEFLATED) as new:
        names=set(old.namelist());assert len(names)==len(old.namelist())
        for entry in old.infolist():
            value=patch.get(entry.filename,old.read(entry))
            if entry.filename=='fabric.mod.json':
                document=json.loads(value)
                document['entrypoints']['server'].append(lock['serverEntrypoint'])
                document['version']=lock['fabricModule']
                value=(json.dumps(document,indent=2,ensure_ascii=False)+'\n').encode()
            new.writestr(entry,value)
        for name in sorted(patch.keys()-names):
            d=entries[name]['zipInfo'];member=zipfile.ZipInfo(name,tuple(d['date_time']))
            for k,v in d.items():
                if k!='date_time':setattr(member,k,v)
            new.writestr(member,patch[name])
    with zipfile.ZipFile(tmp) as candidate:
        assert candidate.testzip() is None
    result=digest(tmp.read_bytes())
    if result!=lock['resultSha256']:raise ValueError('container differs: '+result)
    os.link(tmp,out)
    print('EXACT_COPIMINE_BUILD_PASS',result)
finally:
    tmp.unlink(missing_ok=True)
