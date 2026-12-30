"""Extract only contiguous observations of an actual native spell on the small arena. Refuse missing evidence."""
import sys,base64,collections
from pathlib import Path
source,output,family=Path(sys.argv[1]),Path(sys.argv[2]),sys.argv[3]
assert not output.exists()
rows=collections.defaultdict(list);starts=[];zone=None; labels=collections.Counter()
with source.open(encoding="utf8") as f:
 for l in f:
  a=l.rstrip('\n').split('\t')
  if len(a)<3:continue
  t=int(a[1]);rows[t].append(l)
  if a[0]=='A' and zone is None:zone=tuple(map(float,a[2:6]))
  if a[0]=='K' and a[2]==family:starts.append((int(a[3]),int(a[4]),int(a[5]),int(a[6])))
  if a[0]=='X':labels[a[-1]]+=1
print('packets',labels.most_common(24))
if family=='RING_WAVES':
 for t,w,d,r in dict.fromkeys(starts):
  if d!=128 or not all(i in rows for i in range(t,t+w+d+1)):continue
  packets=[(k,l.rstrip().split('\t')) for k in range(t,t+w+d+1) for l in rows[k] if l.startswith('X\t') and l.rstrip().endswith('guardian_ring_wave')]
  if [int(float(x[8])) for _,x in packets]!=[1,2]:continue
  break
 else:raise SystemExit('no completed two-direction native ring')
 assert zone and zone[3]==34
 p=next(x for x in rows[t] if x.startswith('P\t')).split('\t')[2]
 label=base64.b64encode('IV / Кольцо: от центра и обратно'.encode()).decode()
 with output.open('x',encoding="utf8") as out:
  print('ZONE',*zone,3,label,sep='\t',file=out)
  print('META',p,t,t+w,t+w+d,sep='\t',file=out)
  for k in range(t,t+w+d+1):
   out.writelines(l for l in rows[k] if not l.startswith('A\t'))
 print('source ring',t,'warn',w,'active',d,'packets',[(k,v[8]) for k,v in packets])
else:raise SystemExit('unknown selection')

