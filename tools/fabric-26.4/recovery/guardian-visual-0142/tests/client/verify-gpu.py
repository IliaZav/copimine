from pathlib import Path
from PIL import Image
import sys
from itertools import groupby

p=Path(sys.argv[1])
def image(prefix):
    (f,)=p.glob(prefix+"*.png")
    with Image.open(f) as i: return i.convert('RGB')
def bar(prefix, color):
    im=image(prefix)
    assert im.size==(854,480),im.size
    color=tuple(bytes.fromhex(color))
    longest,ybest=0,-1
    for y in range(10,110):
        row=[im.getpixel((x,y)) for x in range(20,im.width-20)]
        n=max((len(list(group)) for hit,group in groupby(v==color for v in row) if hit),default=0)
        if n>longest: longest,ybest=n,y
    return longest,ybest

for pre,color in (("01","a38665"),("02","8e739f"),("03","b6864e")):
    px,y=bar(pre,color)
    assert px>100 and 40<=y<=60,(pre,px,y)
n_high,y_high=bar("05","729d90")
n_low,y_low=bar("06","b89b78")
n_both,y_both=bar("07","b89b78")
assert 100<=n_high<=148,(n_high,y_high)
assert 6<=n_low<=20 and y_low==y_high,(n_low,y_low,n_high,y_high)
assert 16<=n_both<=34 and 45<=y_both-y_high<=47,(n_both,y_both,y_high)
for pre in ("08","09","10"):
    assert bar(pre,"729d90")[0]<=1 and bar(pre,"b89b78")[0]<=1,pre
print(f"GUARDIAN_HUD_GPU_PIXEL_PASS high={n_high}px low={n_low}px vanillaOffset={y_both-y_high}px dead=hidden spectator=hidden waveVII=untouched")
