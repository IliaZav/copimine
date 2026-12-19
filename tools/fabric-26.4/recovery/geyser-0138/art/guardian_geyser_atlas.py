"""Generate the eight original 32-pixel cutout/alpha materials for the Guardian geyser mesh."""
from pathlib import Path
from PIL import Image, ImageDraw
import random, math, sys

S=32
canvas=Image.new("RGBA",(S*4,S*2))
N=len(sys.argv)
dest=Path(sys.argv[1]) if N>1 else Path(__file__).resolve().parents[1]/"assets/copimine/textures/effect/guardian_geyser_atlas.png"

rock=[(52,47,45),(66,57,51),(84,72,63),(99,86,75),(118,103,87),(139,117,95)]
warn=[(133,118,102),(169,153,132),(209,190,164),(235,215,181),(255,241,207)]
heat=[(124,92,68),(158,121,88),(204,165,123),(240,202,154),(255,226,181)]
ash=[(93,89,85),(118,108,102),(137,125,115),(168,153,136)]

def ground(mode):
    rng=random.Random(81371+mode*624)
    im=Image.new("RGBA",(S,S))
    px=im.load()
    palette=warn if mode==0 else heat if mode==1 else ash
    for y in range(1,31):
        for x in range(1,31):
            v=rng.random()
            if v<.36:
                q=int(rng.random()**1.8*len(palette))
                px[x,y]=(*palette[min(len(palette)-1,q)],rng.choice((68,100,108,138,178)))
    d=ImageDraw.Draw(im)
    for lane in range(6 if mode!=2 else 4):
        side=lane%4
        a=rng.randrange(4,28); b=rng.randrange(9,24)
        sgn=rng.choice((-1,1))
        p=[(1,a),(3,a+sgn),(6,a+2*sgn),(8,b),(12,b+sgn*2),
           (13,b+sgn*5),(17,b+sgn*4),(20,b+sgn*7)]
        def rotate(x,y):
            y=max(1,min(30,y))
            return [(x,y),(31-y,x),(31-x,31-y),(y,31-x)][side]
        points=[rotate(x,y) for x,y in p]
        for j in range(len(points)-1):
            # Blocked ends and chipped sides, not thin glowing uninterrupted lines.
            c=palette[-1] if mode!=2 and rng.random()<.54 else palette[-2]
            d.line((points[j],points[j+1]),fill=(*c,220 if mode!=2 else 152),width=2 if mode==1 and j>1 else 1)
        if mode==1:
            for j in (2,4,6):
                x,y=points[j]
                d.point((x+1,y),fill=(*palette[-1],210))
                d.point((x,y+1),fill=(*palette[-2],164))
    # Small corner chips and short border stitches identify the whole one-block
    # footprint on minimal graphics, including its unstamped/transparent parts.
    if mode!=2:
        for i in range(2,30):
            if i%7 not in (4,5):
                col=(*palette[-1 if i%6==0 else -2],200 if mode==0 else 238)
                for q in [(i,1),(i,30),(1,i),(30,i)]: px[q[0],q[1]]=col
        for ix,iy in ((2,2),(2,29),(29,2),(29,29)):
            px[ix,iy]=(*palette[-1],240)
    return im

def stone():
    rng=random.Random(77903); im=Image.new("RGBA",(S,S)); px=im.load()
    pillar=[rng.choice((-1,0,0,1,1,2)) for _ in range(S//2+1)]
    for y in range(S):
        for x in range(S):
            grain=pillar[x//2]+int(rng.random()**2.0*3)+(1 if (x+y//7)%9<2 else 0)
            q=max(0,min(len(rock)-1,grain))
            if y%(7+(x//6)%2)==0 and rng.random()<.68:q=max(0,q-2)
            v=rock[q]
            if y<6 and rng.random()>.64:v=heat[rng.choice((0,0,1,2))]
            px[x,y]=(*v,255 if rng.random()>.035 else 0)
    return im

def flame(inner=False):
    im=Image.new("RGBA",(S,S)); px=im.load()
    rng=random.Random(3822+int(inner))
    fl=[(105,60,44),(157,99,68),(209,147,94),(240,191,126),(255,229,167)]
    for y in range(S):
        h=y/(S-1)
        bend=math.sin(y*.28)*2.1+math.cos(y*.11)*2.4
        for x in range(S):
            center=14.5+bend if inner else (x//7)*7+3.0
            d=abs(x-center)/(max(2.8,11-.28*y) if inner else 3.8)
            rough=rng.random()
            score=d*1.35+rough*.36+h*.19
            if (h>.78 and rough<.33) or score>1.16 or rng.random()<.073:continue
            q=int((1-score)*5.5+rough*1.8+(0 if inner else -.54))
            col=fl[max(0,min(len(fl)-1,q))]
            a=int(min(251,(1-score*.72)*252*(1-.5*h)))*(.90 if not inner else 1)
            px[x,y]=(*col,int(a))
    return im

def soot():
    rng=random.Random(18451); im=Image.new("RGBA",(S,S)); px=im.load()
    for y in range(S):
        for x in range(S):
            dx=(x-15.5)/15.5;dy=(y-16)/15.0
            m=1-dx*dx-dy*dy
            if m>rng.random()*.42 and rng.random()>.30:
                px[x,y]=(*rng.choice(ash),int(min(.6,m*.7)*210))
    return im

def edge():
    rng=random.Random(3899); im=Image.new("RGBA",(S,S)); px=im.load()
    pal=warn
    for x in range(S):
        for y in range(S):
            if y<6 or y>25:continue
            alpha=int(208*(1-abs(y-15.5)/11))
            if alpha>0 and (x%13<11 or y%7==0) and rng.random()>.16:
                px[x,y]=(*rng.choice(pal[-3:]),alpha)
    return im

for i,im in enumerate((ground(0),ground(1),stone(),flame(),soot(),edge(),flame(True),ground(2))):
    canvas.paste(im,(i%4*S,i//4*S))
dest.parent.mkdir(parents=True,exist_ok=True)
canvas.save(dest,optimize=True)
print(dest,canvas.size)
