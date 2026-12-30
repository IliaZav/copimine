"""Generate a CAS plan and updated signed configs for ONE offline, pristine local test snapshot.
Usage: python make_roof_plan.py <original-world> <original-config/copimine> <new-empty-output-dir>.
Does not modify the source. Never widen the footprint to arbitrary non-air blocks."""
from pathlib import Path
from hashlib import sha256
from math import hypot
import re,sys,shutil,json
import survey_roof as src
out=Path(sys.argv[3]).resolve()
out.mkdir(parents=True,exist_ok=False)
air="minecraft:air"; transitions={}; preserved={};parts={}
def move(old,new,why,expected,preserve=False):
 a,e=src.raw(*old);b,e2=src.raw(*new)
 if e or e2:raise ValueError("Block entity in plan")
 if a.split("[")[0] not in expected:raise ValueError(("Source shape",old,a))
 if b!=air:
    if not preserve or b.split("[")[0] not in {"minecraft:deepslate_bricks","minecraft:sea_lantern","minecraft:polished_basalt"}:
        raise ValueError(("Unapproved destination",new,b))
    preserved[old]=a;preserved[new]=b;return
 assert old not in transitions and new not in transitions
 transitions[old]=(a,air,why);transitions[new]=(air,a,why);parts[why]=1+parts.get(why,0)
roof={"minecraft:deepslate_bricks","minecraft:chiseled_deepslate","minecraft:sea_lantern"}
panel={"minecraft:black_concrete","minecraft:polished_blackstone","minecraft:crying_obsidian","minecraft:pearlescent_froglight"}
roofCount=0
for x in range(1986,2111):
 for z in range(1986,2111):
  r=hypot(x-2048,z-2048)
  if r>62:continue
  roofCount+=1;move((x,132,z),(x,122,z),"roof",roof,True)
  if r<25 and src.block(x,116,z)[0] in panel:
    move((x,116,z),(x,121,z),"authored-rift-trim",panel)
assert roofCount==12061
for x,y,z in src.mask:
 if y==114:move((x,y,z),(x,y+5,z),"rift-light",{"minecraft:light"})
assert parts["authored-rift-trim"]==1805 and parts["rift-light"]==8 and len(preserved)//2+parts["roof"]==12061
assert not (transitions.keys()&preserved.keys())
def write(name,data):
 p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data);return p
data="".join(f"{x}\t{y}\t{z}\t{a}\t{b}\t{why}\n" for (x,y,z),(a,b,why) in sorted(transitions.items()))
write("roof-cas.tsv",data.encode('ascii'))
write("preserve.tsv","".join(f"{x}\t{y}\t{z}\t{s}\n" for (x,y,z),s in sorted(preserved.items())).encode('ascii'))
conf=src.config
def change(data,key,old,new):
 a=f"{key}={old}".encode();b=f"{key}={new}".encode();assert data.count(a)==1;return data.replace(a,b)
def digest(b):return sha256(b).hexdigest()
ref="iv-abyss/iv-vault-mask.tsv";orig=(conf/ref).read_bytes()
mask2="".join(f"{k}\t{x}\t{int(y)+5}\t{z}\n" for l in orig.decode().splitlines() if l for k,x,y,z in [l.split("\t")]).encode()
v="iv-abyss/iv-vault.properties";vc=(conf/v).read_bytes();newv=change(change(vc,"maskSha256",digest(orig),digest(mask2)),"roofY","116","121")
files=( "iv-abyss.properties","iv-abyss-mask.tsv","iv-vault.properties","iv-vault-mask.tsv","iv-victory-gate.properties","iv-victory-gate.tsv")
before={n:(conf/"iv-abyss"/n).read_bytes() for n in files};after={**before,"iv-vault-mask.tsv":mask2,"iv-vault.properties":newv}
ident=lambda vals:digest(b"".join(vals[n]+b"\x00" for n in files))
bridge="arena-phase-bridge/phase-bridge.properties";br=(conf/bridge).read_bytes()
changed={ref:(orig,mask2),v:(vc,newv),bridge:(br,change(br,"outerPlansSha256",ident(before),ident(after)))}
for f,(old,new) in changed.items():write("before/"+f,old);write("after/"+f,new)
report={"originY":132,"newRoofY":122,"riftY":121,"fixtureOnly":True,"pairs":parts,"preservedJunctions":len(preserved)//2,"casCells":len(transitions),"manifestSHA":digest(data.encode()),"untouchedSHA":digest((out/"preserve.tsv").read_bytes()),"originalOuterSHA":ident(before),"proposedOuterSHA":ident(after)}
write("plan.json",(json.dumps(report,indent=2)+"\n").encode())
print(report)
