from pathlib import Path
import math,collections,hashlib,numpy as np
base=Path('map74')
m=np.load(base/'base.npy',allow_pickle=True)
out=base/'pack'
cfg=out/'config/copimine'
iv=cfg/'iv-abyss'
ab=cfg/'arena-phase-bridge'
surf=cfg/'event-surfaces'
route=out/'CopiMine/data/copimine-dungeon-route'
for d in [cfg,iv,ab,surf,route]:d.mkdir(exist_ok=True,parents=True)
def write(p,t):p.write_bytes(t.encode('ascii'))
def sha(b):return hashlib.sha256(b).hexdigest()
def rows(d,name,path,table,extra,version=1):
 t=''.join('\t'.join(map(str,row))+'\n' for row in table)
 write(d/path,t)
 meta=dict(schema=version,enabled='true',dimension='minecraft:overworld',arenaX=2048.5,arenaZ=2048.5,**extra,maskSha256=sha(t.encode()))
 write(d/name,''.join(str(k)+'='+str(v)+'\n' for k,v in meta.items()))
 print(path,len(table))
def block(x,y,z):return m[y-48,z+80,x+160]
edits={}
def put(x,y,z,dest,allow=('air',)):
 old=block(x,y,z)
 if old==dest or edits.get((x,y,z),[None])[-1]==dest:return
 assert old in allow and (x,y,z) not in edits,(x,y,z,old,dest)
 edits[x,y,z]=[2048+x,y,2048+z,old,dest]
def expect(x,y,z):return edits.get((x,y,z),[block(x,y,z)])[-1]
# From the covered western passage into the actual square room.
for y in range(72,77):
 for z in range(-2,3):put(-34,y,z,'air',('deepslate_bricks','sea_lantern'))
seals=[(5,0),(-5,0),(0,5),(0,-5),(4,4),(-4,-4),(-4,4),(4,-4)]
for x,z in seals:put(x,72,z,'heavy_weighted_pressure_plate[power=0]')
for x in range(-54,-35,3):
 for z in [-3,3]:put(x,71,z,'pearlescent_froglight',('polished_deepslate','deepslate_tiles'))
for x in range(-87,-78,2):
 for z in [-1,1]:put(x,71,z,'ochre_froglight',('polished_deepslate',))
for z in [*range(-16,-11),*range(11,17)]:
 for x in [-104,-102]:put(x,71,z,'pearlescent_froglight' if z<0 else 'ochre_froglight',('polished_deepslate','deepslate_bricks'))
# The final room has a central lodestone placeholder and a five-wide arch.
gate=[]
for y in range(72,79):
 for z in range(-2,3):
  put(58,y,z,'iron_block',('air','deepslate_bricks','sea_lantern'))
  gate.append([2106,y,2048+z,'minecraft:iron_block'])
put(68,72,0,'air',('lodestone',))
for n in range(-1,2):
 for x,z,d in [(-2,n,'east'),(2,n,'west'),(n,-2,'south'),(n,2,'north')]:
  put(68+x,72,z,'end_portal_frame[eye=true,facing='+d+']')
for x in range(65,72):
 for z in range(-3,4):
  if max(abs(x-68),abs(z))==3:put(x,71,z,'crying_obsidian' if x%2==z%2 else 'end_stone_bricks',('polished_deepslate',))
write(route/'route.properties','schema=1\ndimension=minecraft:overworld\ncenter=2048,72,2048\nfirst=rift_group_hall\nlast=rift_final_hall\nradius=34\naltar=2048,72,2048\nseals='+';'.join(f'{2048+x},72,{2048+z}' for x,z in seals)+'\nvictoryDoor=2106,72,2048\nvictoryPortal=2116,72,2048\n')
# Segmented shafts have sealed bottoms and a five-block safe return margin.
abyss=[];vault=[]
for x in range(-57,58):
 for z in range(-57,58):
  d=math.hypot(x,z); ang=math.atan2(z,x)
  if min(abs(x),abs(z))>10 and 50.8<=d<53.1 and abs(math.sin(4*ang))>.42:
   if block(x,71,z)!='deepslate_tiles' or block(x,72,z)!='air':continue
   put(x,65,z,'obsidian')
   put(x,71,z,'air',('deepslate_tiles',))
   abyss.append(['C',2048+x,2048+z,65,'minecraft:obsidian'])
  if 47<=d<48 and min(abs(x),abs(z))>6 and block(x,71,z)=='deepslate_tiles' and block(x,72,z)=='air':
   abyss.append(['S',2048+x,2048+z,71,'minecraft:deepslate_tiles'])
  if d<=22:
   put(x,116,z,'black_concrete')
   vault.append(['S',2048+x,116,2048+z])
  if 22<d<=24:
   put(x,116,z,'crying_obsidian' if d<23 else 'polished_blackstone')
  if 24<d<25 and abs(math.sin(8*ang))<.2:put(x,116,z,'pearlescent_froglight')
shafts={(x-2048,z-2048) for t,x,z,*_ in abyss if t=='C'}
for x,z in sorted(shafts):
 for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
  if (x+dx,z+dz) not in shafts:
   for y in range(65,71):put(x+dx,y,z+dz,'crying_obsidian' if y==67 else 'blackstone')
for n in range(8):
 x,z=[round(f(n*math.pi/4)*19) for f in [math.cos,math.sin]]
 put(x,114,z,'light[level=13,waterlogged=false]')
 vault.append(['B',2048+x,114,2048+z])
rows(iv,'iv-abyss.properties','iv-abyss-mask.tsv',abyss,dict(deckY=71,arenaRadius=58,damageHp=6))
rows(iv,'iv-vault.properties','iv-vault-mask.tsv',vault,dict(deckY=71,roofY=116,arenaRadius=58))
rows(iv,'iv-victory-gate.properties','iv-victory-gate.tsv',gate,dict(arenaY=72,arenaRadius=58))
outer=sha(b''.join((iv/n).read_bytes()+b'\0' for n in ('iv-abyss.properties','iv-abyss-mask.tsv','iv-vault.properties','iv-vault-mask.tsv','iv-victory-gate.properties','iv-victory-gate.tsv')))
cuts=[]
for x in range(-55,35):
 for z in range(-34,35):
  k=max(abs(x),abs(z))
  for y in range(72,113):
   if not (k==34 or (k<34 and y==112) or (x<-34 and abs(z)<=5 and y<=77)):continue
   old=expect(x,y,z)
   if old in ('air','light'):continue
   assert old in ('deepslate_tiles','deepslate_bricks','sea_lantern'),(x,y,z,old)
   section=int((math.atan2(z,x)+math.pi)*4/math.pi)%8+1
   cuts.append([section,2048+x,y,2048+z,'approach' if x<-34 else 'shell','minecraft:'+old])
print(collections.Counter(r[0] for r in cuts))
rows(ab,'phase-bridge.properties','phase-bridge-mask.tsv',cuts,dict(arenaY=72,innerRadius=34,outerRadius=58,innerRoofY=112,outerPlansSha256=outer))
# Tower footprints are translated from their checked immutable shape only.
table=[]
for l in Path('fullC/config/copimine/event-surfaces/mask.tsv').read_text().splitlines():
 t,i,x,y,z=l.split('\t')
 if t not in ('O','T'):continue
 x,y,z=int(x),int(y),int(z)
 assert expect(x,y,z)=='air',(x,y,z,expect(x,y,z))
 table.append([t,i,x+2048,y,z+2048])
for x in range(-33,34):
 for z in range(-33,34):
  if math.hypot(x,z)<=33 and block(x,71,z) in ['deepslate_tiles','polished_blackstone','polished_blackstone_bricks'] and (x,z) not in seals and (x,z)!=(0,0):
   table.append(['F',2048+x,71,2048+z,'minecraft:'+block(x,71,z)])
rows(surf,'plan.properties','mask.tsv',table,dict(arenaY=72,radius=34),2)
data=''.join('\t'.join(map(str,v))+'\n' for v in edits.values())
write(route/'install.tsv',data)
print(len(edits),sha(data.encode()))
