from pathlib import Path
import collections,base64,sys
src,dst=map(Path,sys.argv[1:]);rs=collections.defaultdict(list);hs=collections.defaultdict(dict);zone=None
for line in src.open(encoding="utf8"):
 a=line.rstrip().split('\t')
 if len(a)<3:continue
 k,t=a[0],int(a[1]);rs[t].append(line)
 if k=='H':hs[int(a[3])][t]=a
 if k=='A' and zone is None:zone=a[2:6]
for start,rr in hs.items():
 release=start+70
 if start not in rr or release not in rr or not any(a[7]=='true' for a in rr.values()) or not any(l.startswith('X\t') and l.rstrip().endswith('guardian_seal_throw') for t in (release-1,release,release+1) for l in rs[t]):continue
 pid=rr[start][2];a,b=start,start+100
 if not all(t in rs for t in range(a,b+1)):continue
 pos={t:next(q for q in (u.split() for u in rs[t]) if q[0]=='P' and q[2]==pid) for t in range(a,b+1)}
 hold=[t for t,q in rr.items() if q[7]=='true']
 print('id',pid,'hold',min(hold),max(hold),'height gain',max(float(pos[t][4]) for t in hold)-float(pos[start][4]),'release',release)
 with dst.open('x',encoding='utf8') as f:
  print('ZONE',*zone,3,base64.b64encode('IV / Ближний захват рукой'.encode()).decode(),sep='\t',file=f)
  print('META',pid,a,release,b,sep='\t',file=f)
  for t in range(a,b+1):f.writelines(l for l in rs[t] if not l.startswith('A\t'))
 break
else:raise SystemExit('no real contact plus throw')
