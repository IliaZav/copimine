#!/usr/bin/env python3
'''Compare every untouched stock mesh method, and verify one exact branch-preserving seam.''' 
import re, subprocess, sys
javap, base, candidate = sys.argv[1:]
def inspect(jar):
    out=subprocess.check_output([javap,'-c','-p','-classpath',jar,'me.copimine.client.SiegeSpellMesh'],text=True)
    methods={}; active=None
    for line in out.splitlines():
        if re.match(r'^  \S.*(?:\);|\{\};)$',line):
            if '(' in line or line.strip()=='static {};':
                active=line.strip();methods[active]=[]
        a=re.match(r'^\s*\d+:\s*([a-z]\w*)(.*)$',line)
        if active and a:
            # Normalize constant-pool indexes and actual code offsets;
            # before insertion, all code/jump offsets elsewhere must agree.
            operand=re.sub(r'#\d+','#',a[2]).strip()
            methods[active].append((a[1],operand))
    return methods
old,new=inspect(base),inspect(candidate)
assert set(old)==set(new)
changed=[n for n in old if old[n]!=new[n]]
assert len(changed)==1 and ' void emit(' in changed[0],changed
for name in ('sentinelLane(', 'thread(', 'target(', 'lane(', 'horn(', 'fault('): assert any(name in n for n in old)
old_emit,new_emit=old[changed[0]],new[changed[0]]
ats=[i for i,(op,k) in enumerate(new_emit) if op=='invokestatic' and 'SiegeBatteryTellMesh.draw' in k];assert len(ats)==1
pos=ats[0];assert new_emit[pos-2][0]=='aload_0' and new_emit[pos-1][0]=='dload_3'
assert len(new_emit)==len(old_emit)+2 and old_emit[pos-2][0]=='invokestatic' and 'Method target:' in old_emit[pos-2][1]
# In emit, only branch destination offsets are allowed to shift due to insertion.
def stable(col):
    return [(op,re.sub(r'^-?\d+(?=\s*$)','@',operand) if (op.startswith('if') or op.startswith('goto')) else operand) for op,operand in col]
normalized=new_emit[:pos-2]+[old_emit[pos-2]]+new_emit[pos+1:]
assert stable(normalized)==stable(old_emit),'emit changed outside the pinned call seam'
print('SIEGE_W6_PRESERVED_STOCK_METHODS_PASS untouched='+str(len(old)-1)+' sentinel=true oneRedirect=true')
