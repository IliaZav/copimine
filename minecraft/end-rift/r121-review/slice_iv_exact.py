"""Three allowed IV native casts, each full and isolated. Anonymised QA actor ids only."""
import collections,base64,math,sys,json
from pathlib import Path
src,dst=map(Path,sys.argv[1:]);dst.mkdir(exist_ok=True)
rows=collections.defaultdict(list);B={};K=collections.defaultdict(dict);H=collections.defaultdict(dict);C=collections.defaultdict(lambda:collections.defaultdict(list));P={};zone=None
for line in src.open(encoding="utf8"):
 a=line.rstrip().split("\t")
 if len(a)<3:continue
 k,t=a[0],int(a[1]);rows[t].append(line)
 if k=="A" and zone is None:zone=a[2:6]
 if k=="B":B[t]=a
 if k=="K":K[(a[2],int(a[3]))][t]=a
 if k=="H":H[int(a[3])][t]=a
 if k=="C" and a[3]=="GRAB_THROW":C[int(a[4])][int(a[2])].append(a)
 if k=="P":P[t,int(a[2])]=a
assert float(zone[3])==34
report={}
def emit(name,title,who,start,hit,finish,evidence):
 assert all(t in B and B[t][-1]=="3" for t in range(start,finish+1))
 with (dst/(name+".tsv")).open('x',encoding="utf8") as out:
  print("ZONE",*zone,3,base64.b64encode(title.encode()).decode(),sep="\t",file=out)
  print("META",who,start,hit,finish,sep="\t",file=out)
  for t in range(start,finish+1):
   out.writelines(l for l in rows[t] if not l.startswith("A\t"))
 report[name]={"start":start,"hit":hit,"end":finish,"seconds":(finish-start)/20.,**evidence}
def throwing(t,who):
 p0=P.get((t,who))
 if p0 is None:return 0,0
 origin=tuple(map(float,p0[3:6]));near=origin;dist=0;last=0
 for tick in range(t+1,t+25):
  q=P.get((tick,who))
  if q is None:break
  pos=tuple(map(float,q[3:6]))
  if math.dist(pos,near)>5:break
  near=pos;dist=max(dist,math.dist(origin,pos));last=tick
  if tick>t+4 and pos[1]<72.05:break
 return dist,last
# Hand: physically held/released target and native throw packet.
hand=[]
for start,r in H.items():
 release=start+70
 if start not in r or release not in r or not any(a[7]=="true" for a in r.values()):continue
 if not any(l.startswith("X\t") and l.rstrip().endswith("guardian_seal_throw") for t in (release-1,release,release+1) for l in rows[t]):continue
 who=int(r[start][2]);dist,last=throwing(release,who)
 if last==0:continue
 height=max(float(P[t,who][4]) for t,q in r.items() if q[7]=="true" and (t,who) in P)-float(P[start,who][4])
 finish=max(start+100,last+3)
 if not all(t in B for t in range(start,finish+1)):continue
 hand.append((dist,height,who,start,release,finish))
assert hand
distance,height,who,start,release,finish=max(hand)
emit("hand-grab","IV / Ближний захват рукой",who,start,release,finish,{"actualTarget":who,"lift":round(height,2),"throwTravel":round(distance,2)})
# Kagune: all actual held and thrown targets, include complete recovery without another cast.
grabs=[]
for start,rr in C.items():
 k=K.get(("GRAB_THROW",start))
 if not k:continue
 row=next(iter(k.values()));warn,active,recover=map(int,row[4:7]);successful=[]
 for who,vals in rr.items():
  if not any(x[9]=="true" for x in vals):continue
  release=next((int(x[1]) for x in vals if x[8]=="true" and x[10]=="true"),None)
  if release is None:continue
  d,last=throwing(release,who)
  if last:successful.append((d,last,who,release))
 if not successful:continue
 latest=max(r[1] for r in successful);finish=max(start+warn+active+recover,latest+4)
 if not all(t in B for t in range(start-4,finish+1)):continue
 grabs.append((len(successful),max(r[0] for r in successful),start,finish,successful,warn,active,recover))
assert grabs
n,dist,start,finish,success,warn,active,recover=max(grabs)
who=max(success)[2];emit("kagune-grab","IV / Захват кагуне",who,start-4,start+warn,finish,{"actualThrows":n,"targetIDs":[r[2] for r in success],"throwTravel":[round(r[0],2) for r in success],"warn":warn,"active":active,"recover":recover})
# Ring: must have both real passes, and choose a cast with the most true hit confirmations.
rings=[]
for (kind,start),k in K.items():
 if kind!="RING_WAVES":continue
 row=next(iter(k.values()));warn,active,recover=map(int,row[4:7]);finish=start+warn+active+recover
 if active!=128 or not all(t in B for t in range(start,finish+1)):continue
 packets=[(t,l.rstrip().split("\t")) for t in range(start,finish+1) for l in rows[t] if l.startswith("X\t") and l.rstrip().endswith("guardian_ring_wave")]
 if [int(float(r[8])) for t,r in packets]!=[1,2]:continue
 hits=max(int(r[-1]) for r in k.values())
 hurt={int(a[2]) for t in range(start,finish+1) for l in rows[t] if (a:=l.split("\t"))[0]=="P" and int(a[7])>0}
 rings.append((hits,len(hurt),start,finish,warn,active,recover,packets))
assert rings
hits,nh,start,finish,warn,active,recover,packets=max(rings)
who=int(next(l for l in rows[start] if l.startswith("P\t")).split("\t")[2])
emit("ring-waves","IV / Массовая волна от центра и обратно",who,start,start+warn,finish,{"actualReportedHitCount":hits,"participantsWithHurtTime":nh,"warn":warn,"active":active,"recover":recover,"directionTicks":[r[0] for r in packets]})
(dst/"trace-evidence.json").write_text(json.dumps(report,indent=2),encoding="utf8");print(json.dumps(report,indent=2))
