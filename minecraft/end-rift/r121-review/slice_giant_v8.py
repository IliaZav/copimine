"""Read the actual V2 start/clear packets emitted to native QA participant; select complete cast."""
from pathlib import Path
from collections import defaultdict
import base64,sys
source,target=map(Path,sys.argv[1:]);rows=defaultdict(list);frame=None;end=None;start=None;zone=None;B={}
for l in source.open(encoding="utf8"):
 a=l.rstrip().split("\t")
 if len(a)<3:continue
 t=int(a[1]);rows[t].append(l)
 if a[0]=="A":zone=a[2:6]
 if a[0]=="B":B[t]=a
 if a[0]=="J":
    if frame is None and a[6]=="0":frame=a;start=t-int(a[13])
    if frame and a[3]==frame[3] and a[6]=="1":end=t;break
assert frame and end and end-start>=156 and float(zone[3])==41
with target.open('x',encoding="utf8") as out:
 print("ZONE",*zone,3,base64.b64encode("IV / Гигантское щупальце".encode()).decode(),sep="\t",file=out)
 print("META",13,start,start+64,end,sep="\t",file=out)
 for t in range(start,end+1):
  assert t in B,t
  out.writelines(l for l in rows[t] if not l.startswith("A\t"))
print("GIANT_NATIVE_PACKET",frame,"START",start,"END",end)
