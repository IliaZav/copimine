"""Compare protected methods' code, ignoring constant-pool/byte offsets; javap only, no game client."""
import re, subprocess, sys
from pathlib import Path
from functools import lru_cache
jdk,base,candidate=map(Path,sys.argv[1:])
@lru_cache()
def listing(jar,cls):return subprocess.check_output([jdk/'bin/javap.exe','-p','-c','-classpath',jar,cls],encoding='utf8',errors='replace').splitlines()
def semantic(jar,cls,name):
 lines=listing(jar,cls);heads=[i for i,l in enumerate(lines) if re.match(r'^  \S.*\(.*\)(?: throws [^;]+)?;$',l)]
 selected=[(a,b) for a,b in zip(heads,heads[1:]+[len(lines)]) if re.search(r' '+re.escape(name)+r'\(',lines[a])]
 assert len(selected)==1,(cls,name,selected)
 a,b=selected[0]; parsed=[m.groups() for l in lines[a:b] if (m:=re.match(r'^\s*(\d+):\s+([^\s]+)\s*(.*)$',l))];where={offset:str(i) for i,(offset,_,_) in enumerate(parsed)}
 out=[]
 for _,op,arg in parsed:
  op=op.replace('ldc_w','ldc')
  if op.startswith('if') or op in ('goto','goto_w'):arg=where[arg]
  arg=re.sub(r'#\d+', '#', arg);out.append((op,' '.join(arg.split())))
 return out
for cls,names in {'me.copimine.fabric.event.WaveTwoPersonal':['defeated','allowAttack','allowDamage','eligible','retire','record','tickSolo'], 'me.copimine.fabric.event.RiftService':['participant','admittedInArena','bossParticipant']}.items():
 for name in names:
  a,b=semantic(base,cls,name),semantic(candidate,cls,name)
  if a!=b:print('FIRST DIFF',next(((x,y) for x,y in zip(a,b) if x!=y),(len(a),len(b))),flush=True)
  assert a==b,(cls,name);print('UNCHANGED',name,flush=True)
