import hashlib,json,sys
from zipfile import ZipFile
from pathlib import Path
baseline,layer,result=map(Path,sys.argv[1:])
def digest(b):return hashlib.sha256(b).hexdigest()
with ZipFile(baseline) as prev, ZipFile(layer) as update, ZipFile(result) as full:
 old=set(prev.namelist()); new=set(full.namelist()); entries=[]
 for n in sorted(update.namelist()):
  b=update.read(n)
  assert full.read(n)==b
  entries.append(dict(path=n,old_sha256=digest(prev.read(n)) if n in old else None,sha256=digest(b)))
 assert not old-new
 assert {n for n in old if prev.read(n)!=full.read(n)}|new-old=={e['path'] for e in entries}
 assert all('mixins.json' not in e['path'] and not e['path'].endswith('fabric.mod.json') for e in entries)
 print(json.dumps(dict(baseline_sha256=digest(baseline.read_bytes()),overlay_sha256=digest(layer.read_bytes()),
                      standalone_sha256=digest(result.read_bytes()),added=len(new-old),replaced=len(entries)-len(new-old),
                      removed=[],entries=entries),indent=2))
