"""Original pixel materials. Rendered once during packaging, no runtime image generation."""
import math, struct, zlib
from gate_assets import chunk

def material(name, size=128):
    seal = name.startswith('seal')
    charged = name.endswith('lit')
    glow = (106,252,238) if charged else (201,151,255)
    data = bytearray()
    for y in range(size):
        data.append(0)
        for x in range(size):
            u,v = (x+.5)/size*2-1,(y+.5)/size*2-1
            r = math.hypot(u,v)
            angle = math.atan2(v,u)
            cell = (angle*12/math.pi+1)%2-1
            speck = ((x*103 ^ y*71 ^ x*y*17)%19)-9
            if seal:
                # Chiselled rim, 12 keystones, a broken iris and a four point star.
                blade = abs(u)+abs(v)
                star = math.sqrt(abs(u))+math.sqrt(abs(v))
                rim = .81<r<.97 and abs(cell)<.93
                light = (.941<r<.958 or .797<r<.812 or .35<r<.377
                         or abs(blade-.55)<.022 or abs(star-.84)<.046
                         or rim and abs(abs(cell)*.099+.83-r)<.019)
                if light: rgba=(*glow,252)
                elif rim: rgba=(71+speck,50+speck,110+speck,245)
                elif r<.78: rgba=(22,13,44,125 if star>.85 else 222)
                else: rgba=(0,0,0,0)
            else:
                facet = abs(u)*.86+abs(v)*.65
                cut = abs((facet*4)%1-.5)
                beam = max(0,1-abs(u)*6)**2
                k = max(.04,min(1,.17+.18*(u<0)+.18*(v<0)+.42*beam+
                        .4*max(0,1-r)+(.38 if cut<.036 else 0)+speck/320))
                rgba=(*(int(c*k) for c in glow),255)
            data.extend(rgba)
    return (b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))
            +chunk(b'IDAT',zlib.compress(data,9))+chunk(b'IEND',b''))
