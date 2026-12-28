"""Original 16px voxel-style artwork. No imported artwork/library images. Output is deterministic.
The object contour, hand-fold/stopper/score pattern, palette and crest identify each recipe."""
import json,zlib,struct
from pathlib import Path
out=Path(__file__).resolve().parents[1]/'assets/copimine'
# Outer outline scanlines and material bands. Variable silhouettes as well as color, including undercut glass and notches.
products={
'kola': ('bottle','#995130','#df9c50','crown',[None,None,(6,9),(6,9),(6,9),(5,10),(4,11),(4,11),(4,11),(4,11),(4,11),(4,11),(4,11),(4,11),(5,10),None]),
'sbp': ('bottle','#42a89c','#9fe8c0','plus',[None,(6,9),(6,9),(6,9),(5,10),(4,11),(3,12),(3,12),(3,12),(3,12),(3,12),(3,12),(4,11),(5,10),None,None]),
'drun': ('bottle','#799b42','#d1ed70','eye',[None,(7,9),(7,9),(7,9),(7,9),(6,10),(6,10),(5,11),(4,12),(3,13),(3,13),(3,13),(4,12),(5,11),None,None]),
'voidtear': ('bottle','#69468a','#dea2ee','tear',[None,None,(6,8),(6,8),(6,8),(5,9),(5,10),(4,11),(3,12),(2,13),(2,13),(3,12),(4,11),(5,10),(6,9),None]),
'zhuzevo': ('bottle','#67704d','#a1b37c','cross',[None,None,(5,8),(5,8),(6,9),(5,10),(4,11),(3,12),(3,12),(3,12),(3,12),(3,12),(4,11),(4,11),(5,10),None]),
'feta': ('packet','#8291ac','#c3e6ee','spark',[None,None,(4,10),(4,11),(3,11),(3,11),(3,12),(3,12),(2,12),(2,12),(2,13),(2,13),(3,13),(3,12),(4,11),None]),
'borshevik': ('packet','#677c42','#b7cc79','leaf',[None,None,(7,10),(5,11),(4,12),(4,12),(4,12),(3,12),(3,12),(3,13),(3,13),(2,13),(2,13),(3,12),(4,11),None]),
'ashveil': ('packet','#7d7075','#d7af80','ember',[None,None,None,(4,10),(3,11),(3,11),(3,12),(2,12),(2,12),(2,13),(2,13),(2,13),(3,13),(4,12),(5,10),None]),
'girion': ('tablet','#8b68bf','#cdb0ef','swirl',[None,None,None,(6,9),(4,11),(3,12),(2,12),(2,13),(2,13),(2,12),(3,12),(4,11),(5,10),(6,9),None,None]),
'sos': ('tablet','#c88b54','#ffd094','brace',[None,None,None,(5,10),(4,11),(3,12),(2,13),(2,13),(3,12),(4,11),(5,10),(6,9),None,None,None,None]),
'chups': ('tablet','#d879ad','#ffbbcc','berry',[None,None,None,(4,6),(3,8),(2,10),(2,12),(2,13),(3,13),(5,13),(7,13),(9,12),(10,11),None,None,None]),
'soulfire': ('tablet','#48a9c1','#b7f4df','flame',[None,None,(7,8),(6,9),(5,10),(4,11),(3,12),(2,13),(2,13),(3,12),(4,11),(5,10),(6,9),(7,8),None,None])}
marks={'crown':['#.#.#','#####','.###.'],'plus':['..#..','..#..','#####','..#..','..#..'],'eye':['.###.','#.#.#','.###.'],'tear':['..#..','.#.#.','#...#','.###.'],'cross':['#..#','.##.','.##.','#..#'],'spark':['..#..','.#.#.','..#..'],'leaf':['...##','.###.','##.#.','.#...'],'ember':['...#.','.#.##','.###.','..#..'],'swirl':['.###.','#..#.','.##..'],'brace':['##.##','..#..','##.##'],'berry':['.##.','##.#','.##.'],'flame':['..#..','.#...','.##.#','..##.']}
def rgb(c):return tuple(bytes.fromhex(c.lstrip('#')))
def blend(a,b,t):return tuple(round(x+(y-x)*t) for x,y in zip(a,b))
def sprite(key,opened=False):
 form,main,accent,mark,shape=products[key];a=rgb(main);b=rgb(accent);d=blend(a,(29,27,42),.72);hi=blend(b,(247,235,213),.55);part=blend(a,(87,65,57),.48)
 buf=[[(0,0,0,0) for _ in range(16)] for _ in range(16)]
 def put(x,y,q):
  if 0<=x<16 and 0<=y<16:buf[y][x]=(*q,255)
 y0=next(i for i,s in enumerate(shape) if s);y1=max(i for i,s in enumerate(shape) if s);glass=(164,186,184)
 for y,t in enumerate(shape):
  if not t:continue
  l,r=t
  for x in range(l,r+1):
   if x==l or x==r or y==y1 or y==y0: c=d
   elif form=='bottle':
    liquid=7+(key=='voidtear')+(key=='drun')
    if y<=y0+1:c=(172,111,75) if x<=((l+r)//2) else (103,69,55)
    elif y<liquid:c=hi if x==l+1 else blend(glass,(100,119,124),.48)
    else:c=hi if x==l+1 and y<liquid+4 else b if y==liquid and x<r-1 else a if x<r-2 else part
   elif form=='packet':
    if y<=y0+3:c=hi if (x+y)%5<=1 else b if x<r-2 else a
    elif x==l+1:c=b
    elif x>=r-2 or y>=y1-2:c=part
    else:c=a
   else:c=hi if x==l+1 and y<(y0+y1)/2+1 else b if y<y0+4 else a if x<r-2 and y<y1-2 else part
   put(x,y,c)
 if form=='packet':
  for x in range(4,12):put(x,6+(x>7),d if x%3 else b)
  if opened:
   for x in range(4,12):
    yy=4 if x in (4,5,10,11) else 5
    for y in range(2,yy):buf[y][x]=(0,0,0,0)
    put(x,yy,b if x in (4,11) else d)
   put(5,2,b);put(11,1,b);put(8,3,hi)
 if form=='bottle':
  if key=='kola' or key=='sbp':
   for y in (9,10,11):
    for x in range(shape[y][0]+2,shape[y][1]-1):put(x,y,blend(b,(215,202,161),.45))
 g=marks[mark];sx=(16-len(g[0]))//2;sy=9 if form=='bottle' else 8 if form=='packet' else 6
 for y,row in enumerate(g):
  for x,v in enumerate(row):
   if v=='#' and buf[sy+y][sx+x][3]:put(sx+x,sy+y,d if form!='tablet' else part)
 return buf
def png(f,buf):
 def chunk(c,b):return struct.pack('!I',len(b))+c+b+struct.pack('!I',zlib.crc32(c+b)&0xffffffff)
 rows=b''.join(b'\0'+bytes(v for pix in line for v in pix) for line in buf)
 f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!2I5B',16,16,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(rows,9))+chunk(b'IEND',b''))
def jsonout(p,a):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(a,ensure_ascii=False,separators=(',',':'))+'\n')
for key,(form,*_) in products.items():
 def model(n):return {'type':'minecraft:model','model':'copimine:item/plant_products/'+n}
 endings=['','_open'] if form=='packet' else ['']
 for suffix in endings:
  n=key+suffix;png(out/('textures/item/plant_products/'+n+'.png'),sprite(key,bool(suffix)))
  jsonout(out/('models/item/plant_products/'+n+'.json'),{'parent':'minecraft:item/generated','textures':{'layer0':'copimine:item/plant_products/'+n}})
 m=model(key)
 if form=='packet':m={'type':'minecraft:condition','property':'minecraft:using_item','on_false':m,'on_true':{'type':'minecraft:range_dispatch','property':'minecraft:use_duration','fallback':m,'entries':[{'threshold':8,'model':model(key+'_open')}]}}
 jsonout(out/('items/narcotic_'+key+'.json'),{'model':m})
