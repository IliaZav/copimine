from pathlib import Path
import sys,collections,base64
src,dir=map(Path,sys.argv[1:]);dir.mkdir(exist_ok=True);windows={};types={};spot=None
for l in src.open(encoding='utf8'):
 a=l.split()
 if not a:continue
 if a[0]=='A' and spot is None:spot=a[2:6]
 if a[0]=='PR':
  if 'beam' not in windows:windows['beam']=[int(a[1]),int(a[1])]
  if int(a[1])-windows['beam'][1]<=3:windows['beam'][1]=int(a[1])
 if a[0]=='GY':
  kind=int(a[4]);id=int(a[3]);tag=['geyser','line','super'][kind]
  if kind not in types:types[kind]=id;windows[tag]=[int(a[1]),int(a[1])]
  if types[kind]==id:windows[tag][1]=int(a[1])
names={'beam':'I / Большой луч и открытое сердце','geyser':'II / Гейзеры под игроками','line':'II / Линия гейзеров','super':'II / Большой гейзер'}
fx={k:(dir/(k+'.tsv')).open('x',encoding='utf8') for k in windows}
for k,(a,b) in windows.items():
 print('ZONE',*spot,0 if k=='beam' else 1,base64.b64encode(names[k].encode()).decode(),sep='\t',file=fx[k]);print('META',-1,a,a,b+1,sep='\t',file=fx[k])
for l in src.open(encoding='utf8'):
 a=l.split('\t',2)
 if len(a)<3 or a[0]=='A':continue
 t=int(a[1])
 for k,(lo,hi) in windows.items():
  if lo<=t<=hi+1:fx[k].write(l)
for f in fx.values():f.close()
print(windows)
