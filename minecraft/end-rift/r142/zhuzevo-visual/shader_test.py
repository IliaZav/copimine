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
source=Path(sys.argv[1]);
with zipfile.ZipFile(source) as jar:
 entry=json.loads(jar.read('assets/copimine/post_effect/trip_zhuzevo.json'))['passes'][0]
 assert entry['fragment_shader']=='copimine:post/zhuzevo';u=entry['uniforms'];c=u['TripConfig'];assert u['CopimineTripEnvelope'][0]['value']==[0.,0.,1.,0.]
 profile=[v for field in c for v in field['value']];shader=jar.read('assets/copimine/shaders/post/zhuzevo.fsh').decode()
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
def hashU(x):
 mask=(1<<32)-1;x&=mask;x^=x>>16;x=x*0x7feb352d&mask;x^=x>>15;x=x*0x846ca68b&mask;x^=x>>16;return x
seeds={i:[] for i in range(20)}
for seed in range(1,10000,2):
 m=hashU(seed^0x3e92a1ab)%20
 if len(seeds[m])<2:seeds[m].append(seed)
 if all(len(v)>=2 for v in seeds.values()):break
assert all(len(v)>=2 for v in seeds.values())
frames=0
def frame(seed,t,en=1.,access=1.):
 global frames
 ubo(0,profile);ubo(1,[en,t,access,seed]);draw(4,0,3);q=np.zeros_like(arr);read(0,0,W,H,0x1908,0x1401,P(q.ctypes.data));check(getErr()==0,"GL draw failed");frames+=1;return q
base=frame(0,0,1.33,1);check(np.array_equal(base,arr),"absent seed identity")
weights=np.array([.2126,.7152,.0722]);pair=[];stats=[]
gallery=Image.new("RGB",(W*4,H*5),(12,12,16));lab=ImageDraw.Draw(gallery)
delta=lambda a,b:float(np.mean(np.abs(a[...,:3].astype(float)-b[...,:3].astype(float))))
for m,(seed,other) in seeds.items():
 check(np.array_equal(frame(seed,9,1.33,0),base),f"slider zero {m}");check(np.array_equal(frame(seed,9,0,1),base),f"grade zero {m}")
 full=frame(seed,.10,1.33,1);same=frame(other,.10,1.33,1);check(np.array_equal(full,same),f"fixed main not determined solely by seed main index {m}");low=frame(seed,.10,.67,.40)
 df=delta(full,base);dl=delta(low,base);check(df>3.5 and 0<dl<df,f"weak or disabled slider {m}: {df}/{dl}");pair.append(full)
 # Main effect is fixed while independently seeded anomaly layers differ at bounded times.
 dif=[];prev=np.dot(frame(seed,0,1.33,1)[...,:3],weights);peak=0.;frac=0.;means=[]
 for n in range(1,161):
  t=n*.10;pic=frame(seed,t,1.33,1);curr=np.dot(pic[...,:3],weights);dist=np.abs(curr-prev);peak=max(peak,float(dist.mean()));frac=max(frac,float((dist>76).mean()));prev=curr;means.append(float(curr.mean()))
  if n%7==0:dif.append(delta(pic,frame(other,t,1.33,1)))
 check(max(dif)>.12,f"independent anomalies absent {m}");check(peak<8 and frac<.07,f"abrupt temporal change {m}: {peak}/{frac}");check(max(means)-min(means)<22,f"global brightness variation {m}")
 center=delta(full[80:100,147:173],base[80:100,147:173]);check(center<df*1.5+4,f"center overdraw {m}")
 stats.append([m,seed,round(df,2),round(dl,2),round(max(dif),2),round(peak,3),round(frac,5),round(center,2)])
 x=m%4*W;y=m//4*H;gallery.paste(Image.fromarray(full[::-1]).convert("RGB"),(x,y));lab.rectangle((x+4,y+4,x+42,y+20),fill="#22222b");lab.text((x+7,y+6),str(m+1),fill="white")
 print('MODE',m+1,stats[-1],flush=True)
mind=min(delta(x,y) for i,x in enumerate(pair) for j,y in enumerate(pair) if i<j); check(mind>2.0,f"indistinct preset pair {mind}")
flat=np.full_like(arr,112);flat[...,3]=255;upload(flat);ranges=[]
for m,(seed,other) in seeds.items():
 mean=[float(np.dot(frame(seed,n*.21,1.33,1)[...,:3],weights).mean()) for n in range(65)];ranges.append(max(mean)-min(mean));check(ranges[-1]<8.,f"flat scene luma swings {m}: {ranges[-1]}")
print("ZHUZEVO_GLSL_PASS",json.dumps({"modes":stats,"minPairDiff":mind,"maxFlatLumaSwing":max(ranges),"frames":frames,"renderer":gstr(0x1F01).decode()}),flush=True)
if len(sys.argv)>2:gallery.thumbnail((1280,900));gallery.save(sys.argv[2],"JPEG",quality=88)
