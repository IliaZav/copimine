from pathlib import Path
import collections,base64,sys
src,dst=map(Path,sys.argv[1:]);dst.mkdir(exist_ok=True)
ranges={};zone=None
for l in src.open(encoding='utf8'):
 a=l.rstrip('\n').split('\t')
 if a[0]=='A' and zone is None:zone=a[2:6]
 if a[0]=='LG' and int(a[2])==1 and 'KILN' in ranges:ranges['KILN'][1]=max(ranges['KILN'][1],int(a[1]))
 if a[0]=='D' and a[2] in ('KILN','METEORS') and int(a[3])<=2:
  name=a[2];t=int(a[1]);ranges.setdefault(name,[t,t])[1]=t
fps={}
try:
 for k,(a,b) in ranges.items():
  f=(dst/(k+'.tsv')).open('x',encoding='utf8');fps[k]=f;print('ZONE',*zone,2,base64.b64encode(('III / '+{'KILN':'Цепи и разрыв стены','METEORS':'Огненный шар и три метеора'}[k]).encode()).decode(),sep='\t',file=f);print('META',-1,a,a,b+24,sep='\t',file=f)
 # Carry native lava already present when extracting an overlapping second spell.
 live={};started=set()
 for l in src.open(encoding='utf8'):
  q=l.rstrip('\n').split('\t')
  if len(q)<3:continue
  t=int(q[1])
  for k,(a,b) in ranges.items():
   if a<=t<=b+24 and q[0]!='A':
    if k not in started:
     for pos,block in live.items():print('LD',a,*pos,block,sep='\t',file=fps[k])
     started.add(k)
    fps[k].write(l)
  if q[0]=='LD':
   pos=tuple(q[2:5])
   if q[5]=='minecraft:air':live.pop(pos,None)
   else:live[pos]=q[5]
 print(ranges)
finally:
 for f in fps.values():f.close()
