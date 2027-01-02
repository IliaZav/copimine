"""Verify every sprite is reachable via the real item atlas directory, every face resolves, and bases enclose one cube only."""
import json,sys,struct,zlib
from pathlib import Path
w=Path(__file__).resolve().parent
def check():
 n=0
 for name in ['awakened_core','slumbering_core']:
  a=w/'assets'/'copimine';m=json.loads((a/'models/item'/(name+'.json')).read_text()); item=json.loads((a/'items'/(name+'.json')).read_text())
  assert item=={'model':{'type':'minecraft:model','model':'copimine:item/'+name}}
  assert m['display']['fixed']['scale']==[1,1,1]
  assert len(m['elements'])==16
  seen=set()
  for id in m['textures'].values():
   assert id.startswith('copimine:item/core/');data=(a/'textures'/(id.split(':')[1]+'.png')).read_bytes();assert data.startswith(b'\x89PNG')
   assert struct.unpack('>II',data[16:24])==(16,16);seen.add(id);n+=1
  assert len(seen)==4
  for e in m['elements']:
   assert len(e['faces'])==6
   for f in e['faces'].values():assert f['texture'][0]=='#' and f['texture'][1:] in m['textures'];n+=1
   assert all(-.4<=x<=27 for x in e['from']+e['to']);n+=1
  assert all(t<0 for t in m['elements'][0]['from']) and all(t>16 for t in m['elements'][0]['to'])
 assert not (w/'assets/minecraft').exists()
 print('OFFER_ART_PASS checks='+str(n)+' models=2 faceMappings=192 atlas=item originalTextures=8 noVanillaReplacement=true')
if __name__=='__main__':check()
