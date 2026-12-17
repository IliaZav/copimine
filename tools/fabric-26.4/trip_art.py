"""Procedural trip skins. Generated once during packaging."""
import colorsys, struct, zlib
from gate_assets import chunk

def skin(name, size=64):
    data=bytearray()
    for y in range(size):
        data.append(0)
        for x in range(size):
            u=x/(size-1);v=y/(size-1)
            if name=='rainbow':
                r,g,b=colorsys.hsv_to_rgb((u*.72+v*.28)%1.0,.72,.95)
            elif name=='soul':
                pulse=.62+.38*abs(__import__('math').sin((x*1.7+y*2.3)*.13))
                r,g,b=(.16*pulse,.92*pulse,1.0*pulse)
            elif name=='void':
                star=(x*37+y*53+x*y*11)%97
                base=.08+.20*v
                r,g,b=(base+.22,.04+base*.5,base+.46)
                if star<3:r,g,b=(.92,.88,1.0)
            else: # ash
                grain=(x*43+y*61+x*y*7)%29
                base=.24+grain/80+.25*v
                r,g,b=(base+.25,base*.48,base*.24)
            data.extend((int(max(0,min(1,r))*255),int(max(0,min(1,g))*255),
                         int(max(0,min(1,b))*255),255))
    return (bytes.fromhex('89504e470d0a1a0a')
            +chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))
            +chunk(b'IDAT',zlib.compress(data,9))+chunk(b'IEND',b''))