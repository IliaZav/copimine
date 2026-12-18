"""Original 24px inventory glyphs, rasterized from pixel polygons at build time."""
import struct,zlib,math
from gate_assets import chunk

def icon(name):
    px={}
    def point(x,y,c):px[round(x),round(y)]=bytes.fromhex(c+'ff')
    def line(c,*path):
        for (x,y),(a,b) in zip(path,path[1:]):
            n=max(abs(a-x),abs(b-y),1)
            for i in range(n+1):point(x+(a-x)*i/n,y+(b-y)*i/n,c)
    def poly(c,*path):
        line(c,*path,path[0])
        for y in range(24):
            ends=sorted(x+(a-x)*(y-b)/(d-b) for (x,b),(a,d) in zip(path,path[1:]+path[:1]) if min(b,d)<=y<max(b,d))
            for l,r in zip(ends[::2],ends[1::2]):
                for x in range(math.ceil(l),math.floor(r)+1):point(x,y,c)
    def disc(x,y,r,c):
        for i in range(-r,r+1):
            for j in range(-r,r+1):
                if i*i+j*j<=r*r:point(x+i,y+j,c)
    def star(x,y,c):
        line(c,(x-1,y),(x+1,y));line(c,(x,y-1),(x,y+1))
    gold='ffc266';ice='b8f5ff';white='fffbef';edge='190f2c'
    if name=='feta':
        for x,y in [(4,10),(10,13)]:
            poly('8186bf',(x,y),(x+10,y-2),(x+10,y+6),(x+4,y+8),(x,y+6))
            poly('d1d6ef',(x,y),(x+4,y+2),(x+4,y+7),(x,y+5))
            poly(white,(x,y),(x+5,y-4),(x+10,y-2),(x+4,y+2))
            line('9ce4ff',(x+5,y+2),(x+9,y-1))
        star(18,5,ice)
    elif name=='chups':
        line('927499',(5,21),(15,9));line(white,(4,21),(14,9))
        disc(14,9,7,'772460');disc(13,8,6,'ff5182')
        line('ffdaad',(8,10),(8,6),(12,3),(16,4),(18,8),(16,12),(12,12),(10,9),(12,6),(15,7),(14,9))
        star(10,5,white)
    elif name=='girion':
        poly('047259',(3,15),(7,7),(12,3),(17,6),(21,15),(18,20),(6,20))
        disc(11,12,7,'36cc86');disc(11,10,5,'aff967');disc(12,11,3,'238b73')
        line(ice,(6,11),(8,8),(10,7));star(15,9,white);point(12,11,white)
    elif name=='borshevik':
        line('679844',(6,21),(12,12),(12,7))
        for x,y in [(3,6),(9,4),(15,4),(19,7)]:
            line('a8d75c',(12,12),(x,y));disc(x,y,2,'d98d58');star(x,y-1,'fff1c7')
        poly('78cd51',(8,18),(3,16),(2,12),(7,13))
        poly('39a46b',(9,17),(14,13),(20,13),(15,18));line('bcf372',(10,17),(16,15))
    elif name=='sbp':
        poly('a34432',(4,17),(7,10),(10,8),(7,3),(16,3),(14,8),(20,15),(19,19),(5,20))
        disc(11,14,6,'e88a31');disc(11,14,4,gold)
        line('fff399',(7,10),(16,9));line('813840',(10,14),(12,12),(14,14),(12,16),(10,14))
        star(17,5,white)
    elif name=='sos':
        disc(12,10,8,'8f7591');disc(11,9,7,'f1ddc2')
        poly('ebceb0',(7,12),(16,13),(15,19),(8,19));disc(8,10,2,edge);disc(14,10,2,edge)
        star(14,10,'ff595b');line(edge,(11,13),(11,14));line(edge,(10,18),(10,19));line(edge,(13,18),(13,19))
        line(white,(6,6),(9,4),(13,4))
    elif name=='drun':
        for x,y,size,c in [(4,11,7,'814fe7'),(14,9,8,'e970e8'),(8,2,16,'ab70ff')]:
            poly(c,(x,y+3),(x+3,y),(x+6,y+4),(x+4,y+size),(x+1,y+size))
            line('edd3ff',(x+1,y+4),(x+3,y+1),(x+3,y+size-1))
        star(6,5,white)
    elif name=='kola':
        poly('305f93',(7,4),(15,4),(15,9),(18,12),(17,20),(6,20),(5,12),(8,9))
        poly('90333e',(7,12),(16,12),(16,19),(7,19));poly('eb4054',(6,13),(17,11),(17,16),(6,18))
        line(white,(8,16),(13,13),(15,13));line(ice,(8,11),(10,8),(10,5))
        line(gold,(7,3),(15,3));line('ffd79b',(7,4),(15,4))
    elif name=='ashveil':
        for i in range(3):
            x=4+i*4
            poly(['553b62','915671','b76551'][i],(x,20),(x+2,15),(x,11),(x+5,4),(x+3,10),(x+7,15),(x+4,20))
            line('ff9d4c',(x+1,19),(x+4,16),(x+2,12))
        star(6,6,gold);star(18,8,'ff785a')
    elif name=='soulfire':
        poly('0f91cd',(4,17),(3,8),(7,11),(12,2),(14,10),(19,6),(20,15),(15,21),(8,21))
        poly('25f4d9',(6,16),(10,8),(11,14),(17,10),(16,17),(12,20))
        poly(white,(9,17),(13,12),(14,17),(12,19))
    elif name=='voidtear':
        poly('823eee',(4,14),(12,2),(19,13),(18,18),(13,21),(7,19))
        disc(11,14,6,'381267');disc(12,14,4,edge)
        line('ecadff',(6,14),(8,10),(11,6));star(12,14,'f771ff');star(18,6,ice)
    else:
        disc(11,14,8,'514082');disc(11,14,6,'b0e435')
        poly('edf989',(6,12),(9,8),(15,9),(17,12))
        disc(12,13,4,'5e285f');disc(12,13,3,'ed70c5');line(edge,(12,11),(12,15))
        disc(7,5,2,'a3da42');point(7,4,white);disc(16,3,1,'eb86f7');star(18,9,white)
        line('b6fb3b',(6,14),(6,19),(8,21))
    for x,y in list(px):
        for dx,dy in [(1,0),(-1,0),(0,1),(0,-1)]:px.setdefault((x+dx,y+dy),bytes.fromhex(edge+'ff'))
    raw=b''.join(b'\0'+b''.join(px.get((x,y),bytes(4)) for x in range(24)) for y in range(24))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',24,24,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b'')
