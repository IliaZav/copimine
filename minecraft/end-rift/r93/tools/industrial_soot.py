"""Original 16×16, irregular dry soot decal. No copied vanilla assets."""
from pathlib import Path
from PIL import Image
import math,random
r=random.Random(24311);im=Image.new("RGBA",(16,16));lobes=[(.26,.64,.26),(.64,.39,.29),(.52,.61,.25),(.42,.27,.15),(.72,.72,.15)]
for y in range(16):
 for x in range(16):
  a,b=(x+.5)/16,(y+.5)/16;f=max(math.exp(-((a-u)**2+(b-v)**2)/(rad*rad)) for u,v,rad in lobes);f=max(0,(f-.18)*1.3+r.uniform(-.16,.16));k=r.choice((47,55,66,79,91));im.putpixel((x,y),(k,k-7,k-9,int(255*min(.92,f))))
p=Path(__file__).resolve().parents[1]/"assets/assets/copimine/textures/brew/industrial_soot.png";p.parent.mkdir(parents=True,exist_ok=True);im.save(p)
