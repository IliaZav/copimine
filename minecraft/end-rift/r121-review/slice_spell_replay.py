"""Anonymise/crop the test-only numerical trace (no genuine players, strings or inventory fields)."""
import sys,pathlib,collections,json,zipfile,math
from pathlib import Path
src,dest=map(Path,sys.argv[1:3])
count=collections.defaultdict(list);cs=collections.defaultdict(lambda:collections.defaultdict(list)); poses={}
with src.open(encoding='utf8') as f:
 for l in f:
  a=l.rstrip('\r\n').split('\t')
  if len(a)<3:continue
  t=int(a[1]);count[t].append(a)
  if a[0]=='C' and a[3]=='GRAB_THROW':cs[int(a[4])][int(a[2])].append(a)
  if a[0]=='P':poses[t,int(a[2])]=list(map(float,a[3:12]))
best=None
for start,grp in cs.items():
 for pid,rr in grp.items():
  win=[int(a[1]) for a in rr if a[10]=='true' and a[8]=='true']
  if not win:continue
  hit=win[0];p=poses.get((hit,pid))
  if not p:continue
  speed=math.hypot(p[5],p[7]);d=0
  for t in range(hit,min(hit+18,max(count))):
   q=poses.get((t+1,pid));r=poses.get((t,pid))
   if not q or not r or math.dist(q[:3],r[:3])>5:break
   d=max(d,math.dist(p[:3],q[:3]))
  score=(d,speed,len(rr));key=(score,start,pid,hit)
  if not best or score>best[0]:best=key
if not best:raise SystemExit('no actual successful throw captured')
_,start,pid,hit=best
dest.mkdir(parents=True,exist_ok=True)
end=hit+1
for t in range(hit+1,min(hit+25,max(count))):
 q=poses.get((t,pid));r=poses.get((t-1,pid))
 if not r or not q or math.dist(q[:3],r[:3])>5:break
 if t>hit+4 and q[1]<r[1] and q[1]<72.05: end=t;break
 end=t
begin=start-5
data=dest/'selected-grab.tsv'
with data.open('w',encoding='utf8') as f:
 print('META',pid,begin,hit,end,sep='\t',file=f)
 for t in range(begin,end+1):
  for row in count[t]:print(*row,sep='\t',file=f)
print('target, beginning, throw, end:',pid,begin,hit,end,'physical displacement',round(best[0][0],3),'velocity',poses[hit,pid][5:8])
print('visual particles',collections.Counter(a[2] for t in range(begin,end+1) for a in count[t] if a[0]=='V'))

