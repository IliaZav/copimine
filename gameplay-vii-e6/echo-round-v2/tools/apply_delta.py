"""Reproduce the verified dedicated or launcher JAR using the operator's ORIGINAL R1 JAR and our code-only delta.
No network, no configuration, no automatic install, no account, no secrets. Refuses a wrong SHA or existing output."""
import pathlib,hashlib,zipfile,sys,json
def digest(b):return hashlib.sha256(b).hexdigest()
original,delta,output=map(pathlib.Path,sys.argv[1:]);assert not output.exists()
with zipfile.ZipFile(delta) as d,zipfile.ZipFile(original) as old:
 m=json.loads(d.read('delta-manifest.json'));assert digest(original.read_bytes())==m['baseSha256']
 entries={n:old.read(n) for n in old.namelist() if not n.endswith('/')}
 for n,h in m['files'].items():
  assert n and not n.startswith('/') and '..' not in n.split('/') and (n.startswith('me/copimine/') or n in {'fabric.mod.json','META-INF/copimine-vii.json','META-INF/jars/echo-cover.jar','META-INF/jars/echo-eyes.jar'})
  data=d.read('own-patch/'+n);assert digest(data)==h;entries[n]=data
 assert all(n=='delta-manifest.json' or n.startswith('own-patch/') for n in d.namelist())
with zipfile.ZipFile(output,'x',zipfile.ZIP_DEFLATED,compresslevel=6) as out:
 for n,b in sorted(entries.items()):
  i=zipfile.ZipInfo(n,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;out.writestr(i,b)
if digest(output.read_bytes())!=m['outputSha256']:
 output.unlink();raise RuntimeError('Wrong generated digest; check Python/zlib versions. No file left.')
print(m['target'],output.name,m['outputSha256'])
