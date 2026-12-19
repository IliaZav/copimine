#!/usr/bin/env python3
"""Stage only the audited election entries over the exact 0.14.9 candidate; never modifies input."""
import copy,hashlib,json,sys,zipfile
from pathlib import Path
BASE='d0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02'
CIVIC=('CivicSiteRoutes','ElectionLedger','ElectionLedger$Data','ElectionLedger$Decision','ElectionLedger$Entry',
       'ElectionLedger$Mandate','ElectionLedger$Operation','ElectionLedger$Reply','ElectionLedger$Request',
       'ElectionLedger$Round','ElectionLedger$Tally','ElectionLedger$View','ElectionMenus','ElectionMenus$1',
       'ElectionMenus$Tile','ElectionModule','ElectionModule$1','ElectionModule$BridgeReply')
ENTRIES={f'me/copimine/fabric/election/{name}.class' for name in CIVIC}|{'me/copimine/fabric/platform/NativeSiteModule.class'}
def sha(path):
    with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
base,classes,out=map(Path,sys.argv[1:])
assert sha(base)==BASE and not out.exists()
overlay={name:(classes/name).read_bytes() for name in ENTRIES}
with zipfile.ZipFile(base) as original,zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as result:
    seen=set()
    for entry in original.infolist():
        name=entry.filename;seen.add(name)
        result.writestr(copy.copy(entry),overlay[name] if name in overlay else original.read(name))
    for name in sorted(ENTRIES-seen):
        item=zipfile.ZipInfo(name,(1980,1,1,0,0,0))
        item.compress_type=zipfile.ZIP_DEFLATED
        result.writestr(item,overlay[name])
with zipfile.ZipFile(base) as original,zipfile.ZipFile(out) as result:
    seen=set(original.namelist());assert set(result.namelist())==seen|ENTRIES and result.testzip() is None
    diff={n for n in result.namelist() if n not in seen or result.read(n)!=original.read(n)}
    assert diff==ENTRIES,sorted(diff^ENTRIES)
print(json.dumps({'baseSha256':BASE,'candidateSha256':sha(out),'manifestChanges':[],'mixinChanges':[],
                 'entries':{name:hashlib.sha256(overlay[name]).hexdigest() for name in sorted(ENTRIES)}},indent=2))
