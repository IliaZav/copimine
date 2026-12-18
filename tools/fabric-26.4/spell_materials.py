"""Deterministic grayscale UV materials for the native spell mesh; not frame sprites."""
import math
import struct
import zlib

SIZE=64

def _chunk(code,raw):
    return struct.pack('>I',len(raw))+code+raw+struct.pack('>I',zlib.crc32(code+raw)&0xffffffff)

def pixel(x,y):
    medium=y//16
    v=max(1,min(14,y%16))
    noise=((x*29+v*47+(x*v)*13)^((x+v)*19))&15
    if medium==0:  # emissive current, with a bright filament separated from the envelope
        wave=math.sin((x%32)*math.tau/32+v*.49)
        ink=int(225+13*wave+noise)
        alpha=int(205+38*wave+noise*.7)
    elif medium==1:  # tightly packed chisel marks on the mortar/iron shell
        seam=((x+(v//4%2)*8)%16 in (0,1)) or v in (4,10)
        ink=136+noise*5-(34 if seam else 0)
        alpha=255
    elif medium==2:  # crystal facets and thin polished veins, no solid drawn shape
        facet=((x+2*v)//9+(v//5))%4
        vein=(x-2*v)%19 in (0,1)
        ink=(246 if vein else 165+facet*18)+noise//4
        alpha=243 if vein else 236+facet*4
    else:  # furnace and artillery dust: soft alpha plus a restrained dither in the material
        filament=abs(math.sin(x*math.tau/32+v*.31))
        ink=175+int(48*filament)+noise
        alpha=124+int(91*filament)+noise
    ink=max(0,min(255,ink));alpha=max(0,min(255,alpha))
    return (ink,ink,ink,alpha)

def atlas():
    raw=b''.join(b'\0'+bytes(component for x in range(SIZE) for component in pixel(x,y)) for y in range(SIZE))
    header=struct.pack('>IIBBBBB',SIZE,SIZE,8,6,0,0,0)
    return b'\x89PNG\r\n\x1a\n'+_chunk(b'IHDR',header)+_chunk(b'IDAT',zlib.compress(raw,9))+_chunk(b'IEND',b'')


def siege_atlas():
    """Four chiseled material tiles for the siege-only mesh, with guarded rows."""
    def siege_pixel(x,y):
        row,v=divmod(y,16)
        v=max(1,min(14,v))
        grit=((x*43+v*91+(x^v)*121)^((x+1)*(v+3)))&15
        if row==0: # hot rolled seam: one inset thin edge per lobe, then a short falloff
            band=(x+v//3)%12
            value=226 if band in (0,1,2) else 162 if band in (3,4,11) else 103
            return min(255,value+grit),min(255,value+grit),min(255,value+grit),232
        if row==1: # carbon steel, hammered in alternating staggered courses
            seam=(v in (3,11)) or (x+(v//5%2)*7)%15 in (0,1)
            value=(79 if seam else 158)+grit*4
            return value,value,value,255
        if row==2: # notched metal stamped along the edges; the markings live on true faces
            notch=((x-2*v)//4)%7
            value=(222 if notch in (0,1) else 141)+grit*2
            return value,value,value,250
        value=143+grit*5
        return value,value,value,96+grit*9
    raw=b''.join(b'\0'+bytes(component for x in range(SIZE) for component in siege_pixel(x,y)) for y in range(SIZE))
    header=struct.pack('>IIBBBBB',SIZE,SIZE,8,6,0,0,0)
    return b'\x89PNG\r\n\x1a\n'+_chunk(b'IHDR',header)+_chunk(b'IDAT',zlib.compress(raw,9))+_chunk(b'IEND',b'')
