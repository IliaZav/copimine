"""Stage native survey-derived Caldera A lower and exact resampled original approved upper palette."""
from pathlib import Path
from hashlib import sha256
import sys,shutil,json
plan,snapshot=map(lambda p:Path(p).resolve(strict=True),sys.argv[1:3])
assert (snapshot/"forward.ok").is_file()
target=plan/"after/phase-three-furnace";target.mkdir(exist_ok=True)
for name in ("furnace-cells.tsv","furnace-preserve.tsv","furnace.properties"):
 source=snapshot/"draft-lower"/name;dest=target/name
 if dest.exists():assert dest.read_bytes()==source.read_bytes()
 else:shutil.copy2(source,dest)
C=2048;R=41
def digest(b):return sha256(b).hexdigest()
props=dict(l.split("=",1) for l in (target/"furnace.properties").read_text().splitlines() if "=" in l and not l.startswith("#"))
lower=(target/"furnace-cells.tsv").read_bytes();keep=(target/"furnace-preserve.tsv").read_bytes()
assert digest(lower)==props["maskSha256"] and digest(keep)==props["preserveSha256"]
previous=Path("D:/Desktop/Copimine/event-2612/live105FinalR6/config/copimine/phase-three-furnace/upper-forge-v1.tsv").read_bytes()
assert digest(previous)=="6885693f5db5b26ce706f8d8db2d2a77fe85ec618390e79314eba46f50f02ac5"
old={tuple(map(int,t[:3])):t[4] for t in (l.split("\t") for l in previous.decode().splitlines())}
shell=(plan/"after/compact-arena/shell.tsv").read_bytes()
assert digest(shell)=="31f63c0779b7220385fc0d97788392e08c5d7c86b192d10d8b3519ce5aec3a36"
upper=[];lights=0
for l in shell.decode().splitlines():
 x,y,z,prior=l.split("\t");x,y,z=map(int,(x,y,z))
 if y<96:continue
 if prior=="minecraft:sea_lantern":after="minecraft:shroomlight";lights+=1
 else:
  assert prior in {"minecraft:deepslate_bricks","minecraft:deepslate_tiles"}
  ox=C+round((x-C)*34/41); oz=C+round((z-C)*34/41);oy=112 if y==127 else 96+min(15,round((y-96)*15/30))
  after=old[(ox,oy,oz)]
  if after=="minecraft:shroomlight":after="minecraft:nether_bricks"
 upper.append((x,y,z,prior,after))
assert len(upper)==31*328+6889
b="".join("\t".join(map(str,row))+"\n" for row in upper).encode("ascii")
upperSHA=digest(b);(target/"upper-forge-41.tsv").write_bytes(b)
m=f"schema=1\nenabled=true\ntemplate=caldera-a-upper-41\nlowerSha256={digest(lower)}\npreserveSha256={digest(keep)}\nshellSha256={digest(shell)}\nupperSha256={upperSHA}\n"
(target/"upper-forge-41.properties").write_text(m,encoding="ascii")
report=dict(lowerCells=len(lower.splitlines()),preservedCells=len(keep.splitlines()),upperCells=len(upper),lights=lights,total=len(lower.splitlines())+len(upper),lowerSHA=digest(lower),keepSHA=digest(keep),upperSHA=upperSHA,shellSHA=digest(shell))
(plan/"furnace-report.json").write_text(json.dumps(report,indent=2));print(report)
