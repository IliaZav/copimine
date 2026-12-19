"""Compile/link actual CopiMine portal shaders in surfaceless Mesa, never a Minecraft GUI."""
import ctypes as C
from pathlib import Path
import re,sys
from zipfile import ZipFile

egl=C.CDLL("libEGL.so.1")
gl=C.CDLL("libGL.so.1")
i=C.c_int; u=C.c_uint; v=C.c_void_p; s=C.c_char_p
def bind(lib,name,result,*args):
 fn=getattr(lib,name)
 fn.restype=result;fn.argtypes=args
 return fn
display=bind(egl,"eglGetPlatformDisplay",v,u,v,C.POINTER(i))(0x31DD,None,None)
a,b=i(),i()
assert bind(egl,"eglInitialize",u,v,C.POINTER(i),C.POINTER(i))(display,C.byref(a),C.byref(b))
assert bind(egl,"eglBindAPI",u,u)(0x30A2)
attrs=(i*5)(0x3033,1,0x3040,8,0x3038)
conf=v(); count=i()
assert bind(egl,"eglChooseConfig",u,v,C.POINTER(i),C.POINTER(v),i,C.POINTER(i))(display,attrs,C.byref(conf),1,C.byref(count))
assert count.value==1
context=bind(egl,"eglCreateContext",v,v,v,v,C.POINTER(i))(display,conf,None,(i*7)(0x3098,4,0x30FB,5,0x30FD,1,0x3038))
assert context
assert bind(egl,"eglMakeCurrent",u,v,v,v,v)(display,None,None,context)
print("WAVE3_MESA_RENDERER",bind(gl,"glGetString",s,u)(0x1f01).decode())
status=bind(gl,"glGetShaderiv",None,u,u,C.POINTER(i))
log=bind(gl,"glGetShaderInfoLog",None,u,i,C.POINTER(i),v)
pstatus=bind(gl,"glGetProgramiv",None,u,u,C.POINTER(i))
plog=bind(gl,"glGetProgramInfoLog",None,u,i,C.POINTER(i),v)
def okay(result,source,status,log,index):
 n=i()
 status(result,index,C.byref(n))
 if not n.value:
  buf=C.create_string_buffer(8192)
  log(result,len(buf),None,buf)
  raise AssertionError(f"{buf.value.decode()}\n"+source)
def shader(kind,source):
 handle=bind(gl,"glCreateShader",u,u)(kind)
 src=s(source.encode())
 bind(gl,"glShaderSource",None,u,i,C.POINTER(s),C.POINTER(i))(handle,1,C.byref(src),None)
 bind(gl,"glCompileShader",None,u)(handle)
 okay(handle,source,status,log,0x8B81)
 return handle
with ZipFile(sys.argv[1]) as mod, ZipFile(sys.argv[2]) as game:
 prefix="assets/copimineclient/shaders/core/wave3_portal."
 def includes(src):
  return re.sub(r'#include <minecraft:([\w.]+)>',lambda m:includes(game.read("assets/minecraft/shaders/include/"+m[1]).decode()),src)
 for phase in ("direct","depth_bounds"):
  flags={"direct":(),"depth_bounds":("OIT","OIT_ALPHA_ONLY","OIT_DEPTH_BOUNDS"),
         "transmittance":("OIT","OIT_ALPHA_ONLY","OIT_TRANSMITTANCE"),"accumulate":("OIT","OIT_ACCUMULATE")}[phase]
  def stage(ext):
   return includes(mod.read(prefix+ext).decode()).replace("#version 330\n","#version 330\n"+''.join("#define "+x+"\n" for x in flags),1)
  vert=shader(0x8B31,stage("vsh")); frag=shader(0x8B30,stage("fsh"))
  p=bind(gl,"glCreateProgram",u)()
  attach=bind(gl,"glAttachShader",None,u,u)
  attach(p,vert);attach(p,frag)
  bind(gl,"glLinkProgram",None,u)(p)
  okay(p,stage("fsh"),pstatus,plog,0x8B82)
  print("WAVE3_PORTAL_SHADER_LINK_PASS",phase)
