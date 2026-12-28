"""Generate original dirt sprites; no copied game textures are read or shipped."""
from pathlib import Path
from PIL import Image
import math,random,sys
out=Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
rng=random.Random(4798); spots=[(rng.randrange(64),rng.randrange(64),rng.uniform(1.3,4.0),rng.uniform(2.6,6),rng.uniform(.5,1.3)) for _ in range(108)]
field=[]
for y in range(64):
 for x in range(64):
  n=max(k*math.exp(-((x-a)/w)**2-((y-b)/h)**2) for a,b,w,h,k in spots)+rng.uniform(-.16,.16)
  field.append((n,x,y,rng.randrange(18)))
rank=sorted(field,reverse=True)
for stage,amount in enumerate((.036,.075,.126,.184,.259,.346,.43),1):
 im=Image.new('RGBA',(64,64));p=im.load()
 for n,x,y,t in rank[:int(len(rank)*amount)]:
  heat=9 if n>.9 else 0
  p[x,y]=(37+t+heat,31+t,30+t//2,255)
 im.save(out/f'soot_{stage}.png',compress_level=9)
