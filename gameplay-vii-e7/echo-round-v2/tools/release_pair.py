"""Offline R1 server/launcher pair. Never substitutes server classes for launcher assets or mixes the two. No network."""
from pathlib import Path
import sys,hashlib,zipfile,json,os
def sha(data):return hashlib.sha256(data).hexdigest()
server,serverbase,client,cover,eye,out=map(Path,sys.argv[1:])
assert sha(serverbase.read_bytes())=="9a052455d11e8e5c6bb658350e4c6365ce074da5dfbc6cfaadb5eb2557c9b5d0"
assert sha(client.read_bytes())=="b045c22759a2c1c310681bfe0acc977d7dc46b7432dfcc2d533e2184b9a572e0"
def read(path):
 with zipfile.ZipFile(path) as a:
  assert a.testzip() is None
  return {k:a.read(k) for k in a.namelist() if not k.endswith('/')}
sv=read(server);original=read(serverbase);cl=read(client)
for k in ('fabric.mod.json','me/copimine/fabric/WaveSevenCastFrame.class','me/copimine/fabric/Protocol.class'):
 assert sv[k]==original[k]
for k in ('me/copimine/fabric/WaveSevenCastFrame.class','me/copimine/fabric/Protocol.class'):
 assert cl[k]==sv[k]
c=cover.read_bytes();eyes=eye.read_bytes();assert read(cover)['fabric.mod.json'] and json.loads(read(cover)['fabric.mod.json'])['id']=='copimine_echo_cover';assert json.loads(read(eye)['fabric.mod.json'])['id']=='copimine_wave_echo_eyes'
release=os.environ.get('COPIMINE_VII_RELEASE','e5');assert release in ('e5','e6','e7');out.mkdir();results={}
for side,entries,extra in [('server',sv,{'echo-cover.jar':c}),('launcher',cl,{'echo-cover.jar':c,'echo-eyes.jar':eyes})]:
 dest=out/('CopiMine-0.15.2-r1-vii-'+release+'-'+side+'-26.4.jar')
 meta=json.loads(entries['fabric.mod.json']);assert meta['id']=='copimine_rift' and meta['version']=='0.15.2+26.4'
 if not isinstance(meta.get('jars'),list):raise SystemExit('wrong R1 metadata')
 for name,d in extra.items():
  key='META-INF/jars/'+name;assert key not in entries;entries[key]=d;meta['jars'].append({'file':key})
 entries['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
 entries['META-INF/copimine-vii.json']=(json.dumps({'release':'0.15.2-r1-vii-'+release,'target':side,'mc':'26.4','loader':'0.20.1','base':sha((serverbase if side=='server' else client).read_bytes()),'protocol_sha256':sha(entries['me/copimine/fabric/WaveSevenCastFrame.class']),'inputs':{k:sha(v) for k,v in extra.items()}},sort_keys=True)+'\n').encode()
 with zipfile.ZipFile(dest,'x',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
  for k,v in sorted(entries.items()):
   i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,v)
 results[side]={'file':dest.name,'sha256':sha(dest.read_bytes()),'bytes':dest.stat().st_size}
(out/'PAIR.json').write_text(json.dumps(results,indent=2)+'\n');print(json.dumps(results))
