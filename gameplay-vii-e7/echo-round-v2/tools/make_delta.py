"""Release engineer only: export strictly CopiMine-owned changed code, never whole 3rd party core or game/music assets."""
import pathlib,hashlib,zipfile,sys,json,io
def h(b):return hashlib.sha256(b).hexdigest()
side,old,new,out=sys.argv[1:];old,new,out=map(pathlib.Path,(old,new,out));assert side in ('launcher','server','universal') and not out.exists()
expected={'launcher':'b045c22759a2c1c310681bfe0acc977d7dc46b7432dfcc2d533e2184b9a572e0','server':'9a052455d11e8e5c6bb658350e4c6365ce074da5dfbc6cfaadb5eb2557c9b5d0','universal':'539acc3dabd4e5bd0ccb95f3eee1063214d3963721434057c4a8f82b43da84bb'}
assert h(old.read_bytes())==expected[side]
with zipfile.ZipFile(new) as nz,zipfile.ZipFile(old) as oz:
 # Base and final have identical content topology apart from owner inserts/replacements.
 seen=set(oz.namelist());assert not any(k not in nz.namelist() and not k.endswith('/') for k in seen)
 diff={n:nz.read(n)for n in nz.namelist() if not n.endswith('/') and (n not in seen or nz.read(n)!=oz.read(n))}
for n,b in diff.items():
 assert n.startswith('me/copimine/') and n.endswith('.class') or n in ('fabric.mod.json','META-INF/copimine-vii.json','META-INF/jars/echo-cover.jar','META-INF/jars/echo-eyes.jar')
 if n.startswith('META-INF/jars/'):
  with zipfile.ZipFile(io.BytesIO(b)) as nested:
   for item in nested.namelist():
    assert item.startswith('me/copimine/') and item.endswith('.class') or item.startswith('assets/copimine_waveplay/') and item.endswith('.json') or item=='assets/copimine_wave_echo_eyes/textures/entity/personal_marks.png' or item in {'fabric.mod.json','copimine-echoeyes.mixins.json','copimine-echo-cover.mixins.json'},item
meta={'target':side,'baseSha256':h(old.read_bytes()),'outputSha256':h(new.read_bytes()),'protocol':'26.4 / Fabric 0.20.1','files':{n:h(b) for n,b in sorted(diff.items())}}
parts={'delta-manifest.json':(json.dumps(meta,sort_keys=True,indent=2)+'\n').encode(),**{'own-patch/'+n:b for n,b in diff.items()}}
with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
 for k,b in sorted(parts.items()):
  i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
print(side,len(diff),out.stat().st_size,h(out.read_bytes()))
