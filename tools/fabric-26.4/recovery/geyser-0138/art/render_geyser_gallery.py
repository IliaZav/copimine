"""Orthographic QA plate from the exact game mesh and ink atlas. No screenshots or generated scene."""
from pathlib import Path
import math
import sys
import zipfile
import io
import numpy as np
from PIL import Image, ImageDraw, ImageFont

here=Path(__file__).resolve().parents[1]
csv=Path(sys.argv[1])
client=zipfile.ZipFile(sys.argv[2])
out=Path(sys.argv[3])
paint=np.asarray(Image.open(here/'assets/copimine/textures/effect/guardian_geyser_atlas.png').convert('RGBA'),float)/255
f_runtime=Path('/usr/share/fonts/truetype/artifacts')
def font(name,size):
    loc={'title': f_runtime/'cormorant-garamond/CormorantGaramond_700Bold.ttf',
         'bold':f_runtime/'jost/Jost_700Bold.ttf',
         'body':f_runtime/'jost/Jost_400Regular.ttf',
         'mono':Path('/usr/share/fonts/truetype/noto/NotoSansMono-Regular.ttf')}[name]
    return ImageFont.truetype(str(loc),size)

def texture(name):
    return np.asarray(Image.open(io.BytesIO(client.read('assets/minecraft/textures/block/'+name+'.png'))).convert('RGB'),float)/255
floor=np.stack([texture('deepslate_tiles'),texture('cracked_deepslate_tiles'),texture('polished_deepslate'),texture('tuff')])
pages=[[] for _ in range(6)]
for line in csv.read_text().splitlines():
    p,t,c,alpha,r,*xyz=line.split(',')
    c=bytes.fromhex(c)
    pages[int(p)].append((np.array(list(map(float,xyz))).reshape(4,3),
                         np.array(list(c[1:])+[c[0]])/255,int(t),int(alpha),int(r)))
base_uv=np.array([[.56,.56],[.56,31.44],[31.44,31.44],[31.44,.56]],float)
LIGHT=np.array([.31,.84,-.43])

def project_geometry(w,h,id):
    data=pages[id]
    # Scene framing follows the rendered geometry. The warning frame tightens
    # onto the arena floor; the active shot keeps the full checked plume height.
    yaw=[.75,.76,.35,.48,.77,.77][id]
    elev=[.69,.55,.72,.56,.78,.57][id]
    front=np.array([math.cos(yaw),0,math.sin(yaw)])
    right=np.array([math.sin(yaw),0,-math.cos(yaw)])
    view=front*math.cos(elev)+np.array([0,math.sin(elev),0.])
    down=front*math.sin(elev)-np.array([0,math.cos(elev),0.])
    xy=np.concatenate([f[0] for f in data],axis=0)
    if id%2==0:
        root=xy[0].copy()
        box=np.array([[xy[:,0].min()-1.6,0,xy[:,2].min()-1.6],
                      [xy[:,0].min()-1.6,0,xy[:,2].max()+1.6],
                      [xy[:,0].max()+1.6,0,xy[:,2].min()-1.6],
                      [xy[:,0].max()+1.6,0,xy[:,2].max()+1.6]])
        xy=np.concatenate((xy,box))
    cx,cy=xy@right,xy@down
    margin=42 if id%2 else 35
    width=max(1,cx.max()-cx.min()); height=max(1,cy.max()-cy.min())
    scale=min((w-margin*2)/width,(h-margin*2)/height)
    ox=w*.5+(3 if id in (4,5) else 0); oy=h*.51
    midx=(cx.max()+cx.min())*.5; midy=(cy.max()+cy.min())*.5
    def proj(points):
        return np.stack(((points@right-midx)*scale+ox,(points@down-midy)*scale+oy,points@view)).T
    X,Y=np.meshgrid(np.arange(w)+.5,np.arange(h)+.5)
    gx=(X-ox)/scale+midx;gy=(Y-oy)/scale+midy
    ground=-.035
    gz=(gy+ground*math.cos(elev))/math.sin(elev)
    xx=gx*right[0]+gz*front[0];zz=gx*right[2]+gz*front[2]
    bx,bz=np.floor(xx).astype(np.int32), np.floor(zz).astype(np.int32)
    choice=np.where((bx*31+bz*43+bx*bz*11)%23<3,1,
           ((bx*(bx+1)+bz*(bz+3)+bx*bz)%9==0).astype(np.int32)*2)
    choice=np.where((bx*23+bz*35+bx*bz)%65==0,3,choice)
    tx=np.floor(16*(xx-bx)).clip(0,15).astype(np.int32)
    tz=np.floor(16*(zz-bz)).clip(0,15).astype(np.int32)
    vign=.26+.74*np.exp(-((X/w-.50)**2*2.7+(Y/h-.54)**2*3.2))
    warmth=np.array([.99,.91,.85]) if id%2 else np.array([.85,.86,.92])
    base=floor[choice,tz,tx]*(vign[...,None]*.57)*warmth+.016
    for px,pz in ({0:[(-3.5,2.),(1.5,-.5),(5.5,4.5)],1:[(-3.5,2.),(1.5,-.5),(5.5,4.5)],
                   2:[(-7.5,1.5),(-3.5,2.5),(.5,1.5)],3:[(-7.5,1.5),(-3.5,2.5),(.5,1.5)],
                   4:[(0.,0.)],5:[(0.,0.)]}[id]):
        glow=np.exp(-((xx-px)**2+(zz-pz)**2)/3.3) 
        base=base+glow[...,None]*np.array([.08,.037,.018])*(.75 if id%2 else .26)
    depth=front.dot(view)*gz+view[1]*ground
    def render(points,color,tile,trans,rotation):
        poly=proj(points)
        normal=np.cross(points[1]-points[0],points[2]-points[0]); n=np.linalg.norm(normal)
        if n<1e-8:return
        if not trans and normal@view < 0:return
        shade=.61+.34*max(0,normal@(LIGHT/n))
        if tile in (0,1,3,5,6):shade=max(.85 if id%2 else .89,shade)
        uv=np.roll(base_uv,-rotation,axis=0)
        for ii in ([0,1,2],[0,2,3]):
            A,B,C=poly[ii]
            ix0=max(0,math.floor(min(A[0],B[0],C[0])));ix1=min(w,math.ceil(max(A[0],B[0],C[0])))
            iy0=max(0,math.floor(min(A[1],B[1],C[1])));iy1=min(h,math.ceil(max(A[1],B[1],C[1])))
            den=(B[1]-C[1])*(A[0]-C[0])+(C[0]-B[0])*(A[1]-C[1])
            if abs(den)<1e-8 or ix0>=ix1 or iy0>=iy1: continue
            x,y=X[iy0:iy1,ix0:ix1],Y[iy0:iy1,ix0:ix1]
            u=((B[1]-C[1])*(x-C[0])+(C[0]-B[0])*(y-C[1]))/den
            v=((C[1]-A[1])*(x-C[0])+(A[0]-C[0])*(y-C[1]))/den
            s=1-u-v
            z=u*A[2]+v*B[2]+s*C[2]
            ds=depth[iy0:iy1,ix0:ix1]
            valid=(u>=0)&(v>=0)&(s>=0)&(z+1e-5>=ds)
            if not valid.any():continue
            av,bv,cv=uv[ii]
            tu=(av[0]*u+bv[0]*v+cv[0]*s).astype(int).clip(0,31)+tile%4*32
            tv=(av[1]*u+bv[1]*v+cv[1]*s).astype(int).clip(0,31)+tile//4*32
            t=paint[tv,tu]
            opa=t[...,3]*color[3]
            valid&=opa>(.095 if not trans else .007)
            rgb=t[...,:3]*color[None,None,:3]*shade*(1.09 if tile in (0,1,3,6) else 1)
            dst=base[iy0:iy1,ix0:ix1]
            if not trans:
                dst[valid]=rgb[valid];ds[valid]=z[valid]
            else:
                al=opa[valid,None];dst[valid]=dst[valid]*(1-al)+rgb[valid]*al
    for face in sorted(data,key=lambda d:(d[3],proj(d[0])[:,2].mean())):render(*face)
    return Image.fromarray((base.clip(0,1)*255).astype(np.uint8),'RGB')

W=1440;M=62;CW=641;GAP=34;TH=328;Y0=218;ROW=426;H=Y0+3*ROW+57
sheet=Image.new('RGB',(W,H),'#181715');d=ImageDraw.Draw(sheet)
d.rectangle((M,38,M+5,64),fill='#c99062')
d.text((M+19,40),'COPIMINE /  СТРАЖ РАЗЛОМА',font=font('mono',21),fill='#ddd1c1')
d.text((W-M,62),'ФАЗА II   /   FABRIC 26.4',font=font('mono',19),fill='#cf9d76',anchor='rs')
d.text((M,78),'Гейзеры',font=font('title',100),fill='#f3e8d7')
d.text((566,132),'Три рисунка боя. Без подмены пола магмой.',font=font('body',28),fill='#cebdad')
d.text((567,170),'Серверные формы, отрисованные клиентскими мешами.',font=font('body',24),fill='#a89988')
d.line((M,Y0-17,W-M,Y0-17),fill='#554637',width=2)

labels=[('01  Обычные','Жерла 4×4 в этой группе, высота до 10 блоков.'),
        ('02  Линия','Пять участков 3×3 · 45 клеток · задержки 0 / 6 / 12 / 18 / 24 тика.'),
        ('03  Супер','Круг Ø16 · 208 клеток на открытом полу · высота до 18 блоков.')]
for row,(name,desc) in enumerate(labels):
    y=Y0+row*ROW
    d.text((M,y),name,font=font('bold',30),fill='#f4ddc4')
    d.text((W-M,y+8),desc,font=font('body',22),fill='#baa894',anchor='rt')
    for col in (0,1):
        x=M+col*(CW+GAP);yy=y+49
        im=project_geometry(CW*2,TH*2,row*2+col).resize((CW,TH),Image.Resampling.LANCZOS)
        sheet.paste(im,(x,yy))
        d.rectangle((x,yy,x+CW-1,yy+TH-1),outline='#503c2f',width=1)
        title='ПРЕДУПРЕЖДЕНИЕ' if col==0 else 'РАБОТА ГЕЙЗЕРА'
        length=d.textlength(title,font=font('mono',16))
        d.rectangle((x+15,yy+12,x+31+length,yy+43),fill='#241d19')
        d.text((x+23,yy+17),title,font=font('mono',16),fill='#ead0b7')
    d.line((M,y+398,W-M,y+398),fill='#443829')
d.text((M,H-60),'ПОСТАНОВОЧНЫЙ ОФЛАЙН-РЕНДЕР. НЕ СКРИНШОТ ИГРЫ.',font=font('mono',16),fill='#a0907c')
d.text((W-M,H-58),'COPIMINE 0.13.8  /  СЕРВЕРНАЯ ГЕОМЕТРИЯ',font=font('mono',15),fill='#a0907c',anchor='rt')
out.parent.mkdir(parents=True,exist_ok=True)
sheet.save(out,optimize=True)
print(out.absolute(),sheet.size)
