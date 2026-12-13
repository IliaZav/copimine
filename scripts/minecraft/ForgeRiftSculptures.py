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

    def save(self,name,atlas="rift_lapidary"):
        key="copimineclient:item/"+name
        for file,obj in [(ROOT/"items"/(name+".json"),{"model":{"type":"minecraft:model","model":key}}),
                         (ROOT/"models/item"/(name+".json"),{"textures":{"stone":"copimineclient:item/"+atlas,
                          "particle":"#stone"},"elements":self.parts})]:
            file.write_bytes((json.dumps(obj,separators=(",",":"))+"\n").encode())


def mineral(name, colors):
    # Eight vertical strips. Cut veins shift across the four interpolated frames.
    data=bytearray()
    for f in range(4):
        for y in range(64):
            data.append(0)
            for x in range(64):
                i,u=divmod(x,8)
                edge=min(u,7-u)
                n=((y*93+x*257)^(x*y*87))%19-9
                vein=(y+u*3+(y//7)*5)%23
                v=n+(-22 if not edge else 10 if edge==1 else 0)
                if i<4:
                    v+=25 if vein<2 else -12 if vein==2 else 0
                else:
                    v+=round(32*math.sin(math.pi*f/2+y*.19+i)+edge*8)
                data.extend(max(0,min(255,t+v)) for t in colors[i])
                data.append(255)
    path=ROOT/"textures/item"/(name+".png")
    path.write_bytes(b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",64,256,8,6,0,0,0))
                     +chunk(b"IDAT",zlib.compress(data,9))+chunk(b"IEND",b""))
    path.with_suffix(".png.mcmeta").write_bytes(b'{"animation":{"frametime":6,"interpolate":true}}\n')


def relics():
    mineral("rift_regalia",[(19,18,37),(49,43,79),(111,86,138),(193,137,68),
                            (121,61,198),(67,214,234),(240,168,53),(217,249,250)])
    for charged in (False,True):
        shell=Sculpture()
        shell.block(8,8,8,16,16,16,0)
        for side in (-1,1):
            for corner in (-1,1):
                shell.block(8+side*7.26,8,8+corner*7.26,1.94,16.54,1.94,3)
            for axis in (0,1,2):
                def face(u,v,depth,w,h,l,m):
                    a=[8+u,8+v,8+side*depth]
                    b=[w,h,l]
                    shell.block(*(a[axis:]+a[:axis]),*(b[axis:]+b[:axis]),m)
                for k in (-1,1):
                    face(0,k*6.67,8.06,12.4,.74,.34,3)
                    face(k*6.67,0,8.06,.74,12.4,.34,3)
                    face(0,k*4.97,8.12,.66,2.7,.34,5 if charged else 4)
                for t in range(-3,4):
                    width=2*(4-abs(t))
                    face(0,t,8.22,width,1,.46,3)
                    face(0,t,8.49,width-.94,1,.26,5 if charged else 4)
                face(0,0,8.67,1.48,4,.27,7 if charged else 0)
        shell.save("end_event_core"+("_charged" if charged else ""),"rift_regalia")
    for state,suffix in enumerate(("", "_occupied", "_charging", "_complete")):
        pad=Sculpture()
        glow=4+state
        pad.block(8,8.16,8,10,.32,10,0)
        for i in range(16):
            a=math.pi*i/8
            x,z=math.sin(a),math.cos(a)
            rot=((i+2)%4-2)*22.5
            w,h=(2.84,1.15) if (i+2)//4%2==0 else (1.15,2.84)
            pad.block(8+6.6*x,8.25,8+6.6*z,w,.5,h,3 if i%4==0 else 1,rot,"y")
            pad.block(8+6.6*x,8.55,8+6.6*z,w*.79,.12,h*.79,glow,rot,"y")
            if i%2==0:
                pad.block(8+4*x,8.43,8+4*z,.85,.25,.85,glow if i%4==0 else 3,45,"y")
        pad.block(8,8.45,8,4,.3,4,3,45,"y")
        pad.block(8,8.64,8,3,.18,3,glow,45,"y")
        pad.block(8,8.8,8,1,.2,1,7 if state else 0,45,"y")
        pad.save("end_event_pad"+suffix,"rift_regalia")


def portal():
    mineral("rift_maw",[(12,6,22),(36,17,50),(74,33,78),(152,101,80),
                        (151,24,57),(120,16,95),(231,37,77),(255,167,92)])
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
    for s in (-1,1):
        for n in range(4):
            frame.block(8+s*(10+n*1.15),18+n*3.1,8,4.4-.92*n,4,4.6-.9*n,
                        3 if n==3 else 0,-s*22.5)
        for k in range(-3,4):
            a=k*.265
            r=10.05
            tooth=2.3+(k%2)*1.25
            frame.block(8+r*math.sin(a),8+s*r*math.cos(a),8,1.35,tooth,3.8,3,
                        -s*k*15 if abs(k)==3 else -s*k*22.5)
        for i in range(-3,4):
            iris.block(8+i*1.25,8+s*(2.5-.46*abs(i)),8,1.3,.73,1.92,6)
    iris.block(8,8,8,3.45,3.45,2.2,7,45)
    iris.block(8,8,8,1.02,4.15,2.5,0)
    for part,key in [(frame,"rift_gate"),(iris,"portal_inner"),(sparks,"portal_shard")]:
        part.save("end_event_"+key,"rift_maw")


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
    relics()
    portal()
    for damage in range(3):
        obelisk(damage)
    bolt()
