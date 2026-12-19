"""Offline sampling of exact released 3-D quads and atlas pixels. Not a game screenshot."""
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from io import BytesIO
from pathlib import Path
import sys
from zipfile import ZipFile
from collections import defaultdict
archive, data, out = sys.argv[1:]
with ZipFile(archive) as z:
 def read(key):
  return np.array(Image.open(BytesIO(z.read(key))).convert('RGBA'),dtype=np.float32)/255
 obs=read('assets/copimine/textures/effect/wave4_obelisk_atlas.png')
 stone=read('assets/copimine/textures/effect/wave3_portal_stone.png')
 lens=read('assets/copimineclient/textures/effect/wave3_portal.png')
samples=defaultdict(list)
for s in Path(data).read_text().splitlines():
 if s.startswith('@'):
  title, kind = s[1:].split()
  continue
 lvl,col,glow,*values=s.split()
 m=int(col,16); rgba=np.array([(m>>16)&255,(m>>8)&255,m&255,(m>>24)&255],dtype=np.float32)/255
 samples[(title,kind)].append((int(lvl),rgba,int(glow),np.array([list(map(float,x.split(','))) for x in values])))
font='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
titlefont=ImageFont.truetype(font,24); subfont=ImageFont.truetype(font,13); smallfont=ImageFont.truetype(font,11)
W,H=315,294; hi=2
sheet=Image.new('RGB',(3*W+48,2*(H+36)+117),'#181719')
for idx,((title,kind),faces) in enumerate(samples.items()):
 size=np.array((W*hi,H*hi))
 screen=np.zeros((size[1],size[0],3),dtype=np.float32); screen[:,:,:]=np.array([.092,.087,.098])
 ys,xs=np.ogrid[:size[1],:size[0]]; haze=np.maximum(0,1-np.hypot((xs-size[0]/2)/size[0],(ys-size[1]/2)/size[1])*1.55)
 screen[:,:,:]+=haze[:,:,None]*np.array([.065,.053,.058])
 target=np.array([0,3.55 if kind=='p' else 2.67,0])
 direction=np.array([.36,.16,1.0]); direction/=np.linalg.norm(direction)
 right=np.cross([0,1,0],direction);right/=np.linalg.norm(right);up=np.cross(direction,right)
 proj=np.array([right,-up,direction]).T
 opaque=[]; translucent=[]
 for level,rgba,glow,face in faces:
  coords=(face[:,:3]-target)@proj
  coords[:,:2]*=(31 if kind=='p' else 41)*hi
  coords[:,:2]+=size/2
  tex=obs if kind=='o' else (lens if level==1 else stone)
  n=np.cross(face[1,:3]-face[0,:3],face[2,:3]-face[0,:3])
  n/=max(np.linalg.norm(n),1e-8)
  lit=.89 if glow else .62+.34*abs(n@np.array([.4,.74,.54]))
  entry=(coords,face[:,3:],rgba,tex,lit,kind=='p' and level==1)
  (opaque if level==0 else translucent).append(entry)
 zbuf=np.full(screen.shape[:2],-np.inf)
 for solid,entries in ((True,opaque),(False,sorted(translucent,key=lambda e:e[0][:,2].mean()))):
  for xyz,uv,col,tex,lit,membrane in entries:
   for tris in ([0,1,2],[0,2,3]):
    q=xyz[tris]; xy=q[:,:2]
    lo=np.maximum([0,0],np.floor(xy.min(axis=0)).astype(int))
    end=np.minimum(size,np.ceil(xy.max(axis=0)).astype(int)+1)
    if np.any(end<=lo):continue
    M=np.stack((xy[1]-xy[0],xy[2]-xy[0]),axis=1)
    if abs(np.linalg.det(M))<.001:continue
    X,Y=np.meshgrid(np.arange(lo[0],end[0])+.5,np.arange(lo[1],end[1])+.5)
    vw=(np.stack((X,Y),axis=2)-xy[0])@np.linalg.inv(M).T
    weights=np.stack((1-vw[:,:,0]-vw[:,:,1],vw[:,:,0],vw[:,:,1]),axis=2)
    span=(slice(lo[1],end[1]),slice(lo[0],end[0]))
    depth=weights@q[:,2]
    ok=(weights.min(axis=2)>=0)&(depth>=zbuf[span]-1e-4)
    if not ok.any():continue
    uvp=weights@uv[tris]
    coords=np.clip((uvp*np.array([tex.shape[1],tex.shape[0]])).astype(int),[0,0],[tex.shape[1]-1,tex.shape[0]-1])
    pixel=tex[coords[:,:,1],coords[:,:,0]]*col
    if membrane:
     rad=np.linalg.norm(uvp-.5,axis=2)
     def smooth(a,b,x):
      t=np.clip((x-a)/(b-a),0,1)
      return t*t*(3-2*t)
     pixel[:,:,3]*=(1-smooth(.471,.50,rad))
     pixel[:,:,:3]*=(.56+.44*smooth(.048,.25,rad))[:,:,None]
    opacity=pixel[:,:,3]
    ok &= opacity>((.42 if kind=='p' else .5) if solid else .008)
    px=screen[span]
    if solid:
     px[ok]=pixel[ok,:3]*lit
     zbuf[span][ok]=depth[ok]
    else:
     a=opacity[ok,None]
     px[ok]=pixel[ok,:3]*lit*a + px[ok]*(1-a)
 img=Image.fromarray(np.uint8(np.clip(screen,0,1)*255)).resize((W,H),Image.Resampling.LANCZOS)
 x=16+(idx%3)*(W+8);y=70+(idx//3)*(H+36)
 sheet.paste(img,(x,y))
 d=ImageDraw.Draw(sheet)
 d.text((x+4,y+H+6),title,font=subfont,fill="#dfd5d0")
 d.text((x+90,y+H+9),f"{len(faces)} real quads",font=smallfont,fill="#ab9a92")
d=ImageDraw.Draw(sheet)
d.text((16,12),"COPIMINE / PORTAL & OBELISK",font=titlefont,fill="#e1d7d0")
d.text((18,44),"Offline model proof · exact JAR meshes and atlases · not Minecraft screenshots",font=subfont,fill="#aea198")
d.text((18,sheet.height-25),"W3 membrane preview is simplified; its real OIT shader separately passes Mojang shader compilation.",font=smallfont,fill="#9a8882")
sheet.save(out)
print("WAVE34_EXACT_MESH_OFFLINE_PASS",[(k,len(v)) for k,v in samples.items()])
