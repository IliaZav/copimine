"""Select full native clips, not reenacted guesses. One entry per existing ability and observed full cast."""
import sys,collections,base64,itertools
from pathlib import Path
src,dst=map(Path,sys.argv[1:]);dst.mkdir(exist_ok=True,parents=True)
frames=collections.defaultdict(list);actors={};zone=None
for line in src.open(encoding="utf8"):
 a=line.rstrip().split('\t')
 if len(a)<3:continue
 k,t=a[0],int(a[1]);frames[t].append(line)
 if k=='B':actors[t]=a
 if k=='A' and zone is None:zone=a[2:6]
catalog={8:('swipe','Удар рукой'),9:('cleave','Размашистый удар'),10:('crush','Тяжёлый удар сверху'),11:('shove','Отталкивание'),2:('slam','Удар по земле'),3:('fan','Веер снарядов')}
wins=collections.defaultdict(list)
for key,grp in itertools.groupby(sorted(actors),lambda t:(int(actors[t][-1]),int(actors[t][8]))):
 p,c=key;ts=list(grp)
 if p not in (0,1) or c not in catalog or (p==1 and c==2) or ts[-1]-ts[0]+1!=len(ts):continue
 start,end=ts[0],ts[-1];xs=[l for t in range(start-1,end+1) for l in frames[t] if l.startswith('X\t')]
 if end-start+3<int(actors[start][9]) or not xs:continue
 hits=sum(1 for l in xs if 'contact' in l or 'guardian_hit' in l or 'slam' in l or 'guardian_fan_ray' in l)
 wins[key].append((hits,len(xs),start,end))
for (p,c),opts in sorted(wins.items()):
 _,_,start,end=max(opts);k,label=catalog[c];a=actors[start];b=tuple(map(float,a[3:6]));peers=[l.split() for l in frames[start] if l.startswith('P\t')];nearest=min(peers,key=lambda q:sum((float(v)-x)**2 for v,x in zip(q[3:6],b)))
 title=base64.b64encode((('I','II')[p]+' / '+label).encode()).decode();name=('I','II')[p]+'-'+k
 with (dst/(name+'.tsv')).open('w',encoding='utf8') as out:
  print('ZONE',*zone,p,title,sep='\t',file=out);print('META',nearest[2],start,start+(end-start)//2,end,sep='\t',file=out)
  for t in range(start,end+1):out.writelines(l for l in frames[t] if not l.startswith('A\t'))
 print(name,start,end)
