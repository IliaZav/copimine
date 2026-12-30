"""Read-only, deterministic resize of exact old authored chamber. No world writes.
Only output to a NEW directory; source and full original world remain intact."""
from pathlib import Path
from collections import Counter
import hashlib,sys,json,math
from functools import lru_cache
world,config,out=map(lambda p:Path(p).resolve(strict=False),sys.argv[1:4])
assert world.is_dir() and config.is_dir() and not out.exists() and world not in out.parents and config not in out.parents
# Shared read-only chunk block-state survey; does not parse player files.
entry=Path(__file__).with_name("survey_roof.py").read_text(encoding="utf8").split("mask=[]")[0]
argv=sys.argv;sys.argv=["survey",str(world),str(config)];exec(entry);sys.argv=argv
C=2048;OLD=34;R=41;Y=72;ROOF=127
air="minecraft:air";wallm={"minecraft:deepslate_bricks","minecraft:sea_lantern","minecraft:deepslate_tiles"}
plan={}
def readmask(path,props,key):
 data=path.read_bytes();m=dict(l.split("=",1) for l in props.read_text().splitlines() if "=" in l and not l.startswith("#"))
 assert hashlib.sha256(data).hexdigest()==m[key],path
 return list(l.split("\t") for l in data.decode().splitlines() if l and not l.startswith("#"))
def inside(p):return max(abs(p[0]-C),abs(p[2]-C))<=R and 70<=p[1]<=ROOF
def add(p,new,why,expected=None):
 assert inside(p),p
 a,be=raw(*p);assert not be,p
 if expected is not None:assert a==expected,(p,a,expected)
 if p in plan:assert plan[p][1]==air,(p,plan[p])
 if a!=new:plan[p]=(a,new,why)
 elif p in plan:del plan[p]
 return new
def newstate(p):return plan[p][1] if p in plan else raw(*p)[0]
bridge=config/"arena-phase-bridge"
rows=readmask(bridge/"phase-bridge-mask.tsv",bridge/"phase-bridge.properties","maskSha256")
shell={tuple(map(int,t[1:4])):t[5] for t in rows if t[4]=="shell"}
assert len(shell)==15616
for p,expected in shell.items():add(p,air,"old_signed_shell",expected)
# Old outer-only extensions INSIDE the enlarged chamber; archive their cells in the reversible CAS.
# The outer donor/external geometry beyond the newly approved chamber is untouched.
for y in range(113,127):
 for dx in range(-OLD,OLD+1):
  for dz in range(-OLD,OLD+1):
   if max(abs(dx),abs(dz))!=OLD:continue
   p=C+dx,y,C+dz;a,be=raw(*p)
   assert a in wallm and not be,(p,a)
   add(p,air,"old_hidden_shell",a)
# Annul old hidden ceiling panel inside the now higher chamber, not any other blocks.
trim={"minecraft:black_concrete","minecraft:polished_blackstone","minecraft:crying_obsidian","minecraft:pearlescent_froglight"}
for x in range(C-OLD+1,C+OLD):
 for z in range(C-OLD+1,C+OLD):
  for y in range(113,127):
   p=x,y,z;a,be=raw(*p)
   if a==air:continue
   assert not be
   if y==116 and a.split("[")[0] in trim:add(p,air,"archive_old_outer_rift",a)
   elif y==114 and a.split("[")[0]=="minecraft:light":add(p,air,"archive_old_outer_light",a)
   else:raise ValueError(("foreign/unknown inside new ceiling",p,a))
# Preserve original actual corridor and its five-wide arch (not horizontally stretched).
# New east boundary takes a matching signed iron gate; original exit and portal kept.
newShell={};newGate=[]
def src_axis(i):return round(i*OLD/R)
for y in range(Y,ROOF):
 oy=Y+round((y-Y)*(112-Y-1)/(ROOF-Y-1));oy=y if y<=77 else max(77,oy)
 for dx in range(-R,R+1):
  for dz in range(-R,R+1):
   if max(abs(dx),abs(dz))!=R:continue
   p=C+dx,y,C+dz;a,be=raw(*p);assert not be
   if dx==-R and (y<=73 and abs(dz)<=2 or 74<=y<=76 and abs(dz)<=1):
    assert a==air,p;continue
   if dx==R and Y<=y<=78 and abs(dz)<=2:
    assert a==air,p;add(p,"minecraft:iron_block","signed_exit_inner_gate",air);newGate.append(p);continue
   src=(C+src_axis(dx),oy,C+src_axis(dz));target=shell.get(src,"minecraft:deepslate_bricks")
   if a!=air:
    # Only the existing entrance sides and roof touch the new edge; no foreign overlap.
    assert dx==-R and abs(dz)<=5 and y<=77 and a in wallm,(p,a)
    target=a
   add(p,target,"expanded_shell",a);newShell[p]=target
for dx in range(-R,R+1):
 for dz in range(-R,R+1):
  p=C+dx,ROOF,C+dz;a,be=raw(*p)
  assert not be and (a==air or max(abs(dx),abs(dz))==OLD and a in wallm),(p,a)
  target=a if a!=air else shell[(C+src_axis(dx),112,C+src_axis(dz))]
  add(p,target,"expanded_roof",a);newShell[p]=target
# Keep existing floor/decor as-is, fill exactly observed missing deck cells on outer edge.
for x in range(C-R,C+R+1):
 for z in range(C-R,C+R+1):
  if max(abs(x-C),abs(z-C))<=OLD:continue
  p=x,71,z;a,be=raw(*p);assert not be
  if a==air:
   add(p,"minecraft:deepslate_tiles","deck_gap",air)
   q=x,70,z;b,be=raw(*q);assert not be
   if b==air:add(q,"minecraft:deepslate","deck_support",air)
# Check every walking entrance cell and final portal path. Do not copy/move original outer gate or portal.
for x in range(2007,2016):
 for y in (72,73):assert newstate((x,y,C)).split("[")[0] in {air,"minecraft:light"},("entry",x,y,newstate((x,y,C)))
for x in range(2090,2106):
 for y in (72,73):assert raw(x,y,C)[0]==air,("exit",x,y)
assert len(newGate)==35 and sum(y==ROOF for x,y,z in newShell)==83*83
# Adapt explicit wave-four tower anchors, keep actual 51-cell structure per tower.
surface=config/"event-surfaces";rs=readmask(surface/"mask.tsv",surface/"plan.properties","maskSha256")
oldO={int(t[1]):tuple(map(int,t[2:5])) for t in rs if t[0]=="O"}
newO={i:(C+round((p[0]-C)*R/OLD),p[1],C+round((p[2]-C)*R/OLD)) for i,p in oldO.items()}
surf=[]
for t in rs:
 if t[0]=="O":p=newO[int(t[1])];surf.append(("O",t[1],*p))
 elif t[0]=="T":
  i=int(t[1]);p=tuple(map(int,t[2:5]));q=tuple(p[n]+newO[i][n]-oldO[i][n] for n in range(3));assert newstate(q)==air,q;surf.append(("T",i,*q))
 else:surf.append(tuple(t))
oldF={tuple(map(int,t[1:4])) for t in rs if t[0]=="F"};allowed={t[4] for t in rs if t[0]=="F"}
for x in range(C-R,C+R+1):
 for z in range(C-R,C+R+1):
  if (x-C)**2+(z-C)**2>=(R-.75)**2:continue
  p=x,71,z
  if p in oldF or (x-C)**2+(z-C)**2<=(OLD+.25)**2:continue
  a=newstate(p)
  if a in allowed:surf.append(("F",*p,a))
out.mkdir()
def write(name,data):
 t=out/name;t.parent.mkdir(parents=True,exist_ok=True); t.write_bytes(data);return hashlib.sha256(data).hexdigest()
def tsv(rows):return "".join("\t".join(map(str,row))+"\n" for row in rows).encode("ascii")
def prop(path,key,value):
 data=path.read_text();line=[l for l in data.splitlines() if l.startswith(key+"=")];assert len(line)==1,key;return data.replace(line[0],key+"="+str(value))
hashCAS=write("cells.tsv",tsv((*p,*v) for p,v in sorted(plan.items())))
hashShell=write("after/compact-arena/shell.tsv",tsv((*p,v) for p,v in sorted(newShell.items())))
surfaceSHA=write("after/event-surfaces/mask.tsv",tsv(surf))
sp=prop(surface/"plan.properties","radius",R)
sp="\n".join("maskSha256="+surfaceSHA if l.startswith("maskSha256=") else l for l in sp.splitlines())+"\n";write("after/event-surfaces/plan.properties",sp.encode())
f=config/"iv-abyss";oldGate=readmask(f/"iv-victory-gate.tsv",f/"iv-victory-gate.properties","maskSha256")
gateSHA=write("after/iv-abyss/iv-victory-gate.tsv",tsv([*oldGate,*[(*p,"minecraft:iron_block") for p in newGate]]))
write("after/iv-abyss/iv-victory-gate.properties",prop(f/"iv-victory-gate.properties","maskSha256",gateSHA).encode())
# Old expansion disabled for the new compact world, archival exact master retained elsewhere.
write("after/arena-phase-bridge/phase-bridge.properties",prop(bridge/"phase-bridge.properties","enabled","false").encode())
write("after/arena.properties",prop(config/"arena.properties","radius",R).encode())
write("after/compact-arena/compact.properties",f"schema=1\nenabled=true\ndimension=minecraft:overworld\ncenterX=2048.5\ncenterY=72.0\ncenterZ=2048.5\nradius=41\nroofY=127\nshellSha256={hashShell}\ngateSha256={gateSHA}\n".encode())
report=dict(casSHA=hashCAS,cells=len(plan),parts=dict(Counter(v[2] for v in plan.values())),shell=len(newShell),roof=6889,shellSHA=hashShell,surfaceSHA=surfaceSHA,gateSHA=gateSHA,towerPositions=newO,gateCells=len(oldGate)+len(newGate),floorMask=sum(t[0]=="F" for t in surf))
write("report.json",json.dumps(report,indent=2).encode());print(report)
