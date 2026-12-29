"""Original 16px-per-block pixel motifs; regenerated deterministically, no AI/external artwork."""
from pathlib import Path
from PIL import Image,ImageDraw
import random
out=Path(__file__).parent/'assets/copimineclient/textures/entity'
out.mkdir(parents=True,exist_ok=True)
for active in (False,True):
    im=Image.new('RGBA',(48,48),(0,0,0,0));d=ImageDraw.Draw(im)
    dark=(39,24,49,220) if not active else (53,26,79,240)
    edge=(98,73,114,234) if not active else (162,102,218,250)
    top=(136,106,155,240) if not active else (219,174,255,255)
    # Geometric carved diamond, broken corners, and four inward-pointing glyphs.
    motif=[[(23,4),(30,11),(37,18),(43,23),(37,29),(30,36),(23,43),(16,36),(10,30),(4,23),(10,17),(17,10),(23,4)],
           [(23,13),(33,23),(23,33),(13,23),(23,13)],
           [(23,19),(27,23),(23,27),(19,23),(23,19)]]
    for i,coords in enumerate(motif):
        d.line([(x,y+1) for x,y in coords],fill=dark,width=3)
        d.line(coords,fill=edge,width=2 if i==0 else 1)
    for x,y,dx,dy in [(23,7,0,1),(39,23,-1,0),(23,39,0,-1),(7,23,1,0)]:
        d.line([(x,y),(x+dx*4,y+dy*4)],fill=top,width=1)
    for x,y in [(8,8),(39,8),(8,39),(39,39)]:
        d.rectangle((x,y,x+2,y+2),fill=edge);d.point((x,y),fill=top)
    d.rectangle((22,22,24,24),fill=top)
    im.save(out/('floor_rune_lit.png' if active else 'floor_rune.png'))
for charge in range(4):
    rng=random.Random(92113)
    im=Image.new('RGBA',(16,16));d=ImageDraw.Draw(im)
    for y in range(16):
        for x in range(16):
            n=rng.randrange(7)
            d.point((x,y),fill=(43+n*3,27+n*2,53+n*4,255))
    # Small mineral facets; keep the outer rind dark.
    d.polygon([(7,1),(11,4),(13,10),(8,14),(3,11),(3,5)],fill=(72,42,99,255))
    d.polygon([(7,2),(11,5),(10,10),(6,11),(4,6)],fill=(114+charge*12,65+charge*9,155+charge*15,255))
    d.polygon([(7,3),(10,6),(8,9),(5,7)],fill=(151+charge*15,91+charge*15,192+charge*14,255))
    d.line([(7,3),(7,6),(9,8)],fill=(182+charge*14,130+charge*18,220+charge*9,255),width=1)
    d.line([(4,6),(6,11),(9,12)],fill=(40,25,53,255),width=1)
    for i in range(charge):
        d.point((5+i*3,10-i),fill=(218,174,250,255))
    im.save(out/f'rift_core_{charge}.png')
