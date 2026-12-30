from pathlib import Path
import sys,collections,base64
source,out=map(Path,sys.argv[1:]);out.mkdir(exist_ok=True);rows=collections.defaultdict(list);actors={};tracks={};zone=None
for l in source.open(encoding='utf8'):
 a=l.split()
 if not a:continue
 if a[0]=='A' and zone is None:zone=a[2:6]
 if a[0]=='B':actors[int(a[1])]=(int(a[-1]),int(a[8]))
 t=int(a[1]);rows[t].append(l)
 if a[0]=='Q':tracks.setdefault(int(a[2]),[]).append((t,int(a[15])))
groups=collections.defaultdict(list)
for id,vs in tracks.items():
 t,cast=vs[0]
 if cast not in (3,17) or t not in actors:continue
 groups[actors[t][0],cast,t].append((id,vs[-1][0]))
for phase,cast,label in [(0,3,'I-fan'),(1,3,'II-fan'),(1,17,'II-chest')]:
 opts=[]
 for (p,c,t),shots in groups.items():
  if p!=phase or c!=cast:continue
  start=t
  while actors.get(start-1)==(p,c):start-=1
  last=max(u[1] for u in shots)
  if start==t or any(i not in actors for i in range(start,last+2)):continue
  opts.append((len(shots),min(last-t,40),start,t,last,shots))
 if not opts:raise ValueError(label)
 n,_,a,launch,b,shots=max(opts);b+=1;valid={i for i,t in shots}
 with (out/(label+'.tsv')).open('x',encoding='utf8') as fp:
  title=('I','II')[phase]+' / '+('Веер снарядов' if cast==3 else 'Выстрел из груди');print('ZONE',*zone,phase,base64.b64encode(title.encode()).decode(),sep='\t',file=fp);print('META',-1,a,launch,b,sep='\t',file=fp)
  for t in range(a,b+1):fp.writelines(l for l in rows[t] if not l.startswith(('A\t','GY\t','GC\t','PR\t')) and (not l.startswith('Q\t') or int(l.split('\t',3)[2]) in valid))
 print(label,n,'shots',a,launch,b)
