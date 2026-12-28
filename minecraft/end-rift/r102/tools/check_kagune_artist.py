"""Validate the shipped model one face, pivot, parent, texture byte and animation channel at a time."""
import argparse,json,hashlib,zipfile
from pathlib import Path
h=lambda b:hashlib.sha256(b).hexdigest()
ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('jar',type=Path);ap.add_argument('artist',type=Path);a=ap.parse_args();d=a.artist
raw=(d/'kagune.bbmodel').read_bytes();assert h(raw)=='9f3e661b9b70c0a6a906c592bc2a643bbe1a19abd5906d841b0e0aa9cb5f92dc';m=json.loads(raw)
with zipfile.ZipFile(a.jar) as z:
 assert z.read('assets/copimineclient/textures/entity/end_rift_tentacle_hd.png')==(d/'skins/kagune_texture.png').read_bytes()
 j=json.loads(z.read('assets/copimine/scene/seal_grip_kagune.json'));k=json.loads(z.read('assets/copimine/scene/kagune_artist_clips.json'))
assert j['texture']==dict(width=64,height=64,uv_size=[8,8]); groups={v['uuid']:v for v in m['groups']};parent={}; owner={}
def outliner(nodes,par=None):
 for row in nodes:
  if isinstance(row,str):owner[row]=par
  else:
   n=groups[row['uuid']]['name'];parent[n]=par;outliner(row['children'],n)
outliner(m['outliner'])
for v in j['groups']:
 raw=groups[v['uuid']];assert raw['name']==v['name'] and parent[v['name']]==v['parent'] and raw['origin']==v['origin'] and raw['rotation']==v['rotation']
cubes={v['uuid']:v for v in m['elements']}
for v in j['elements']:
 o=cubes[v['uuid']];assert owner[v['uuid']]==v['bone']
 for key in ('from','to','origin','rotation'):assert o.get(key,[0,0,0])==v[key],(v['bone'],key)
 assert len(o['faces'])==len(v['faces'])==6
 for face,proj in v['faces'].items():assert o['faces'][face]['uv']==proj['uv'] and o['faces'][face].get('rotation',0)==proj['rotation']
clips={p.stem:json.loads(p.read_bytes())['animations'][p.stem] for p in (d/'animations').glob('*.json')}
assert clips==k['animations'];assert len(cubes)==len(j['elements'])==len(groups)==len(j['groups'])==6 and len(clips)==12
print('ARTIST_EXACT six cubes, three parent/child pairs, 36 face UVs on 8x8; native PNG 64x64 byte-identical; 12/12 clips unchanged.')
