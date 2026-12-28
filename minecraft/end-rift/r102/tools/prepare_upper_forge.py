"""Read-only survey by default. Produce exactly two installer sidecars in a NEW separate staging folder, never in the supplied map/config."""
from pathlib import Path
import argparse,hashlib,collections,json,sys
from preflight_arena_snapshot import World
LOWER='7921645d64ade37759f791ec320fb44cf94034f3bc416b960b36d028dc1b538c';UPPER='6885693f5db5b26ce706f8d8db2d2a77fe85ec618390e79314eba46f50f02ac5';BRIDGE='e7a538683830bd6dd25580f7bc0c535521c25bf0625320da0b00d6202e3a7cba';KEEP='8cf2c09dd70012d6ae2c9286257d34959ef424a0a9da271152f750cc5754c6c5';C=2048;R=34
sha=lambda x:hashlib.sha256(x).hexdigest()
def read(path,h):
 if path.is_symlink()or not path.is_file()or path.stat().st_size>4<<20:raise ValueError('missing or unsafe '+path.name)
 b=path.read_bytes()
 if sha(b)!=h:raise ValueError('wrong signed data for '+path.name)
 return (l.split('\t')for l in b.decode().splitlines())
def hot(p,old):
 x,y,z=p;dx,dz=x-C,z-C;h=y-96
 if old=='minecraft:sea_lantern':return 'minecraft:shroomlight'
 if old not in ('minecraft:deepslate_bricks','minecraft:deepslate_tiles'):raise ValueError('unexpected building material')
 roll=(x*73856093^z*83492791^y*19349663)&0x7fffffff
 if y==112 and max(abs(dx),abs(dz))<R:
  dist=min(R-abs(dx),R-abs(dz));rib=(abs(abs(dx)-abs(dz))<=1 and dist<24)or min(abs(dx),abs(dz))<=1
  if dist in(0,1,7,8)or rib:b='polished_blackstone_bricks'
  elif dist in(2,9):b='smooth_basalt'
  elif min(abs(dx),abs(dz))in(10,11)and max(abs(dx),abs(dz))<24:b='red_nether_bricks'
  else:b='cracked_nether_bricks' if roll%14==0 else 'nether_bricks'
 else:
  u=dz if abs(dx)>=abs(dz)else dx;ed=min(abs(u-k)for k in(-34,-21,-7,7,21,34));arch=5+min(11,round((7-ed)**.5*2.35))
  if ed==0 or ed==1 and h>3:b='polished_basalt'
  elif h in(0,1,14,15):b='polished_blackstone_bricks'
  elif h in(2,13):b='red_nether_bricks'
  elif abs(h-arch)<=1 and ed<7:b='cracked_polished_blackstone_bricks' if roll%7==0 else 'polished_blackstone_bricks'
  elif h in(3,12)and ed<=2:b='chiseled_nether_bricks'
  else:b='cracked_nether_bricks'if roll%12==0 else 'nether_bricks'
 return 'minecraft:'+b

def run(world,config,stage=None):
 world,config=world.resolve(strict=True),config.resolve(strict=True);f=config/'phase-three-furnace';c=config/'arena-phase-bridge';w=World(world);lines=read(c/'phase-bridge-mask.tsv',BRIDGE);owned={tuple(map(int,t[1:4])):t[5]for t in lines};held={tuple(map(int,t[:3]))for t in read(f/'furnace-cells.tsv',LOWER)};keep={tuple(map(int,t[:3]))for t in read(f/'furnace-preserve.tsv',KEEP)}
 pos={(C+i,y,C+j)for y in range(96,113)for i in range(-R,R+1)for j in range(-R,R+1)if max(abs(i),abs(j))==R or y==112}
 if len(pos)!=9113 or len(keep)!=33 or len(held)!=16626 or not pos<=owned.keys()or pos&(keep|held):raise ValueError('overlap, missing ownership or unexpected base')
 rows=[];lamps=0
 for p in sorted(pos):
  prev=owned[p]
  if not w.matches(p,prev):raise ValueError('signed prior state mismatch at '+str(p)+'; nothing staged')
  val=hot(p,prev);lamps+=prev=='minecraft:sea_lantern';rows.append('%s\t%s\t%s\t%s\t%s\n'%(*p,prev,val))
 mask=''.join(rows).encode();
 if sha(mask)!=UPPER or lamps!=449:raise ValueError('derived cells differ from approved plan')
 if stage:
  stage=stage.resolve();
  if stage==world or stage==config or world in stage.parents or config in stage.parents:raise ValueError('stage into a NEW separate folder, not a game world/config')
  stage.mkdir(parents=True,exist_ok=False);(stage/'upper-forge-v1.tsv').write_bytes(mask);(stage/'upper-forge-v1.properties').write_text('schema=1\nenabled=true\ntemplate=caldera-a-upper-square\nlowerSha256='+LOWER+'\ncollapseSha256='+BRIDGE+'\npreserveSha256='+KEEP+'\nupperSha256='+UPPER+'\n')
 return dict(realCells=len(pos),perSide=1139,corners=68,roof=4489,retainedLightPositions=lamps,lowerUntouched=len(held),protected=len(keep),upperSHA=UPPER,stagedTo=str(stage) if stage else None)
if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--world',type=Path,required=True);p.add_argument('--config',type=Path,required=True,help='config/copimine');p.add_argument('--stage',type=Path,help='new separate output directory');a=p.parse_args()
 try:print(json.dumps(run(a.world,a.config,a.stage),ensure_ascii=False))
 except (OSError,ValueError,KeyError)as e:print(str(e),file=sys.stderr);sys.exit(2)
