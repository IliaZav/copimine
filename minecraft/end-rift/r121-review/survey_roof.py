"""Read-only authored block survey in a supplied prebattle fixture. No block writes, no NBT inventories/players exported."""
import io,zlib,gzip,sys
from pathlib import Path
from collections import Counter
from functools import lru_cache
import nbtlib
world,config=map(Path,sys.argv[1:3])
region=world/"dimensions/minecraft/overworld/region"
@lru_cache(maxsize=256)
def blocks(cx,cz):
    p=region/f"r.{cx//32}.{cz//32}.mca"
    with p.open('rb') as f:
        f.seek(4*((cx%32)+(cz%32)*32));h=f.read(4);offset=int.from_bytes(h[:3],"big")
        if offset==0:raise ValueError("unloaded author chunk")
        f.seek(4096*offset);length=int.from_bytes(f.read(4),"big");method=f.read(1)[0];data=f.read(length-1)
    if method not in (1,2,3):raise ValueError("unknown compression")
    obj=nbtlib.File.parse(io.BytesIO({1:gzip.decompress,2:zlib.decompress,3:lambda x:x}[method](data)))
    sects={int(s["Y"]):s.get("block_states") for s in obj["sections"]}
    occupied={(int(be["x"]),int(be["y"]),int(be["z"])) for be in obj.get("block_entities",())}
    return sects,occupied
def raw(x,y,z):
    d,e=blocks(x//16,z//16);s=d.get(y//16)
    if s is None:return "minecraft:air",False
    p=s["palette"];i=(y%16)*256+(z%16)*16+x%16
    if len(p)==1:j=0
    else:
        bits=max(4,(len(p)-1).bit_length());width=64//bits
        j=(int(s["data"][i//width])>>((i%width)*bits))&((1<<bits)-1)
    entry=p[j];name=entry.get("Name",entry.get("id",entry.get(""))) if hasattr(entry,"get") else str(entry)
    if name is None:raise ValueError("unrecognized block-state name")
    props=entry.get("Properties",entry.get("properties",{})) if hasattr(entry,"get") else {}
    props=",".join(str(k)+"="+str(props[k]) for k in sorted(props))
    return str(name)+("["+props+"]" if props else ""),(x,y,z) in e
def block(x,y,z):
    a,b=raw(x,y,z);return a.split("[",1)[0],b
mask=[]
for l in (config/"iv-abyss/iv-vault-mask.tsv").read_text().splitlines():
    if not l or l.startswith("#"):continue
    tag,*parts=l.split("\t");x,y,z=map(int,parts);mask.append((x,y,z))
bridge={tuple(map(int,l.split("\t")[1:4])) for l in (config/"arena-phase-bridge/phase-bridge-mask.tsv").read_text().splitlines() if l and not l.startswith("#")}
origin=Counter();target=Counter();other=Counter();denied=set();bes=0
for x,y,z in mask:
    source,sbe=block(x,y,z);dest,dbe=block(x,y-10,z)
    origin[source]+=1;target[dest]+=1;bes+=int(sbe or dbe)
    if dest!="minecraft:air" and (x,y-10,z) not in bridge:other[dest]+=1;denied.add((x,y-10,z))
print("signedVaultCells",len(mask),"original",dict(origin),"minus10",dict(target),"destinationOutsideSmallRemoval",dict(other),"tileEntities",bes)
print("occupied positions outside mask (first 12)",sorted(denied)[:12])
patch=set(mask)
for y in range(113,119):
 orig=Counter();foreign=Counter();overwritten=Counter()
 for x in range(1990,2107):
  for z in range(1990,2107):
   if (x-2048)**2+(z-2048)**2>58**2:continue
   a,_=block(x,y,z);d,_=block(x,y-10,z)
   if a!="minecraft:air":
    orig[a]+=1
    if (x,y,z) not in patch:foreign[a]+=1
    if d!="minecraft:air" and (x,y-10,z) not in bridge:overwritten[d]+=1
 print("diskY",y,"solidOrLight",orig.total(),"outsideSignedVault",foreign.total(),"sample",foreign.most_common(4),"destinationConflict",overwritten.most_common(4))
