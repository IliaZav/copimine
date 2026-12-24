from pathlib import Path
import sys,zipfile,hashlib,json,io
root=Path(__file__).parent
base=Path(sys.argv[1]);out=Path(sys.argv[2]);sha=lambda b:hashlib.sha256(b).hexdigest()
prior='c4086a25d3b17563c6b9a007b3d0076142cfb6ca50dd67fca7ea559d1c1f173b'
assert sha(base.read_bytes())==prior
def jar(rows,out):
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
  for k,b in sorted(rows.items()):
   i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
companion={}
for d in ['build-server','build-client','resources']:
 for p in (root/d).rglob('*'):
  if p.is_file(): companion[p.relative_to(root/d).as_posix()]=p.read_bytes()
assert 'fabric.mod.json' in companion and len(companion)>20
mem=io.BytesIO();jar(companion,mem);nested=mem.getvalue()
with zipfile.ZipFile(base) as z:rows={k:z.read(k) for k in z.namelist() if not k.endswith('/')}
before=dict(rows);j=json.loads(rows['fabric.mod.json']);assert j['id']=='copimine_rift' and j['version']=='0.15.2+26.4'
nestedpath='META-INF/jars/copimine-dungeon-studio-d10.jar';assert nestedpath not in rows
j.setdefault('jars',[]).append({'file':nestedpath})
rows[nestedpath]=nested
rows['fabric.mod.json']=(json.dumps(j,indent=2)+'\n').encode()
rows['META-INF/copimine-dungeon-studio.json']=(json.dumps({'release':'0.15.2-dungeon-d10','prior':prior,'nestedSha256':sha(nested)},sort_keys=True)+'\n').encode()
assert all(rows[k]==before[k] for k in before if k!='fabric.mod.json')
assert not out.exists();out.parent.mkdir(parents=True,exist_ok=True);jar(rows,out)
print(json.dumps({'base':prior,'sha256':sha(out.read_bytes()),'size':out.stat().st_size,'nestedSha256':sha(nested),'existingBytesUnchanged':len(before)-1},indent=2))
