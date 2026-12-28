"""Read-only, offline post-shutdown .mca verification. Does not trust a live witness or edit a world."""
from pathlib import Path
import argparse,sys,hashlib,collections,json
root=Path(__file__).resolve().parents[3];sys.path.insert(0,str(root/'tools'))
from preflight_arena_snapshot import World
from prepare_upper_forge import UPPER,KEEP,read
def probe(world,config):
 w=World(world);ref=config/'phase-three-furnace';stats=collections.Counter();unexpected=[]
 for vals in read(ref/'upper-forge-v1.tsv',UPPER):
  p=tuple(map(int,vals[:3]));v=w.state(p)[0]
  if w.matches(p,vals[3]):key='original'
  elif w.matches(p,vals[4]):key='forge'
  elif v=='minecraft:air':key='air'
  else:key='other';unexpected.append([p,v])
  stats[key]+=1
 preserve=sum(w.matches(tuple(map(int,vals[:3])),vals[3])for vals in read(ref/'furnace-preserve.tsv',KEEP))
 gates=[tuple(map(int,l.split('\t')[:3]))for l in (config/'iv-abyss/iv-victory-gate.tsv').read_text().splitlines() if l.strip() and not l.startswith('#')]
 closed=sum(w.state(p)[0]=='minecraft:iron_block'for p in gates);openGates=sum(w.state(p)[0]=='minecraft:air'for p in gates)
 portal=sum(w.state((x,72,z))[0]=='minecraft:end_portal'for x in range(2115,2118)for z in range(2047,2050));frames=sum(w.state((x,72,z))[0]=='minecraft:end_portal_frame' for x in range(2114,2119)for z in range(2046,2051))
 return {'upper':dict(stats),'protect33':preserve,'gatesClosed':closed,'gatesOpen':openGates,'endCells':portal,'endFrames':frames,'otherAt':unexpected[:4]}
if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('world',type=Path);p.add_argument('config',type=Path);a=p.parse_args();print(json.dumps(probe(a.world,a.config),separators=(',',':')))
