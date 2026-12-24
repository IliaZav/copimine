"""Read-only comparison of authorized current CopiMine artifacts against the known R1 ABI.
A changed whole-JAR hash is not a reason to replace unrelated code. Lists only changed class
names and metadata identifiers; never dumps configurations, credentials, audio or user records."""
from pathlib import Path
import sys,zipfile,hashlib,json
side,baseline,current=sys.argv[1:];assert side in ('server','launcher')
baseline,current=map(Path,(baseline,current))
sha=lambda b:hashlib.sha256(b).hexdigest()
pins={'server':'9a052455d11e8e5c6bb658350e4c6365ce074da5dfbc6cfaadb5eb2557c9b5d0','launcher':'b045c22759a2c1c310681bfe0acc977d7dc46b7432dfcc2d533e2184b9a572e0'}
assert sha(baseline.read_bytes())==pins[side]
def info(path):
 with zipfile.ZipFile(path) as a:
  assert a.testzip() is None
  meta=json.loads(a.read('fabric.mod.json'))
  classes={n:sha(a.read(n)) for n in a.namelist() if n.startswith('me/copimine/') and n.endswith('.class')}
  return classes,{k:meta.get(k) for k in ('id','version','environment')},meta.get('depends',{}).get('minecraft'),[x.get('file') for x in meta.get('jars',[]) if isinstance(x,dict)]
old,om,mc,oj=info(baseline);new,nm,actual,nj=info(current);diff=sorted(k for k in old.keys()|new.keys() if old.get(k)!=new.get(k))
if side=='launcher':
 def affected(k):return k.startswith(('me/copimine/client/NativeRenderers$Echo','me/copimine/client/WaveSeven','me/copimine/fabric/RiftMobs','me/copimine/fabric/WaveSevenCastFrame','me/copimine/fabric/Protocol','me/copimine/fabric/event/'))
else:
 def affected(k):return k.startswith(('me/copimine/fabric/event/','me/copimine/fabric/RiftMobs','me/copimine/fabric/Protocol','me/copimine/fabric/WaveSeven','me/copimine/fabric/artifacts/','me/copimine/fabric/RiftServer','me/copimine/fabric/dungeon/'))
print(json.dumps({'target':side,'baseline_sha256':pins[side],'current_sha256':sha(current.read_bytes()),'identity_old':om,'identity_current':nm,'minecraft_old':mc,'minecraft_current':actual,'all_changed_class_count':len(diff),'affected_class_changes':[k for k in diff if affected(k)],'different_unrelated_classes':sum(not affected(k) for k in diff),'new_nested_jar_names':[k for k in nj if k not in oj],'protocol_equal':all(old.get(k)==new.get(k) and k in old for k in ('me/copimine/fabric/Protocol.class','me/copimine/fabric/WaveSevenCastFrame.class')),'requires_matched_native_test':True},indent=2))
