from pathlib import Path
import sys,zipfile,hashlib,json
base,classes,out=map(Path,sys.argv[1:]);sha=lambda b:hashlib.sha256(b).hexdigest()
PIN='cc028e82b68f248bb074ad848b7b5c99ff53253d6fbc9627cc4c46dfccbf204b'
assert sha(base.read_bytes())==PIN
with zipfile.ZipFile(base) as z:data={k:z.read(k) for k in z.namelist() if not k.endswith('/')}
before=dict(data);changes={}
allowed=('me/copimine/waves/cycle/EchoFootwork','me/copimine/fabric/event/EchoNative','me/copimine/fabric/event/EchoMeals','me/copimine/fabric/event/ShadowOutfit')
for p in classes.rglob('*.class'):
 k=p.relative_to(classes).as_posix()
 assert any(k.startswith(q+'$') or k==q+'.class' for q in allowed),k
 if data.get(k)!=p.read_bytes():data[k]=p.read_bytes();changes[k]=sha(data[k])
assert changes and all(k in before for k in changes)
meta=json.loads(data['META-INF/copimine-vii.json']);assert meta['release']=='0.15.2-vii-e7-universal';meta['release']='0.15.2-vii-e8-ai';meta['prior']=PIN
data['META-INF/copimine-vii.json']=(json.dumps(meta,sort_keys=True)+'\n').encode()
out.parent.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for k,b in sorted(data.items()):
  i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
assert all(before[k]==data[k] for k in before if k not in changes and k!='META-INF/copimine-vii.json')
assert before['META-INF/jars/echo-eyes.jar']==data['META-INF/jars/echo-eyes.jar'] and before['fabric.mod.json']==data['fabric.mod.json'] and before['META-INF/jars/echo-cover.jar']==data['META-INF/jars/echo-cover.jar']
print(json.dumps({'base':PIN,'sha256':sha(out.read_bytes()),'bytes':out.stat().st_size,'changed':changes,'scene_and_all_other_entries_unchanged':True},indent=2))
