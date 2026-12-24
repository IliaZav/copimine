"""Rebase E7 on the verified owner's active universal core; deterministic file overlay.
The installed current server and launcher were independently verified to share this exact
SHA. Preserve every other class/resource/module. No server, network or launcher writes."""
from pathlib import Path
import sys,hashlib,zipfile,json,io
original,weaved,cover,eye,out=map(Path,sys.argv[1:]);sha=lambda b:hashlib.sha256(b).hexdigest()
PIN='539acc3dabd4e5bd0ccb95f3eee1063214d3963721434057c4a8f82b43da84bb'
assert sha(original.read_bytes())==PIN
def read(p):
 with zipfile.ZipFile(p) as z:
  assert z.testzip() is None
  return {k:z.read(k) for k in z.namelist() if not k.endswith('/')}
base=read(original);data=read(weaved)
hooks={f'me/copimine/fabric/event/{x}.class' for x in ('WaveSevenEncounter','WaveSevenReceipt','RunState','RiftService')}|{f'me/copimine/fabric/RiftMobs${x}.class' for x in ('Echo','Actor')}
changed={k for k in base if base[k]!=data.get(k)}
added=set(data)-set(base)
assert changed==hooks,(changed-hooks,hooks-changed)
assert len(added)==27 and all(k.startswith('me/copimine/') and k.endswith('.class') for k in added)
for k in ('me/copimine/fabric/Protocol.class','me/copimine/fabric/WaveSevenCastFrame.class','fabric.mod.json'):assert data[k]==base[k]
meta=json.loads(base['fabric.mod.json']);assert meta['id']=='copimine_rift' and meta['environment']=='*' and meta['depends']['minecraft']=='26.4' and meta['version']=='0.15.2+26.4'
oldjars=meta.get('jars',[]).copy(); extras={'echo-cover.jar':cover.read_bytes(),'echo-eyes.jar':eye.read_bytes()}
for k,b in extras.items():
 z=read(cover if k.startswith('echo-cover') else eye);v=json.loads(z['fabric.mod.json'])
 assert v['id']==('copimine_echo_cover' if k.startswith('echo-cover') else 'copimine_wave_echo_eyes')
 if k=='echo-eyes.jar':assert v['environment']=='client'
 n='META-INF/jars/'+k;assert n not in data;data[n]=b;meta['jars'].append({'file':n})
assert meta['jars'][:len(oldjars)]==oldjars
data['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
data['META-INF/copimine-vii.json']=(json.dumps({'release':'0.15.2-vii-e7-universal','target':'universal','mc':'26.4','loader':'0.20.1','base':PIN,'protocol_sha256':sha(base['me/copimine/fabric/WaveSevenCastFrame.class']),'inputs':{k:sha(v) for k,v in extras.items()}},sort_keys=True)+'\n').encode()
out.mkdir();jar=out/'CopiMine-0.15.2-vii-e7-universal-26.4.jar'
with zipfile.ZipFile(jar,'x',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for k,v in sorted(data.items()):i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,v)
actual=read(jar);assert data==actual
modified=set(k for k in base if base[k]!=actual[k]);assert modified==hooks|{'fabric.mod.json'}
assert len(base)==len([k for k in base if k in actual]);assert all(actual[k]==base[k] for k in base if k not in modified)
result={'file':jar.name,'sha256':sha(jar.read_bytes()),'bytes':jar.stat().st_size,'base':PIN,'target':'universal (server and launcher identical)','unchanged_entries':len(base)-len(modified),'modified_original_entries':sorted(modified),'added_entries':sorted(set(actual)-set(base)),'original_nested_jars_unchanged':len(oldjars)}
(out/'UNIVERSAL.json').write_text(json.dumps(result,indent=2)+'\n');print(result)
