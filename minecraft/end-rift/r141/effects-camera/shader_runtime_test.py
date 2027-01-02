import ctypes as C,os
E=C.CDLL("libEGL.so.1")
P=C.c_void_p;I=C.c_int;U=C.c_uint
def egl(n,r,args):
 f=getattr(E,n);f.argtypes=args;f.restype=r;return f
get=egl("eglGetPlatformDisplay",P,[U,P,C.POINTER(I)])
d=get(0x31DD,None,None)
a=I();b=I();assert egl("eglInitialize",U,[P,C.POINTER(I),C.POINTER(I)])(d,C.byref(a),C.byref(b))
print("EGL",a.value,b.value,flush=True)
assert egl("eglBindAPI",U,[U])(0x30A2)
def ints(*v):return (I*len(v))(*v)
cfg=P();num=I()
assert egl("eglChooseConfig",U,[P,C.POINTER(I),C.POINTER(P),I,C.POINTER(I)])(d,ints(0x3033,1,0x3040,8,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038),C.byref(cfg),1,C.byref(num)) and num.value
ctx=egl("eglCreateContext",P,[P,P,P,C.POINTER(I)])(d,cfg,None,ints(0x3098,3,0x30FB,3,0x30FD,1,0x3038));assert ctx
surf=egl("eglCreatePbufferSurface",P,[P,P,C.POINTER(I)])(d,cfg,ints(0x3057,320,0x3056,180,0x3038));assert surf
assert egl("eglMakeCurrent",U,[P,P,P,P])(d,surf,surf,ctx)
G=C.CDLL("libGL.so.1")
def gl(n,r,args):
 f=getattr(G,n);f.argtypes=args;f.restype=r;return f
gstr=gl("glGetString",C.c_char_p,[U]);print("GL",gstr(0x1F02),gstr(0x1F01),flush=True)

import numpy as np, json,base64,io
from PIL import Image,ImageDraw
W,H=320,180
from pathlib import Path
import sys
import zipfile
source=Path(sys.argv[1]); archived=[]
if source.suffix.lower()=='.jar':
 with zipfile.ZipFile(source) as jar:
  shader=jar.read('assets/copimine/shaders/post/batch_profile.fsh').decode()
  for name in sorted(jar.namelist()):
   if not(name.startswith('assets/copimine/post_effect/trip_') and name.endswith('.json')):continue
   entry=json.loads(jar.read(name))['passes'][0];assert entry['fragment_shader']=='copimine:post/batch_profile'
   u=entry['uniforms'];c=u['TripConfig'];assert u['CopimineTripEnvelope'][0]['value']==[0.,0.,1.,0.]
   d,drift,style=[x['value'] for x in c];archived.append((int(style[0]),d,style[1],drift))
  assert sorted(a[0] for a in archived)==list(range(1,17))
else:
 shader=source.read_text()
def check(ok,msg):
 if not ok: raise AssertionError(msg)
def shaderObj(typ,source):
 sid=gl("glCreateShader",U,[U])(typ)
 source=source.encode();buf=C.c_char_p(source)
 gl("glShaderSource",None,[U,I,C.POINTER(C.c_char_p),C.POINTER(I)])(sid,1,C.byref(buf),None)
 gl("glCompileShader",None,[U])(sid)
 status=I();gl("glGetShaderiv",None,[U,U,C.POINTER(I)])(sid,0x8B81,C.byref(status))
 if not status.value:
  log=C.create_string_buffer(16384);gl("glGetShaderInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(sid,16384,None,log);raise RuntimeError(log.value)
 return sid
vert="""#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) out vec2 texCoord;
void main(){texCoord=vec2((gl_VertexID << 1)&2,gl_VertexID&2);gl_Position=vec4(texCoord*2.0-1.0,0.,1.);}
"""
vs=shaderObj(0x8B31,vert);fs=shaderObj(0x8B30,shader)
pr=gl("glCreateProgram",U,[])();attach=gl("glAttachShader",None,[U,U]);attach(pr,vs);attach(pr,fs);gl("glLinkProgram",None,[U])(pr)
ok=I();gl("glGetProgramiv",None,[U,U,C.POINTER(I)])(pr,0x8B82,C.byref(ok))
if not ok.value:
 log=C.create_string_buffer(16384);gl("glGetProgramInfoLog",None,[U,I,C.POINTER(I),C.c_char_p])(pr,16384,None,log);raise RuntimeError(log.value)
gl("glUseProgram",None,[U])(pr)
unif=gl("glGetUniformLocation",I,[U,C.c_char_p])(pr,b"InSampler")
gl("glUniform1i",None,[I,I])(unif,0)
vao=U();gl("glGenVertexArrays",None,[I,C.POINTER(U)])(1,C.byref(vao));gl("glBindVertexArray",None,[U])(vao)
tex=U();gl("glGenTextures",None,[I,C.POINTER(U)])(1,C.byref(tex));gl("glBindTexture",None,[U,U])(0x0DE1,tex)
param=gl("glTexParameteri",None,[U,U,I])
for a,b in [(0x2801,0x2601),(0x2800,0x2601),(0x2802,0x812F),(0x2803,0x812F)]:param(0x0DE1,a,b)
# Readable room perspective and voxel forms. It is intentionally not an actual screen capture.
img=Image.new("RGBA",(W,H),(32,30,44,255));dr=ImageDraw.Draw(img)
dr.polygon([(0,0),(320,0),(242,68),(77,68)],fill=(36,37,48))
dr.polygon([(0,180),(320,180),(242,120),(77,120)],fill=(74,70,82))
dr.rectangle((77,68,242,120),fill=(83,75,97));dr.polygon([(0,0),(77,68),(77,120),(0,180)],fill=(52,48,70))
dr.polygon([(320,0),(242,68),(242,120),(320,180)],fill=(49,43,61))
for x in range(-120,441,38):dr.line([(x,180),(160,120)],fill=(40,36,49),width=2)
for y in [124,129,135,143,153,167,179]:dr.line([(0,y),(320,y)],fill=(39,35,49),width=2)
for y in [6,20,35,51,67]:
 for x in range(0,320,34):dr.rectangle((x,y,x+12,y+5),fill=(55+(x//34+y)%4*28,89+(x//34)%3*20,94+(y%3)*36))
for i,(x,y) in enumerate([(30,58),(43,91),(65,80),(257,68),(275,108),(288,93),(90,73),(218,81),(105,103),(189,91)]):dr.rectangle((x,y,x+8,y+7),fill=(170+20*(i%3),159+15*(i%4),135+17*(i%5)))
# End portal and block landmarks.
dr.rectangle((143,75,178,120),fill=(32,19,51));dr.rectangle((147,78,174,116),fill=(96,46,137))
dr.rectangle((150,81,171,113),fill=(46,22,82))
for x,y,s,col in [(24,130,26,(118,75,57)),(269,126,29,(59,103,112)),(109,120,18,(126,97,46)),(202,108,20,(63,104,75))]:
 dr.rectangle((x,y,x+s,y+s),fill=col,outline=(20,21,24));dr.polygon([(x,y),(x+8,y-7),(x+s+8,y-7),(x+s,y)],fill=tuple(min(255,v+35) for v in col))
# center contrast marker, not actual HUD
dr.rectangle((156,86,163,93),fill=(211,210,198))
arr=np.ascontiguousarray(np.array(img)[::-1])
texImage=gl("glTexImage2D",None,[U,I,I,I,I,I,U,U,P])
def upload(arr):texImage(0x0DE1,0,0x8058,W,H,0,0x1908,0x1401,P(arr.ctypes.data))
upload(arr)
buffers=(U*2)();gl("glGenBuffers",None,[I,C.POINTER(U)])(2,buffers)
bd=gl("glBindBuffer",None,[U,U]);data=gl("glBufferData",None,[U,C.c_ssize_t,P,U]);bindbase=gl("glBindBufferBase",None,[U,U,U])
getBlock=gl("glGetUniformBlockIndex",U,[U,C.c_char_p]);setBlock=gl("glUniformBlockBinding",None,[U,U,U])
for i,name in enumerate((b"TripConfig",b"CopimineTripEnvelope")):
 idx=getBlock(pr,name);check(idx!=0xffffffff,"missing block");setBlock(pr,idx,i);bindbase(0x8A11,i,buffers[i])
def ubo(i,values):
 v=np.array(values,np.float32);bd(0x8A11,buffers[i]);data(0x8A11,v.nbytes,P(v.ctypes.data),0x88E8)
gl("glViewport",None,[I,I,I,I])(0,0,W,H)
draw=gl("glDrawArrays",None,[U,I,I])
read=gl("glReadPixels",None,[I,I,I,I,U,U,P]);getErr=gl("glGetError",U,[])
profiles=[
(1,[.72,1.22,1.32,.75],1.25),(2,[1.24,.82,.62,.68],1.15),(3,[.65,1.28,.78,.72],1.20),(4,[1.,1.,1.,.75],1.25),(5,[1.24,.72,.58,.78],1.20),(6,[1.,1.,1.,-1.],1.3),(7,[1.,1.,1.,-.85],1.25),(8,[.62,1.22,.68,.76],1.15),(9,[1.25,.76,.52,.72],1.20),(10,[.55,1.18,1.34,.74],1.2),(11,[.82,.48,1.28,.88],1.30),(12,[.88,1.02,.46,.84],1.25),(13,[1.,1.,1.,-1.],1.0),(14,[1.22,.84,.64,.80],1.0),(15,[.6,1.14,1.23,.70],1.0),(16,[.78,.52,1.18,.92],1.0)]
if archived: profiles=[(m,d,s) for m,d,s,_ in sorted(archived)]
byMode={m:(d,s) for m,d,s in profiles}
drifts={m:d for m,_,_,d in archived}
def frame(m,t,en=1.,access=1.):
 dye,style=byMode[m];ubo(0,[*dye,*drifts.get(m,[0.,0.,0.,0.]),m,style,0.,0.]);ubo(1,[en,t,access,0.])
 draw(4,0,3);q=np.zeros_like(arr);read(0,0,W,H,0x1908,0x1401,P(q.ctypes.data));check(getErr()==0,"GL draw failed")
 return q
base=frame(1,0,0,1)
check(np.array_equal(base,arr),"identity sample")
stats=[];gallery=Image.new("RGB",(W*4,H*5),(12,12,16));lab=ImageDraw.Draw(gallery)
gallery.paste(img.convert("RGB"),(0,0));lab.text((8,8),"ZERO",fill="white")
weights=np.array([.2126,.7152,.0722]);pair=[]
delta=lambda a,b:np.mean(np.abs(a[...,:3].astype(float)-b[...,:3].astype(float)))
# Render 16 actual profile settings with start/end/slider identity and dynamic strength.
for i,(m,_,__) in enumerate(profiles):
 neutral=frame(m,1.8,1.33,0);check(np.array_equal(neutral,base),f"slider 0 mode {m}")
 check(np.array_equal(frame(m,3,0,1),base),f"envelope 0 mode {m}")
 full=frame(m,2.1,1.33,1);low=frame(m,2.1,.67,.40)
 df=delta(full,base);dl=delta(low,base);check(df>1.8 and dl>0 and dl<df,f"weak or disabled slider {m}: {df}/{dl}")
 pair.append(full)
 lum=np.dot(full[...,:3],weights);prev=lum
 largest=0.;frac=0.;avg=[]
 for tick in range(1,51):
  cur=np.dot(frame(m,2.1+tick*.05,1.33,1)[...,:3],weights)
  diff=np.abs(cur-prev);largest=max(largest,float(diff.mean()));frac=max(frac,float((diff>76).mean()));prev=cur;avg.append(float(cur.mean()))
 check(largest<15 and frac<.12,f"large temporal luminance change {m}: {largest} {frac}")
 check(max(avg)-min(avg)<20,f"global brightness pumping {m}")
 stats.append([m,round(df,2),round(dl,2),round(largest,2),round(frac,4),round(max(avg)-min(avg),2)])
 j=i+1;x=(j%4)*W;y=(j//4)*H
 gallery.paste(Image.fromarray(full[::-1]).convert("RGB"),(x,y));lab.rectangle((x+4,y+4,x+38,y+19),fill="#21202b");lab.text((x+7,y+6),str(m),fill="white")
# Require modes not to output identical images, including roulette aliases' distinct profiles.
mind=min(delta(x,y) for i,x in enumerate(pair) for j,y in enumerate(pair) if i<j)
check(mind>.70,f"indistinct profiles {mind}")
# Flat-world shader test: no global time flash on uniform neutral scene.
flat=np.full_like(arr,112);flat[...,3]=255;upload(flat);flatrange=[]
for m,_,__ in profiles:
 means=[float(np.dot(frame(m,t*.15,1.33,1)[...,:3],weights).mean()) for t in range(28)]
 flatrange.append(max(means)-min(means))
 check(flatrange[-1]<7.,f"flat flash {m}: {flatrange[-1]}")
print("SHADER_RUNTIME_PASS",json.dumps({"modes":stats,"minPairDiff":mind,"maxFlatLumaSwing":max(flatrange),"frames":16*(1+1+1+1+50+28),"renderer":gstr(0x1F01).decode()}),flush=True)
if len(sys.argv)>2:
 gallery.thumbnail((960,540));gallery.save(sys.argv[2],"JPEG",quality=82)
