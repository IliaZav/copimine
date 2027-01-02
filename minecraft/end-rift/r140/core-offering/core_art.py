"""Generate original 16px cut-stone, inlay and faceted-crystal tiles and two localized display models. Standard library only."""
import json,struct,zlib
from pathlib import Path
ROOT=Path(__file__).resolve().parent
def png(path,px):
 def chunk(t,x):return struct.pack('>I',len(x))+t+x+struct.pack('>I',zlib.crc32(t+x)&0xffffffff)
 raw=b''.join(b'\0'+b''.join(bytes(c) for c in row) for row in px)
 path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',16,16,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))
def jsonfile(path,obj):
 path.parent.mkdir(exist_ok=True,parents=True);path.write_text(json.dumps(obj,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf8')
def assets():
 a=ROOT/'assets'/'copimine';t=a/'textures'/'item'/'core';t.mkdir(parents=True,exist_ok=True)
 glyph=set()
 # A cut diamond with two split strokes and a pinprick in its eye, offset and bevelled by hand.
 for y in range(3,13):
  dx=min(4,(y-2) if y<8 else (13-y));glyph.update([(7-dx,y),(8+dx,y)])
 glyph.update([(7,5),(8,6),(7,7),(8,8),(7,9),(8,10),(7,11),(2,6),(2,7),(13,8),(13,9)])
 for awake in [False,True]:
  pref='awake' if awake else 'sleep'
  tile={}
  for name in ['stone','rim','gem','top']:
   rows=[]
   for y in range(16):
    row=[]
    for x in range(16):
     n=((x*1183+y*727+x*y*113)^((x+y*17)*97))%9-4
     c=(30,32,49)
     if name=='stone':
      if x in (0,15) or y in (0,15):c=(20,21,34)
      if x==1 or y==1:c=(67,65,84)
      if x in (2,13) and y in (2,13):c=(154,125,94)
      if (x-1,y-1) in glyph:c=(15,17,28)
      if (x,y) in glyph:c=(120,230,224) if awake else (107,85,155)
     elif name=='rim':
      c=(70,67,81) if 2<y<12 else (142,121,112) if y in (1,13) else (41,39,54)
      if (x+y)%11==0:c=tuple(i+12 for i in c)
     elif name=='top':
      d=abs(x-7.5)+abs(y-7.5)
      c=(101,213,225) if awake and 5<=d<=6 else (114,89,145) if 5<=d<=6 else (49,45,65) if d<6 else (33,32,47)
     else:
      i=0 if x<4 else 1 if x+y<16 else 2 if x<12 else 3
      c=([(202,252,239),(114,225,222),(83,153,220),(72,108,178)] if awake else [(167,151,202),(115,99,167),(77,68,124),(56,55,98)])[i]
      if y==2 and 3<=x<=5:c=(228,238,238) if awake else (195,182,214)
     row.append(tuple(max(0,min(255,val+n)) for val in c))
    rows.append(row)
   png(t/(pref+'_'+name+'.png'),rows)
   tile[name]='copimine:item/core/'+pref+'_'+name
  tile['particle']=tile['stone']
  elems=[]
  def box(f,to,tex,top=None,rot=None):
   v={'from':f,'to':to,'faces':{k:{'texture':'#'+(top if top and k=='up' else tex),'uv':[0,0,16,16]} for k in ('down','up','north','south','west','east')}}
   if rot:v['rotation']={'origin':rot[0],'axis':rot[1],'angle':rot[2]}
   elems.append(v)
  # Small drawn hull encloses the *one* lodestone. No vanilla blocks or textures are replaced.
  box([-.12,-.10,-.12],[16.12,16.12,16.12],'stone','top')
  for y in [0.2,13.8]: box([-.37,y,-.37],[16.37,y+1.15,16.37],'rim','top')
  for x in [.5,13.9]:
   for z in [.5,13.9]:
    box([x,15.75,z],[x+1.6,17.35,z+1.6],'rim')
  box([4.5,16.13,4.5],[11.5,16.9,11.5],'rim','top',([8,16,8],'y',45))
  # Hovering cut gem, widening at its equator then closing to a single bright facet.
  rise=1 if awake else 0
  for i,r in enumerate([.85,1.5,2.1,2.5,2.2,1.7,1.05,.5]):
   y=17.2+rise+i*.79;box([8-r,y,8-r],[8+r,y+.8,8+r],'gem',rot=([8,y,8],'y',45))
  name='awakened_core' if awake else 'slumbering_core'
  jsonfile(a/'models/item'/(name+'.json'),{'ambientocclusion':False,'textures':tile,'elements':elems,'display':{'fixed':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[1,1,1]}}})
  jsonfile(a/'items'/(name+'.json'),{'model':{'type':'minecraft:model','model':'copimine:item/'+name}})
if __name__=='__main__':assets()
