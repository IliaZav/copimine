"""Offline Fabric asset evidence; does not launch a Minecraft client."""
import argparse
import hashlib
import io
import json
import math
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageDraw, ImageFont

JAVA = '''
package me.copimine.client;
import me.copimine.fabric.event.GuardianDirector.Skill;
class PreviewMesh {
  public static void main(String[] args) {
    var g=ChameleonGuardianGeometry.load();
    int[][] states={{0,0,120,7},{Skill.SWIPE.id,9,Skill.SWIPE.ticks,9},
      {Skill.SLAM.id,Skill.SLAM.impact,Skill.SLAM.ticks,Skill.SLAM.impact},
      {16,38,400,38}};
    for(var s:states){
      System.out.println("pose "+s[0]);
      var pose=s[0]==16 ? UserEndBossAnimationPlayer.sample("DYING",s[1]) :
          GuardianMotion.sample(s[0],s[1],s[2],s[3],0);
      g.faces(pose,0,(x,y,z,u,v,nx,ny,nz)->
        System.out.println(x+" "+y+" "+z+" "+u+" "+v+" "+nx+" "+ny+" "+nz));
    }
    int[] phase={0,1,2,3,3,3};
    float[] health={1,.69f,.49f,.29f,.19f,.09f};
    for(int i=0;i<6;i++){
      int stage=GuardianMotion.appearance(phase[i],health[i]);
      System.out.println("pose "+(100+stage));
      var pose=GuardianMotion.stance(phase[i],7);
      g.faces(pose,Math.max(0,stage-3),(x,y,z,u,v,nx,ny,nz)->
        System.out.println(x+" "+y+" "+z+" "+u+" "+v+" "+nx+" "+ny+" "+nz));
    }
  }
}
'''
BG = (14, 17, 26, 255)
CARD = (22, 27, 40, 255)
LINE = (45, 54, 74, 255)
WHITE = (244, 241, 252, 255)
DIM = (177, 187, 207, 255)
MINT = (139, 232, 214, 255)
HEAD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
BODY = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"


def text(c, x, y, msg, size=20, color=WHITE, family=BODY):
    ImageDraw.Draw(c).text((x,y),msg,font=ImageFont.truetype(family,size),fill=color)


def card(c, bounds):
    ImageDraw.Draw(c).rounded_rectangle(bounds,radius=17,fill=CARD,outline=LINE,width=2)


def img(z, path):
    return Image.open(io.BytesIO(z.read(path))).convert("RGBA")


def stamp(c, im, center, size):
    b=im.getbbox()
    if not b:
        raise ValueError("Empty alpha texture")
    im=im.crop(b)
    factor=min(size[0]/im.width,size[1]/im.height)
    im=im.resize((round(im.width*factor),round(im.height*factor)),Image.Resampling.NEAREST)
    c.alpha_composite(im,(round(center[0]-im.width/2),round(center[1]-im.height/2)))


def get_meshes(a):
    java_bin=Path(a.java_home)/"bin"
    lib = [k for glob in ("gson-*.jar","joml-*.jar","fabric-loader-*.jar") for k in sorted(a.libraries.rglob(glob))]
    if len(lib)<3:
        raise ValueError("The Fabric build libraries must contain Gson, JOML and Fabric Loader")
    cp=os.pathsep.join(map(str,[a.jar,a.vanilla,*lib]))
    with tempfile.TemporaryDirectory(prefix="copimine-preview-") as tmp:
        path=Path(tmp)/"PreviewMesh.java"
        path.write_text(JAVA,encoding="utf-8")
        subprocess.run([java_bin/"javac","-proc:none","-cp",cp,"-d",tmp,path],check=True)
        run=subprocess.run([java_bin/"java","-cp",cp+os.pathsep+tmp,"me.copimine.client.PreviewMesh"],
                           text=True,capture_output=True,check=True)
    data={}
    for line in run.stdout.splitlines():
        if line.startswith("pose "):
            key=int(line.split()[1]);data[key]=[]
        else:
            row=list(map(float,line.split()))
            if len(row)!=8:
                raise ValueError("Incomplete runtime vertex")
            data[key].append(row)
    result={k:np.asarray(v,dtype="float64").reshape((-1,4,8)) for k,v in data.items()}
    if not all(np.isfinite(v).all() and len(v)>0 for v in result.values()):
        raise ValueError("Invalid runtime geometry")
    return result


def view(mesh, atlas, yaw, pitch, size, scale):
    yaw,pitch=np.radians([yaw,pitch])
    eye=np.array([math.sin(yaw)*math.cos(pitch),math.sin(pitch),math.cos(yaw)*math.cos(pitch)])
    right=np.array([math.cos(yaw),0,-math.sin(yaw)])
    up=np.cross(eye,right)
    w,h=size
    # NativeRenderers applies Y rotation 180° at bodyRot=0 then scale(-1,-1,1).
    flip=np.array([1,-1,-1])
    verts=mesh[:,:,:3]*flip
    x,y,z=verts@right,verts@up,verts@eye
    # Same world scale for every frame, with independent camera framing.
    p=np.stack([(x-(x.max()+x.min())/2)*scale+w/2,
                -(y-(y.max()+y.min())/2)*scale+h/2,z],axis=-1)
    screen=np.zeros((h,w,4),dtype=np.uint8)
    depth=np.full((h,w),-math.inf)
    th,tw,_=atlas.shape
    light=np.array([-.27,.66,.59])
    for i,quad in enumerate(mesh):
        # The runtime textures are cutouts; use nearest sampling like a pixel atlas.
        normal=quad[0,5:8]*flip
        if normal@eye<1e-8:
            continue
        shade=.66+.34*max(0.,normal@light)
        for tri in ((0,1,2),(0,2,3)):
            uv=quad[list(tri),3:5]
            v=p[i,list(tri)]
            x0=max(0,int(np.floor(v[:,0].min())))
            x1=min(w,int(np.ceil(v[:,0].max()))+1)
            y0=max(0,int(np.floor(v[:,1].min())))
            y1=min(h,int(np.ceil(v[:,1].max()))+1)
            if x1<=x0 or y1<=y0: continue
            xx,yy=np.meshgrid(np.arange(x0,x1)+.5,np.arange(y0,y1)+.5)
            b=v[1]-v[0]; d=v[2]-v[0]
            determinant=b[0]*d[1]-d[0]*b[1]
            if abs(determinant)<1e-9: continue
            dx,dy=xx-v[0,0],yy-v[0,1]
            q=(d[1]*dx-d[0]*dy)/determinant
            r=(b[0]*dy-b[1]*dx)/determinant
            dd=v[0,2]+q*b[2]+r*d[2]
            dep=depth[y0:y1,x0:x1]
            mask=(q>=-1e-6)&(r>=-1e-6)&(q+r<=1.000001)&(dd>dep)
            if not np.any(mask): continue
            uu,vv=(uv[0]+q[mask,None]*(uv[1]-uv[0])+r[mask,None]*(uv[2]-uv[0])).T
            ui=np.clip((uu/128*tw).astype(int),0,tw-1)
            vi=np.clip((vv/128*th).astype(int),0,th-1)
            tex=atlas[vi,ui].copy()
            visible=tex[:,3]>=128
            ty,tx=np.nonzero(mask)
            ty,tx=ty[visible],tx[visible]
            tex=tex[visible]
            tex[:,:3]=np.rint(tex[:,:3]*shade).astype(np.uint8)
            dep[ty,tx]=dd[ty,tx]
            screen[y0+ty,x0+tx]=tex
    return Image.fromarray(screen,"RGBA")


def hero(a,z,meshes,ident):
    names=[
        (0,0,0,"Страж спереди","Покой · кадр 7"),
        (0,36,13,"Ракурс ¾","Та же поза · кадр 7"),
        (8,32,14,"Замах","SWIPE · тик 9"),
        (2,-31,15,"Удар по земле","SLAM · тик контакта"),
        (16,24,17,"Гибель","Клип DYING · тик 38"),
    ]
    c=Image.new("RGBA",(1668,626),BG)
    text(c,40,28,"COPIMINE / END RIFT",18,MINT,MONO)
    text(c,39,62,"Страж Разлома",40,WHITE,HEAD)
    text(c,40,121,"Ракурсы и позы из кода рендера Fabric. Офлайн-превью, не скриншот из игры.",22,DIM)
    atlas=img(z,"assets/copimineclient/textures/entity/end_rift_user_boss.png")
    colours=np.asarray(atlas)
    total=max(np.ptp(v[:,:,:3],axis=(0,1)).max() for v in meshes.values())
    scale=min(272/total,6)
    for i,(id,yaw,pitch,label,detail) in enumerate(names):
        x=36+i*322
        card(c,(x,174,x+308,552))
        pic=view(meshes[id],colours,yaw,pitch,(298,300),scale)
        c.alpha_composite(pic,(x+5,181))
        text(c,x+17,483,label,20,WHITE,HEAD)
        text(c,x+17,517,detail,15,DIM)
        # Exact uncomposited, transparent output for close-up inspection.
        pic.save(a.out/f"guardian-{i+1:02d}-rgba.png",optimize=True)
    text(c,41,581,f"JAR {ident}  •  точные 128 × 128 UV / исходный атлас  •  без игровых шейдеров, частиц и света",17,DIM,MONO)
    c.save(a.out/"guardian-poses.png",optimize=True)


def forms(a,z,meshes,ident):
    labels=("Пробуждение","Разлом","Перегрузка","Последняя печать","Броня треснула","Броня разрушена")
    hints=("100–70% HP","70–50% HP","50–30% HP","30–0% HP","20% HP · та же фаза","10% HP · та же фаза")
    c=Image.new("RGBA",(1100,970),BG)
    text(c,39,26,"COPIMINE / СТРАЖ РАЗЛОМА",18,MINT,MONO)
    text(c,39,60,"Четыре формы и следы боя",36,WHITE,HEAD)
    text(c,40,113,"Один ракурс и масштаб. Атласы и геометрия активного Fabric-мода.",18,DIM)
    scale=min(293/max(np.ptp(meshes[100+i][:,:,:3],axis=(0,1)).max() for i in range(6)),6)
    for i,(label,hint) in enumerate(zip(labels,hints)):
        x=38+(i%3)*348
        y=155+(i//3)*375
        card(c,(x,y,x+326,y+351))
        suffix="" if i==0 else f"_stage{i}"
        atlas=np.asarray(img(z,f"assets/copimineclient/textures/entity/end_rift_user_boss{suffix}.png"))
        pic=view(meshes[100+i],atlas,34,11,(316,287),scale)
        c.alpha_composite(pic,(x+5,y+5))
        text(c,x+17,y+289,label,19,WHITE,HEAD)
        text(c,x+17,y+319,hint,15,DIM)
    text(c,40,925,f"JAR {ident}  •  офлайн-рендер без Minecraft-света, шейдеров и частиц",15,DIM,MONO)
    c.save(a.out/"guardian-forms.png",optimize=True)


def icon(z,key):
    artwork=json.loads(z.read(f"assets/copimine/models/item/{key}.json"))
    name=artwork["textures"]["layer0"].split(":",1)[1]
    return img(z,"assets/copimine/textures/"+name+".png")


def sheet(a,z,van,ident):
    c=Image.new("RGBA",(1520,866),BG)
    text(c,40,28,"COPIMINE / FABRIC 26.4",18,MINT,MONO)
    text(c,39,64,"Артефакты и заряд первой волны",38,WHITE,HEAD)
    text(c,40,122,"Слева иконки сборки, справа ванильные ориентиры. Пиксели увеличены без сглаживания.",21,DIM)
    items=[
        ("Сердце берсерка","artifact_berserker_heart"),("Плащ ночи","artifact_donation_night_cloak"),
        ("Жилорез","artifact_zhilorez_pickaxe"),("Контракт","artifact_gravedigger_contract"),
        ("Колокол","artifact_signal_bell"),("Молот Ветра","artifact_craftsman_hammer"),
        ("Тотем","artifact_eternal_totem"),("Записка","artifact_narcotic_recipe_feta"),
    ]
    for i,(label,key) in enumerate(items):
        x=40+i%4*224;y=192+i//4*171
        card(c,(x,y,x+210,y+153))
        stamp(c,icon(z,key),(x+105,y+62),(87,87))
        text(c,x+12,y+118,label,18,WHITE,HEAD)
    vanilla=[
        ("Тотем","item/totem_of_undying"),("Кирка","item/netherite_pickaxe"),
        ("Компас","item/compass_16"),("Руда · 1 грань","block/diamond_ore"),
    ]
    for i,(label,path) in enumerate(vanilla):
        x=960+i%2*254;y=192+i//2*171
        card(c,(x,y,x+240,y+153))
        stamp(c,img(van,"assets/minecraft/textures/"+path+".png"),(x+120,y+62),(87,87))
        text(c,x+12,y+118,label,18,WHITE,HEAD)
    card(c,(40,541,1478,797))
    text(c,63,562,"Волна 1",26,WHITE,HEAD)
    text(c,63,596,"Заряд и материалы ядра",17,DIM)
    textures=[
        ("Заряд",icon(z,"rift_charge")),
        ("Ядро · активное",img(z,"assets/copimineclient/textures/entity/heart_lit.png")),
        ("Ядро · готовое",img(z,"assets/copimineclient/textures/entity/heart.png")),
    ]
    for i,(label,im) in enumerate(textures):
        x=65+i*216
        stamp(c,im,(x+101,681),(107,107))
        text(c,x,748,label,17,MINT)
    # Replica of the segmented HUD widget from EventHud (not a game capture).
    text(c,766,601,"Индикатор удержания · 150 / 300 тиков",23,WHITE,HEAD)
    d=ImageDraw.Draw(c)
    bx,by=768,660
    scale=5
    d.rectangle((bx-2*scale,by-2*scale,bx+122*scale,by+6*scale),fill=(21,16,37,255))
    for i in range(15):
        left=bx+i*8*scale
        d.rectangle((left,by,left+7*scale-1,by+4*scale-1),fill=(70,54,88,255))
        n=max(0,min(20,150-i*20))
        if n>0:
            b=(7*n+19)//20*scale
            d.rectangle((left,by,left+b-1,by+4*scale-1),fill=(150,234,220,255) if n==20 else (230,198,255,255))
    text(c,767,709,"Удерживайте  •  8 с",20,MINT)
    text(c,767,747,"Схема виджета по EventHud; не игровой интерфейс целиком.",17,DIM)
    text(c,41,824,f"JAR {ident}  •  исходные RGBA-текстуры · «Руда» показывает материал купюры AR, не её 3D-форму",16,DIM,MONO)
    c.save(a.out/"artifacts-and-wave1.png",optimize=True)


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--jar",required=True,type=Path)
    p.add_argument("--libraries",required=True,type=Path)
    p.add_argument("--vanilla",required=True,type=Path)
    p.add_argument("--out",required=True,type=Path)
    p.add_argument("--java-home",default=os.getenv("JAVA_HOME"),required=os.getenv("JAVA_HOME") is None)
    a=p.parse_args()
    a.out.mkdir(parents=True,exist_ok=True)
    ident=hashlib.sha256(a.jar.read_bytes()).hexdigest()[:14]
    meshes=get_meshes(a)
    with ZipFile(a.jar) as z, ZipFile(a.vanilla) as van:
        hero(a,z,meshes,ident)
        forms(a,z,meshes,ident)
        sheet(a,z,van,ident)
    print(f"Preview JAR SHA-256={hashlib.sha256(a.jar.read_bytes()).hexdigest()}")
    print("Runtime mesh faces:",{k:len(v) for k,v in meshes.items()})
    print(a.out/"guardian-poses.png")
    print(a.out/"guardian-forms.png")
    print(a.out/"artifacts-and-wave1.png")


if __name__=="__main__":
    main()
