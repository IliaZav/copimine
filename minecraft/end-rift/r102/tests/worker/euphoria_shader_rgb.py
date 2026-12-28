"""Compile/link the packed Euphoria fragment on surfaceless OpenGL and draw a real palette twice."""
from ctypes import *
from ctypes.util import find_library
from pathlib import Path
import sys, zipfile, json
p=c_void_p; i=c_int; u=c_uint; f=c_float; st=c_char_p; egl=CDLL(find_library('EGL')); gl=CDLL(find_library('GL'))
def fn(lib,n,out,*args):
    g=getattr(lib,n); g.restype=out;g.argtypes=list(args);return g
get=fn(egl,'eglGetProcAddress',p,st); display=CFUNCTYPE(p,u,p,POINTER(i))(get(b'eglGetPlatformDisplayEXT'))(0x31DD,None,None)
A=i();B=i();assert fn(egl,'eglInitialize',u,p,POINTER(i),POINTER(i))(display,byref(A),byref(B)); assert fn(egl,'eglBindAPI',u,u)(0x30a2)
def ints(*a):return (i*len(a))(*a)
cfg=p();nc=i();assert fn(egl,'eglChooseConfig',u,p,POINTER(i),POINTER(p),i,POINTER(i))(display,ints(0x3033,1,0x3040,8,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038),byref(cfg),1,byref(nc)) and nc.value
PAL=[(9,9,9,255),(60,60,60,255),(110,110,110,255),(180,180,180,255),(184,113,72,255),(63,136,68,255),(76,100,154,255),(185,123,180,255)];N=len(PAL)
surf=fn(egl,'eglCreatePbufferSurface',p,p,p,POINTER(i))(display,cfg,ints(0x3057,N,0x3056,1,0x3038));ctx=fn(egl,'eglCreateContext',p,p,p,p,POINTER(i))(display,cfg,None,ints(0x3098,4,0x30fb,1,0x3038));assert surf and ctx and fn(egl,'eglMakeCurrent',u,p,p,p,p)(display,surf,surf,ctx)
def G(n,out,*args):return fn(gl,'gl'+n,out,*args)
with zipfile.ZipFile(sys.argv[1]) as z:
    js=json.loads(z.read('assets/copimine/post_effect/trip_sbp.json'));pas=js['passes'][0];name=pas['fragment_shader'].split(':')[1];fr=z.read('assets/copimine/shaders/'+name+'.fsh');grade=pas['uniforms']['EuphoriaConfig'][0]['value']
vert=b'''#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location=0) out vec2 texCoord; void main(){vec2 pos=vec2((gl_VertexID<<1)&2,gl_VertexID&2);texCoord=pos;gl_Position=vec4(pos*2.0-1.0,0.,1.);}'''
def shader(ty,b):
    obj=G('CreateShader',u,u)(ty);cs=st(b);G('ShaderSource',None,u,i,POINTER(st),p)(obj,1,byref(cs),None);G('CompileShader',None,u)(obj);ok=i();G('GetShaderiv',None,u,u,POINTER(i))(obj,0x8B81,byref(ok));msg=create_string_buffer(6000);G('GetShaderInfoLog',None,u,i,p,p)(obj,len(msg),None,msg);assert ok.value,msg.value;return obj
prog=G('CreateProgram',u)();at=G('AttachShader',None,u,u);at(prog,shader(0x8B31,vert));at(prog,shader(0x8B30,fr));G('LinkProgram',None,u)(prog);G('UseProgram',None,u)(prog);s=i();G('GetProgramiv',None,u,u,POINTER(i))(prog,0x8B82,byref(s));assert s.value
vao=u();G('GenVertexArrays',None,i,POINTER(u))(1,byref(vao));G('BindVertexArray',None,u)(vao);ubo=u();G('GenBuffers',None,i,POINTER(u))(1,byref(ubo));target=0x8A11;G('BindBuffer',None,u,u)(target,ubo);data=(f*4)(*grade);G('BufferData',None,u,c_ssize_t,p,u)(target,16,cast(data,p),0x88E4);block=G('GetUniformBlockIndex',u,u,st)(prog,b'EuphoriaConfig');assert block!=0xffffffff;G('UniformBlockBinding',None,u,u,u)(prog,block,0);G('BindBufferBase',None,u,u,u)(target,0,ubo)
tex=u();G('GenTextures',None,i,POINTER(u))(1,byref(tex));G('BindTexture',None,u,u)(0x0DE1,tex);prm=G('TexParameteri',None,u,u,i);prm(0x0DE1,0x2801,0x2600);prm(0x0DE1,0x2800,0x2600);rgb=bytes(v for color in PAL for v in color);buffer=create_string_buffer(rgb);G('TexImage2D',None,u,i,i,i,i,i,u,u,p)(0x0DE1,0,0x8058,N,1,0,0x1908,0x1401,buffer);G('Viewport',None,i,i,i,i)(0,0,N,1)
def frame():
    G('DrawArrays',None,u,i,i)(4,0,3);v=(c_ubyte*(4*N))();G('ReadPixels',None,i,i,i,i,u,u,p)(0,0,N,1,0x1908,0x1401,byref(v));return [tuple(v[n:n+4]) for n in range(0,N*4,4)]
out=frame();assert frame()==out;assert all(max(abs(a-b) for a,b in zip(raw,col))<=1 for raw,col in zip(PAL[:4],out[:4]));assert all(max(col[:3])-min(col[:3])>max(raw[:3])-min(raw[:3]) for raw,col in zip(PAL[4:],out[4:]));assert all(c[3]==255 for c in out);print('EUPHORIA_GL renderer='+G('GetString',st,u)(0x1F01).decode(),'neutral=4/4 vivid=4/4 sequentialFrames=identical output='+str(out))
