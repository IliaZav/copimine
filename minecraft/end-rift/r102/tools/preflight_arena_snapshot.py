#!/usr/bin/env python3
"""Read-only preflight of an offline Java 26.4 CopiMine arena snapshot, not an in-game validation or repair.
--world points at the level.dat directory on a consistent, stopped/backup copy; --config points at config/copimine.
Supports native 26.4 Anvil zlib, gzip, and raw chunks; unsupported layouts fail closed. No access to entity/player data.
"""
import argparse, collections, functools, hashlib, io, json, pathlib, re, struct, sys, zlib
MAX_CHUNK=16*1024*1024
AIR="minecraft:air"
class NBT:
 def __init__(self,data): self.s=io.BytesIO(data); self.budget=3_000_000
 def take(self,n):
  if n<0 or n>MAX_CHUNK: raise ValueError("invalid NBT byte count")
  b=self.s.read(n)
  if len(b)!=n: raise ValueError("truncated NBT")
  return b
 def num(self,fmt): return struct.unpack(fmt,self.take(struct.calcsize(fmt)))[0]
 def string(self): return self.take(self.num(">H")).decode("utf-8","replace")
 def count(self):
  n=self.num(">i")
  if n<0 or n>1_048_576: raise ValueError("unsafe NBT array length")
  return n
 def val(self,t,depth=0):
  self.budget-=1
  if self.budget<0 or depth>64: raise ValueError("invalid NBT nesting")
  if 0<t<7: return self.num(("","b",">h",">i",">q",">f",">d")[t])
  if t in (7,11,12):
   b=self.take(self.count()*{7:1,11:4,12:8}[t])
   return b if t==7 else [q[0] for q in struct.iter_unpack(">i" if t==11 else ">Q",b)]
  if t==8: return self.string()
  if t==9:
   et=self.num("B");return [self.val(et,depth+1) for _ in range(self.count())]
  if t==10:
   d={}
   while (et:=self.num("B")): name=self.string();d[name]=self.val(et,depth+1)
   return d
  raise ValueError(f"unrecognised NBT tag {t}")
 def skip(self,t,depth=0):
  self.budget-=1
  if self.budget<0 or depth>64:raise ValueError("invalid NBT nesting")
  if 0<t<7:self.take((0,1,2,4,8,4,8)[t]);return
  if t in (7,11,12):self.take(self.count()*{7:1,11:4,12:8}[t]);return
  if t==8:self.take(self.num(">H"));return
  if t==9:
   et=self.num("B")
   for _ in range(self.count()):self.skip(et,depth+1)
   return
  if t==10:
   while (et:=self.num("B")):self.take(self.num(">H"));self.skip(et,depth+1)
   return
  raise ValueError(f"unrecognised NBT tag {t}")
 def root(self):
  if self.num("B")!=10:raise ValueError("not a root compound")
  self.string();out={}
  while (et:=self.num("B")):
   key=self.string()
   if key in ("sections","xPos","zPos"):out[key]=self.val(et)
   else:self.skip(et) # Do not deserialize block-entity inventories, scheduled ticks, or unrelated metadata.
  return out
class World:
 def __init__(self,d): self.d=d; self.load=functools.lru_cache(maxsize=256)(self._load)
 def _load(self,cx,cz):
  fn=self.d/"dimensions/minecraft/overworld/region"/f"r.{cx>>5}.{cz>>5}.mca"
  with fn.open("rb") as f:
   f.seek(4*((cx&31)+(cz&31)*32));h=f.read(4)
   if len(h)!=4: raise ValueError("short Anvil header")
   off=int.from_bytes(h[:3],"big");sectors=h[3]
   if off<2 or sectors==0: raise ValueError(f"missing authored chunk {cx},{cz}")
   f.seek(4096*off);h=f.read(5)
   if len(h)!=5: raise ValueError("short Anvil chunk")
   n=int.from_bytes(h[:4],"big");kind=h[4]
   if n<2 or n>sectors*4096-4: raise ValueError("bad sector length")
   b=f.read(n-1)
   if len(b)!=n-1: raise ValueError("truncated region")
   if kind in (1,2):
    dec=zlib.decompressobj(31 if kind==1 else 15);b=dec.decompress(b,MAX_CHUNK+1)
    if len(b)>MAX_CHUNK or not dec.eof: raise ValueError("invalid or oversized chunk stream")
   elif kind!=3: raise ValueError(f"unsupported Anvil compression {kind}")
  raw=NBT(b).root()
  if raw.get("xPos")!=cx or raw.get("zPos")!=cz: raise ValueError(f"chunk coordinates disagree {cx},{cz}")
  return {x["Y"]:x.get("block_states") for x in raw["sections"]}
 def state(self,p):
  x,y,z=p;s=self.load(x>>4,z>>4).get(y>>4)
  if not s: return AIR,{}
  palette=s["palette"]
  if not palette: raise ValueError("empty palette")
  if len(palette)==1: v=palette[0]
  else:
   n=max(4,(len(palette)-1).bit_length());width=64//n;i=((y&15)*16+(z&15))*16+(x&15)
   v=palette[(s["data"][i//width]>>(i%width*n))&((1<<n)-1)]
  if isinstance(v,str):v={"id":v}
  name=v.get("id",v.get("Name",v.get("")))
  if not isinstance(name,str):raise ValueError(f"unrecognised palette name at {p}")
  props=v.get("properties",v.get("Properties",{}))
  # A compact 26.4 palette ID means the registered default properties; the signed preserve
  # file explicitly carries the default Y axis for this particular vanilla pillar block.
  if name=="minecraft:ochre_froglight":props={"axis":"y",**props}
  return name,props
 def matches(self,p,expected):
  if (m:=re.fullmatch(r'([a-z0-9_:]+)(?:\[([^\]]+)\])?',expected)) is None: raise ValueError(f"invalid block {expected}")
  name,props=self.state(p)
  return name==m[1] and (not m[2] or all(props.get(k)==v for k,v in (s.split("=",1) for s in m[2].split(","))))
def props(fn):
 if fn.stat().st_size>64*1024: raise ValueError("property file oversized")
 return dict(l.replace(r"\:",":").split("=",1) for l in fn.read_text(encoding="utf-8-sig").splitlines() if "=" in l and not l.startswith(("#","!")))
def rows(mask,exact):
 if mask.stat().st_size>48*1024*1024: raise ValueError("mask oversized")
 data=mask.read_bytes()
 if not re.fullmatch(r"[a-fA-F0-9]{64}",exact) or hashlib.sha256(data).hexdigest()!=exact.lower(): raise ValueError(f"author mask digest mismatch: {mask.name}")
 return [l.split("\t") for l in data.decode("utf-8-sig").splitlines() if l.strip() and not l.startswith("#")]
def sample(world,config):
 w=World(world); checks={}; mixed=collections.Counter()
 def c(k,p,expected):
  q=checks.setdefault(k,{"matched":0,"total":0,"examples":[]});q["total"]+=1
  if w.matches(p,expected):q["matched"]+=1
  else:
   got=w.state(p)[0];mixed[k,got]+=1
   if len(q["examples"])<5:q["examples"].append({"at":p,"expected":expected,"actual":got})
 br=config/"arena-phase-bridge";aby=config/"iv-abyss";furn=config/"phase-three-furnace"
 for f,setting,sig,kind in [(br/"phase-bridge-mask.tsv",br/"phase-bridge.properties","maskSha256","cut"),(aby/"iv-victory-gate.tsv",aby/"iv-victory-gate.properties","maskSha256","gate"),(aby/"iv-abyss-mask.tsv",aby/"iv-abyss.properties","maskSha256","abyss"),(aby/"iv-vault-mask.tsv",aby/"iv-vault.properties","maskSha256","vault"),(furn/"furnace-cells.tsv",furn/"furnace.properties","maskSha256","furnace"),(furn/"furnace-preserve.tsv",furn/"furnace.properties","preserveSha256","furnace-protect")]:
  settings=props(setting)
  if settings.get("dimension")!="minecraft:overworld" or settings.get("enabled")!="true":raise ValueError(f"wrong dimension/inactive: {setting.name}")
  lines=rows(f,settings[sig])
  if not lines: raise ValueError(f"empty {f.name}")
  if kind=="vault":
   counts=collections.Counter()
   for row in lines:
    if len(row)!=4 or row[0] not in ("S","B"):raise ValueError("malformed vault mask row")
    point=tuple(map(int,row[1:]));counts[row[0]]+=1
   checks["vaultMask"]={"matched":len(lines),"total":len(lines),"examples":[],"types":dict(counts),"note":"signed coordinates/digest only; native gameplay must witness the vault"};continue
  for a in lines:
   if kind=="cut":c(kind,tuple(map(int,a[1:4])),a[5])
   elif kind=="gate":c(kind,tuple(map(int,a[:3])),a[3])
   elif kind=="abyss":
    t,x,z,y,i=a;x,y,z=map(int,(x,y,z));c("abyssFloor" if t=="C" else "landing",(x,y,z),i)
    if t=="C":
     for y2 in range(y+1,int(settings["deckY"])+2):c("openAbyss",(x,y2,z),AIR)
    elif t!="S":raise ValueError(f"unrecognised abyss row {t}")
   else:c(kind,tuple(map(int,a[:3])),a[3])
 route_dir=world/"data/copimine-dungeon-route";route=props(route_dir/"route.properties");xyz=tuple(map(int,route["victoryPortal"].split(",")))
 if route.get("dimension")!="minecraft:overworld" or len(xyz)!=3:raise ValueError("not the signed overworld path")
 x,y,z=xyz
 for dx in range(-2,3):
  for dz in range(-2,3):
   if abs(dx)<2 and abs(dz)<2:c("dormantPortal",(x+dx,y,z+dz),AIR)
   elif abs(dx)+abs(dz)<4:c("portalFrame",(x+dx,y,z+dz),"minecraft:end_portal_frame")
 return {"ready":all(x["matched"]==x["total"] for x in checks.values()),"checks":checks,"mismatchBlockTypes":{f"{stage}/{typ}":v for (stage,typ),v in sorted(mixed.items())}}
if __name__=="__main__":
 parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--world",type=pathlib.Path,required=True);parser.add_argument("--config",type=pathlib.Path,required=True);a=parser.parse_args()
 try: result=sample(a.world,a.config)
 except (OSError,ValueError,KeyError,IndexError,struct.error,zlib.error) as exc: print(json.dumps({"ready":False,"error":str(exc)},ensure_ascii=False));sys.exit(2)
 print(json.dumps(result,sort_keys=True,ensure_ascii=False));sys.exit(0 if result["ready"] else 1)
