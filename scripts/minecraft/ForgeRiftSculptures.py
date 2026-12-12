"""Generate original End Rift geometry and a four-frame luminous basalt atlas."""
from pathlib import Path
import math
import json
import struct
import zlib

ROOT = Path(__file__).resolve().parents[2]/"tools/minecraft-26.3/client/src/main/resources/assets/copimineclient"


def chunk(tag, data):
    return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data))


def atlas():
    colors = [(33,26,54),(61,48,85),(105,83,130),(166,115,76),
              (244,183,105),(139,56,223),(78,219,247),(252,222,255)]
    data=bytearray()
    for frame in range(4):
        for y in range(64):
            data.append(0)
            for x in range(64):
                i=x//8
                n=((x*131+y*317+x*y*17)^((x+y*11)*73))%15-7
                light = n + (13 if x%8==1 or y%16==1 else -14 if x%8 in (0,7) or y%16==0 else 0)
                if i>=4:
                    light += round(29*math.sin(y*.34+frame*math.pi/2)) + (25 if x%8 in (3,4) else 0)
                data.extend([max(0,min(255,c+light)) for c in colors[i]])
                data.append(255)
    png=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",64,256,8,6,0,0,0))
    path=ROOT/"textures/item/rift_lapidary.png"
    path.write_bytes(png+chunk(b"IDAT",zlib.compress(data,9))+chunk(b"IEND",b""))
    path.with_suffix(".png.mcmeta").write_bytes(b'{"animation":{"frametime":4,"interpolate":true}}\n')


class Sculpture:
    def __init__(self):
        self.parts=[]

    def block(self,x,y,z,w,h,d,material,angle=0,axis="z",pivot=None):
        center=[x,y,z]
        size=[w,h,d]
        a=[round(t-s/2,4) for t,s in zip(center,size)]
        b=[round(t+s/2,4) for t,s in zip(center,size)]
        assert min(a)>=-16 and max(b)<=32
        u=material*2
        face={"texture":"#stone","uv":[u+.04,.05,u+1.96,15.95]}
        part={"from":a,"to":b,"faces":{s:face for s in ("down","up","north","south","west","east")}}
        if angle:
            part["rotation"]={"axis":axis,"angle":angle,"origin":pivot or center}
        if material>=5:
            part.update(shade=False,light_emission=15)
        self.parts.append(part)

    def save(self,name):
        key="copimineclient:item/"+name
        for file,obj in [(ROOT/"items"/(name+".json"),{"model":{"type":"minecraft:model","model":key}}),
                         (ROOT/"models/item"/(name+".json"),{"textures":{"stone":"copimineclient:item/rift_lapidary",
                          "particle":"#stone"},"elements":self.parts})]:
            file.write_bytes((json.dumps(obj,separators=(",",":"))+"\n").encode())


def portal():
    frame,iris,sparks=Sculpture(),Sculpture(),Sculpture()
    for sign in (-1,1):
        for layer in range(3):
            frame.block(8+sign*11.8,-6.8+layer*1.35,8,7-layer,1.35,8-layer,layer)
        frame.block(8+sign*12,2,8,3.8,11,4.6,0)
        frame.block(8+sign*12,2,8,.95,10,4.95,6)
        for j in range(5):
            frame.block(8+sign*15,4+j*3,8,1.5,4,2.4,3 if j%2 else 1,sign*22.5)
    for k in range(16):
        a=k*math.pi/8
        rot=((k+2)%4-2)*22.5
        w,h=(5,2.7) if (k+2)//4%2==0 else (2.7,5)
        for r,depth,m in [(12,4,1 if k%2 else 2),(12,4.4,4),(10.2,2,6)]:
            x,y=8-r*math.sin(a),8+r*math.cos(a)
            scale=.36 if m==4 else .61 if m==6 else 1
            frame.block(x,y,8,w*scale,h*scale,depth,m,rot)
        if k%2==0:
            sparks.block(8-9*math.sin(a),8+9*math.cos(a),8,1.65,1.65,1.65,7,45)
    for i in range(-7,8):
        height=2*math.sqrt(68-i*i)
        iris.block(8+i,8,8,1.02,height,1.06,5 if abs(i)>5 else 0)
    for i in range(8):
        a=i*math.pi/4
        iris.block(8+5*math.cos(a),8+5*math.sin(a),8,1,1,1.6,6,45)
    iris.block(8,8,8,4,4,2.4,5,45)
    iris.block(8,8,8,2,2,2.8,7,45)
    frame.save("end_event_rift_gate")
    iris.save("end_event_portal_inner")
    sparks.save("end_event_portal_shard")


def obelisk(stage):
    tower=Sculpture()
    for i,(y,w,h,m) in enumerate([(0.55,15,1.1,0),(1.3,13,.4,3),(1.9,11,.8,1),
                                  (5.9,6.6,7.2,0),(9.7,8,.55,2),(10.12,7,.28,4)]):
        tower.block(8,y,8,w,h,w,m)
    for a in (-1,1):
        for b in (-1,1):
            weak=(a==1 and stage>0) or (b==1 and stage==2)
            for n in range(5 if not weak else 3):
                r=4.65-n*.25
                tower.block(8+a*r,2.95+n*1.46,8+b*r,2,1.4,2,2 if n%2 else 1)
            tower.block(8+a*4.8,10.4 if not weak else 6.9,8+b*4.8,1,3.5 if not weak else 1.5,1,4,22.5*a)
        for i in range(4):
            for x,z in [(a*3.4,0),(0,a*3.4)]:
                tower.block(8+x,3.25+i*1.65,8+z,1,1.12,1,6 if stage==0 else 5,45,"x" if z==0 else "z")
    for k in range(4):
        s=4.55-k*.92
        tower.block(8,10.94+1.27*k,8,s,1.27,s,5 if stage<2 else 4,45,"y")
    tower.block(8,12.25,8,1.25,7.44,1.25,7)
    for j in range(stage*5):
        tower.block(8+(-1)**j*.6,2.6+j*.72,8,2.1,.24,7.03,4,(-1)**j*22.5)
    tower.save("end_event_rift_obelisk_"+["full","damaged","critical"][stage])


def bolt():
    b=Sculpture()
    for axis in ("x","y","z"):
        b.block(8,8,8,8,8,8,5,45,axis)
    for i in range(3):
        size=[3,3,3]
        size[i]=15
        b.block(8,8,8,*size,6)
    b.block(8,8,8,7,7,7,7)
    b.save("end_event_rift_fireball")


if __name__=="__main__":
    atlas()
    portal()
    for damage in range(3):
        obelisk(damage)
    bolt()
