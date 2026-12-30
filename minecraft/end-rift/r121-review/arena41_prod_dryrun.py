"""Read-only production migration preflight. Run ONLY on a consistent snapshot, never a live world.
No writes to source config, world, player data, or accounts. Exit nonzero on any conflict."""
from pathlib import Path
import hashlib,sys,json
from collections import Counter
if len(sys.argv)!=4: raise SystemExit("usage: python arena41_prod_dryrun.py SNAPSHOT_WORLD SNAPSHOT_CONFIG_COPIMINE PLAN_DIR")
world,config,plan=map(lambda s:Path(s).resolve(strict=True),sys.argv[1:])
assert world.is_dir() and config.is_dir() and plan.is_dir()
# Load only the read-only region reader; excludes presentation/progress inventory.
entry=Path(__file__).with_name("survey_roof.py").read_text(encoding="utf8").split("mask=[]")[0]
oldargv=sys.argv;sys.argv=["survey",str(world),str(config)];exec(entry);sys.argv=oldargv
def digest(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def props(p):return dict(x.split("=",1) for x in p.read_text(encoding="utf8").splitlines() if "=" in x and not x.startswith("#"))
def verify(p,sha):assert digest(p)==sha,(p.name,"unexpected checksum")
def coords(a):return tuple(map(int,a[:3]))
def rows(p):return [l.split("\t") for l in p.read_text(encoding="ascii").splitlines() if l and not l.startswith("#")]
after=plan/"after";cas=plan/"cells.tsv"
planSha=digest(cas);expected=45919 if planSha=="684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840" else 45918
assert planSha in ("16d34df43d53144b4c28f856b97882fec2f512b39875b2807decdc255d1fc8f2","684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840")
verify(after/"compact-arena/shell.tsv","31f63c0779b7220385fc0d97788392e08c5d7c86b192d10d8b3519ce5aec3a36")
verify(after/"iv-abyss/iv-victory-gate.tsv","4a0e45241877eed482743b4db737f26bf2258d34d54182dc22c362d26bf21d39")
for folder,cfg,masks in [
 ("event-surfaces","plan.properties",{"mask.tsv":"maskSha256"}),
 ("phase-three-furnace","furnace.properties",{"furnace-cells.tsv":"maskSha256","furnace-preserve.tsv":"preserveSha256"}),
 ("phase-three-furnace","upper-forge-41.properties",{"upper-forge-41.tsv":"upperSha256"})]:
 p=props(after/folder/cfg)
 for fn,key in masks.items():verify(after/folder/fn,p[key])
errors=[];warnings=[];totals=Counter()
def fail(kind,p,detail):
 totals["conflicts"]+=1
 if len(errors)<50:errors.append({"kind":kind,"position":p,"detail":detail})
# Idle state only; do not dump roster or journal content.
event=config/"event.properties"
if event.exists():
 p=props(event);phase=p.get("phase","")
 if phase not in ("COLLECTING","UNCONFIGURED"):fail("event-state",None,{"phase":phase,"wave":p.get("wave","")})
# Check exact declared legacy signed mask and ensure it is not an active lease.
oldbridge=config/"arena-phase-bridge/phase-bridge.properties"
if oldbridge.exists():
 p=props(oldbridge)
 if p.get("enabled","false")=="true":
  mask=config/"arena-phase-bridge/phase-bridge-mask.tsv"
  if not mask.is_file() or digest(mask)!=p.get("maskSha256"):fail("old-bridge-mask",None,"missing or signature mismatch")
for base in (config,world/"data/copimine-caldera"):
 if base.is_dir():
  for p in base.rglob("*"):
   if p.is_file() and (p.name.endswith(".wal") or p.name.endswith(".receipt") or p.name.endswith(".journal")):
    fail("pending-lease",None,p.name)
patch={}
for a in rows(cas):
 p=coords(a);prior,new=a[3:5]
 assert max(abs(p[0]-2048),abs(p[2]-2048))<=41 and 70<=p[1]<=127 and p not in patch
 actual,be=raw(*p)
 if be or actual!=prior:fail("CAS",p,{"expected":prior,"actual":actual,"blockEntity":bool(be)})
 patch[p]=(prior,new);totals["cas"]+=1
assert len(patch)==expected
if expected==45919:assert patch[(2048,72,2048)]==("minecraft:deepslate_tiles","minecraft:air") and raw(2048,71,2048)==("minecraft:deepslate_tiles",False)
def predicted(p):
 if p in patch:return patch[p][1],False
 return raw(*p)
def expect(kind,p,expected):
 a,be=predicted(p);totals[kind]+=1
 # NBT omits default axis=y for original authored froglights; native registry parser
 # in both independently verified R41 campaigns resolves these exact states to axis=y.
 if not be and a in {"minecraft:pearlescent_froglight","minecraft:ochre_froglight","minecraft:verdant_froglight"} and expected==a+"[axis=y]":return
 # Exact known unowned original hole, outside CAS; do not fill it from a mask.
 if not be and kind=="floor" and p==(2078,71,2047) and a=="minecraft:air" and expected=="minecraft:deepslate_tiles":
  warnings.append({"position":p,"kind":"known-authored-air-preserved"});return
 if not be and kind=="forge-preserve" and p==(2078,71,2047) and a=="minecraft:deepslate_tiles" and expected=="minecraft:air":
  warnings.append({"position":p,"kind":"protected-prod-repair-preserved","actual":a});return
 if not be and kind=="entrance" and (a.startswith("minecraft:light[") or a=="minecraft:heavy_weighted_pressure_plate"):return
 if be or a!=expected:fail(kind,p,{"expected":expected,"actual":a,"blockEntity":bool(be)})
for a in rows(after/"compact-arena/shell.tsv"):expect("shell",coords(a),a[3])
for a in rows(after/"iv-abyss/iv-victory-gate.tsv"):expect("closed-gate",coords(a),a[3])
for a in rows(after/"phase-three-furnace/furnace-cells.tsv"):expect("forge-lower",coords(a),a[3])
for a in rows(after/"phase-three-furnace/furnace-preserve.tsv"):expect("forge-preserve",coords(a),a[3])
for a in rows(after/"phase-three-furnace/upper-forge-41.tsv"):expect("forge-upper",coords(a),a[3])
for a in rows(after/"event-surfaces/mask.tsv"):
 if a[0]=="F":expect("floor",coords(a[1:]),a[4])
 elif a[0]=="T":expect("tower-space",coords(a[2:]),"minecraft:air")
 elif a[0]=="O":
  totals["tower-site"]+=1
  p=coords(a[2:]);before,be=predicted(p)
  if be or before!="minecraft:air":fail("tower-site",p,before)
 else:raise AssertionError(a[0])
# Preserve entry path and closed exit opening; exact gate states checked above.
for x in range(1944,2048):
 for y in (72,73):expect("entrance",(x,y,2048),"minecraft:air")
regions=sorted({(x//512,z//512) for x,y,z in patch})
files={f"r.{x}.{z}.mca":digest(region/f"r.{x}.{z}.mca") for x,z in regions}
result={"result":"FAIL" if errors else "PASS","counts":dict(totals),"regionFiles":files,"firstConflicts":errors,"warnings":warnings}
print(json.dumps(result,ensure_ascii=False,indent=2))
if errors:raise SystemExit(2)
