#!/usr/bin/env python3
"""Read *only* level spawn and three block palettes around spawn in a verified CopiMine tar.
No extraction or writes. No player data, sign text, containers, secrets, or network.
"""
from io import BytesIO
from pathlib import PurePosixPath
import argparse, gzip, json, math, re, struct, tarfile, zlib

IDS=frozenset({'copimine:bank_terminal','copimine:election_tribune','copimine:artifact_shop_counter'})
MAX_NBT=16*1024*1024
class BadWorld(Exception): pass
class NBT:
    def __init__(self,data):
        if len(data)>MAX_NBT: raise BadWorld('oversized region chunk tag')
        self.f=BytesIO(data)
    def exact(self,n):
        if n<0 or n>MAX_NBT: raise BadWorld('invalid NBT length')
        b=self.f.read(n)
        if len(b)!=n: raise BadWorld('truncated NBT')
        return b
    def num(self,fmt): return struct.unpack('>'+fmt,self.exact(struct.calcsize('>'+fmt)))[0]
    def string(self,keep=True):
        b=self.exact(self.num('H'))
        return b.decode('utf-8','replace') if keep else None
    def val(self,t,depth=0,keep=True):
        if depth>64:raise BadWorld('NBT nesting')
        if t in range(1,7):return self.num({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
        if t==8:return self.string(keep)
        if t in (7,11,12):
            width={7:1,11:4,12:8}[t]; n=self.num('i'); b=self.exact(width*n)
            if not keep or t==7:return None
            return struct.unpack('>'+('i' if t==11 else 'q')*n,b)
        if t==9:
            child=self.num('B');n=self.num('i')
            if n<0 or n>1_000_000 or (n>0 and child==0):raise BadWorld('invalid NBT list')
            if not keep:
                for _ in range(n): self.val(child,depth+1,False)
                return None
            return [self.val(child,depth+1,True) for _ in range(n)]
        if t==10:
            out={}
            while (child:=self.num('B'))!=0:
                key=self.string()
                # These subtrees need not even be materialized for this check.
                allowed=keep and key not in ('block_entities','entities','Items','items','Player','player','structures','PostProcessing','carving_mask','block_ticks','fluid_ticks','biomes','BlockLight','SkyLight')
                value=self.val(child,depth+1,allowed)
                if allowed:out[key]=value
            return out if keep else None
        raise BadWorld('unsupported NBT tag')
    def root(self):
        if self.num('B')!=10:raise BadWorld('unexpected NBT root')
        self.string();return self.val(10)

def inflate(data,mode):
    if mode==3:return data
    if mode not in (1,2):raise BadWorld(f'unsupported chunk compression {mode}')
    z=zlib.decompressobj(31 if mode==1 else 15); out=z.decompress(data,MAX_NBT+1)
    if len(out)>MAX_NBT or not z.eof:raise BadWorld('chunk over limit or incomplete')
    return out

def spawn(data):
    root=NBT(inflate(data,1)).root().get('Data',{})
    for key in ('respawn','spawn','RespawnData','respawn_data'):
        v=root.get(key)
        if isinstance(v,dict):
            inner=v.get('pos',v.get('global_pos',v))
            if isinstance(inner,dict):
                dim=inner.get('dimension',v.get('dimension','minecraft:overworld')); pos=inner.get('pos',inner.get('position'))
            else:dim=v.get('dimension','minecraft:overworld');pos=inner
            if dim in ('minecraft:overworld','minecraft:the_nether','minecraft:the_end') and isinstance(pos,(list,tuple)) and len(pos)==3 and all(isinstance(n,int) for n in pos):return dim,tuple(pos)
    if all(isinstance(root.get(k),int) for k in ('SpawnX','SpawnY','SpawnZ')):return 'minecraft:overworld',tuple(root[k] for k in ('SpawnX','SpawnY','SpawnZ'))
    def describe(v, depth=0):
        if depth>3:return type(v).__name__
        if isinstance(v,dict):return {k:describe(x,depth+1) for k,x in v.items() if k in ('dimension','dimension_id','pos','position','global_pos','x','y','z','yaw','pitch','block_pos')}
        if isinstance(v,(list,tuple)):return [describe(x,depth+1) for x in v[:3]]
        return v if isinstance(v,(int,float)) or (isinstance(v,str) and v.startswith('minecraft:') and len(v)<60) else type(v).__name__
    print('UNRECOGNIZED_SPAWN_FIELDS '+json.dumps({k:describe(v) for k,v in root.items() if k in ('spawn','respawn','RespawnData','respawn_data','SpawnX','SpawnY','SpawnZ')}))
    raise BadWorld('overworld respawn coordinates unknown')

def region(f, rx, rz, bounds, center, radius):
    header=f.read(4096)
    if len(header)!=4096:raise BadWorld('region sector table missing')
    count=0; found=[]; unsupported=0
    for cz in range(max(rz*32,bounds[2]), min(rz*32+31,bounds[3])+1):
        for cx in range(max(rx*32,bounds[0]),min(rx*32+31,bounds[1])+1):
            k=4*((cx&31)+(cz&31)*32)
            sector=int.from_bytes(header[k:k+3],'big'); sectors=header[k+3]
            if not sector or not sectors: continue
            f.seek(sector*4096)
            h=f.read(5)
            if len(h)!=5:raise BadWorld('region chunk header truncated')
            n=int.from_bytes(h[:4],'big'); mode=h[4]
            if mode not in (1,2,3):unsupported+=1; continue
            if not (1<n<min(16*1024*1024,4096*sectors-3)):raise BadWorld('invalid chunk payload length')
            blob=f.read(n-1)
            if len(blob)!=n-1:raise BadWorld('truncated region chunk')
            chunk=NBT(inflate(blob,mode)).root(); count+=1
            for section in chunk.get('sections',[]):
                block=section.get('block_states',{}); palette=block.get('palette',[])
                names=[x if isinstance(x,str) else x.get('Name') if isinstance(x,dict) else None for x in palette]
                helpful={i:name for i,name in enumerate(names) if name in IDS}
                if not helpful:continue
                longs=block.get('data',()); bits=max(4,(len(palette)-1).bit_length()); per=64//bits;mask=(1<<bits)-1
                for i in range(4096):
                    if len(palette)==1: j=0
                    elif i//per<len(longs):j=(longs[i//per]>>(bits*(i%per)))&mask
                    else:raise BadWorld('invalid palette length')
                    if j in helpful:
                        x=cx*16+(i&15); y=section['Y']*16+(i>>8); z=cz*16+((i>>4)&15)
                        if (x-center[0])**2+(z-center[2])**2<=radius**2:found.append((helpful[j],x,y,z))
    return count, unsupported, found

def run(archive, world, radius):
    assert 8<=radius<=128
    with tarfile.open(archive,mode='r:') as tar:
        level=next((m for m in tar.getmembers() if str(PurePosixPath(m.name))==world+'/level.dat' and m.isfile()),None)
        if not level or level.size>MAX_NBT:raise BadWorld('level.dat not found in authorized snapshot')
        dim,center=spawn(tar.extractfile(level).read())
        folder=dim.split(':')[1]; region_path=world+'/dimensions/minecraft/'+folder+'/region'
        legacy_path=world+{'overworld':'/region','the_nether':'/DIM-1/region','the_end':'/DIM1/region'}[folder]
        members={}
        for member in tar.getmembers():
            name=str(PurePosixPath(member.name))
            if member.isfile() and any(re.fullmatch(re.escape(root)+r'/r\.-?\d+\.-?\d+\.mca',name) for root in (region_path,legacy_path)):members[name]=member
        bounds=((center[0]-radius)//16,(center[0]+radius)//16,(center[2]-radius)//16,(center[2]+radius)//16)
        count=unsupported=0;found=[]
        for rz in range(bounds[2]//32,bounds[3]//32+1):
            for rx in range(bounds[0]//32,bounds[1]//32+1):
                f=members.get(f'{region_path}/r.{rx}.{rz}.mca') or members.get(f'{legacy_path}/r.{rx}.{rz}.mca')
                if f:
                    c,u,more=region(tar.extractfile(f),rx,rz,bounds,center,radius);count+=c;unsupported+=u;found.extend(more)
        print(json.dumps({'dimension':dim,'snapshot_scan_radius':radius,'chunks_read':count,'unsupported_chunks':unsupported,
            'spawn':center,'service_blocks':sorted(set(found))},ensure_ascii=False))

p=argparse.ArgumentParser(description=__doc__);p.add_argument('archive');p.add_argument('world');p.add_argument('--radius',type=int,default=128);a=p.parse_args()
if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,80}',a.world) or a.world in ('..','.') or not 8<=a.radius<=128:raise SystemExit('world or radius not in scope')
run(a.archive,a.world,a.radius)
