#!/usr/bin/env python3
"""Authored 64 px slate/fibre palette, no external art."""
import struct,zlib,sys
from pathlib import Path
w=h=64
body=bytearray()
for y in range(h):
    body.append(0)
    for x in range(w):
        meridian=x%8
        segment=(y*6)//64
        warp=(segment%2)*2
        ridge=(y+warp)%10
        inner=meridian in (3,4)
        stone=((x*43+y*19+(x*y)*13)^(y<<3))%13-6
        if ridge in (0,1): base=(47,39,47) if ridge==0 else (86,69,82)
        elif meridian in (0,7): base=(72,53,70)
        elif inner and ridge in (2,3): base=(138,117,129)
        elif inner: base=(107,90,105)
        else: base=(93,72,91)
        if (x+y*3)%41==0 and ridge>2: base=(122,99,110)
        body.extend(tuple(max(0,min(255,c+stone)) for c in base))
def chunk(t,b):
    return struct.pack('>I',len(b))+t+b+struct.pack('>I',zlib.crc32(t+b))
png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(body,9))+chunk(b'IEND',b'')
Path(sys.argv[1]).write_bytes(png)
