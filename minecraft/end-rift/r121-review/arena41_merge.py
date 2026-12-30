"""LAB ONLY: build exact R41 migration artifacts from a verified production backup.
Only signed 45,918 cell CAS writes; preserve other NBT/regions, no live operations.
"""
from pathlib import Path
import copy,hashlib,io,zlib,gzip,json,collections,struct,sys,nbtlib
if len(sys.argv)!=5:raise SystemExit('usage: script verified_backup plan native_forward output')
backup,plan,native=map(lambda x:Path(x).resolve(strict=True),sys.argv[1:4])
out=Path(sys.argv[4]).resolve();out.mkdir(exist_ok=False)
assert not out.is_relative_to(backup) and not out.is_relative_to(native)
def h(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
proof=json.loads((backup/'BACKUP-PROOF.json').read_text())
for name,sha in proof['backupSha256'].items():assert h(backup/name)==sha,name
planSha=h(plan/'cells.tsv');expected=45919 if planSha=='684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840' else 45918
assert planSha in ('16d34df43d53144b4c28f856b97882fec2f512b39875b2807decdc255d1fc8f2','684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840')
assert (native/'forward.ok').read_text().strip()==f'ARENA41_CAS_PASS cells={expected} reverse=false'
if expected==45919:
 assert (plan/'cells.tsv').read_bytes().splitlines()[-1]==b'2048\t72\t2048\tminecraft:deepslate_tiles\tminecraft:air\towner_approved_clear_old_core'

region=Path('CopiMine/dimensions/minecraft/overworld/region')
MASK=collections.defaultdict(dict)
for line in (plan/'cells.tsv').read_text(encoding='ascii').splitlines():
 if not line or line.startswith('#'):continue
 a=line.split('\t');x,y,z=map(int,a[:3]);assert max(abs(x-2048),abs(z-2048))<=41 and 70<=y<=127
 key=(x//16,z//16);p=(x,y,z);assert p not in MASK[key];MASK[key][p]=tuple(a[3:5])
assert sum(map(len,MASK.values()))==expected
def entry(data,cx,cz):
 i=4*((cx%32)+(cz%32)*32);start=int.from_bytes(data[i:i+3],'big')*4096;size=data[i+3]
 if start==0:return None
 assert size>0 and start+size*4096<=len(data)
 length=int.from_bytes(data[start:start+4],'big');method=data[start+4];assert 0<length<=size*4096-4 and method in (1,2,3),'unsupported/invalid external chunk'
 raw=data[start+5:start+4+length]
 tag=nbtlib.File.parse(io.BytesIO({1:gzip.decompress,2:zlib.decompress,3:lambda x:x}[method](raw)))
 assert (int(tag['xPos']),int(tag['zPos']))==(cx,cz)
 return tag
def key(entry):
 if isinstance(entry,nbtlib.String):return str(entry)
 if set(entry.keys())=={''}:return str(entry[''])
 assert set(entry.keys()) in ({'Name'},{'Name','Properties'},{'id'},{'id','properties'}),tuple(entry.keys())
 props=entry.get('Properties',entry.get('properties',{}));name=entry.get('Name',entry.get('id'))
 return str(name)+('['+','.join(str(k)+'='+str(props[k]) for k in sorted(props))+']' if props else '')
AIR=nbtlib.Compound({'Name':nbtlib.String('minecraft:air')})
def section_entries(s):
 if s is None or 'block_states' not in s:return [AIR]*4096
 st=s['block_states'];p=st['palette'];assert 0<len(p)<=4096
 if len(p)==1:return [p[0]]*4096
 bits=max(4,(len(p)-1).bit_length());width=64//bits
 a=st['data'];assert len(a)==(4096+width-1)//width
 return [p[(int(a[i//width])>>((i%width)*bits))&((1<<bits)-1)] for i in range(4096)]
def section_dict(tag):
 s={int(v['Y']):v for v in tag['sections']};assert len(s)==len(tag['sections'])
 return s
def idx(x,y,z):return (y%16)*256+(z%16)*16+x%16
def state(s,x,y,z):return section_entries(s.get(y//16))[idx(x,y,z)]
def encode(values):
 palette=[];pmap={};indices=[]
 for e in values:
  k=key(e)
  if k not in pmap:pmap[k]=len(palette);palette.append(k)
  indices.append(pmap[k])
 def form(k):
  if '[' not in k:return nbtlib.Compound({'':nbtlib.String(k)})
  name,rest=k.split('[',1);props=nbtlib.Compound({a.split('=',1)[0]:nbtlib.String(a.split('=',1)[1]) for a in rest[:-1].split(',')})
  return nbtlib.Compound({'id':nbtlib.String(name),'properties':props})
 if any('[' in k for k in palette):p=nbtlib.List[nbtlib.Compound]([form(k) for k in palette])
 else:p=nbtlib.List[nbtlib.String]([nbtlib.String(k) for k in palette])
 result=nbtlib.Compound({'palette':p})
 if len(palette)>1:
  bits=max(4,(len(palette)-1).bit_length());width=64//bits
  a=[0]*((4096+width-1)//width)
  for i,v in enumerate(indices):a[i//width]|=v<<((i%width)*bits)
  a=[v if v<1<<63 else v-(1<<64) for v in a]
  result['data']=nbtlib.LongArray(a)
 return result
def canon(v):
 # Native registry parser stores axis=y omitted in older ordinary authored lights.
 if v in ('minecraft:pearlescent_froglight','minecraft:ochre_froglight','minecraft:verdant_froglight'):return v+'[axis=y]'
 return v
def nbt_bytes(tag):
 s=io.BytesIO();tag.write(s);return s.getvalue()
def equal(a,b):return nbt_bytes(nbtlib.File({'value':a}))==nbt_bytes(nbtlib.File({'value':b}))
def ensure_no_pending(original,positions):
 for namespace in ('block_entities','block_ticks','fluid_ticks'):
  for obj in original.get(namespace,[]):
   if not all(k in obj for k in ('x','y','z')):raise AssertionError(('unrecognized owned coordinate tag',namespace))
   pos=tuple(int(obj[k]) for k in ('x','y','z'))
   assert pos not in positions,('pending block entity/tick conflict',namespace,pos)
 # PostProcessing stores packed local offsets. Preserve all records, refuse edits on queued cells.
 y0=int(original['yPos'])
 for i,arr in enumerate(original.get('PostProcessing',[])):
  for packed in arr:
   v=int(packed)&65535
   p=(int(original['xPos'])*16+(v&15),(y0+i)*16+((v>>4)&15),int(original['zPos'])*16+((v>>8)&15))
   assert p not in positions,('pending postprocess',p)
# Heightmaps may depend on removed/added cells; native after is usable only if the
# full chunk semantic block states equal exact per-cell patch. Otherwise omit the
# stale heightmap and require independent native recomputation on merged clone.
patch_count=0;sections_changed=0;chunk_count=0;map_copy=0;map_recompute=0;report={}
for rx,rz in sorted({(x//32,z//32) for x,z in MASK}):
 name=region/f'r.{rx}.{rz}.mca';base=(backup/name).read_bytes();template=(native/name).read_bytes()
 assert len(base)%4096==0 and len(base)>=8192
 data=bytearray(base)
 for (cx,cz),positions in sorted(MASK.items()):
  if (cx//32,cz//32)!=(rx,rz):continue
  old=entry(base,cx,cz);after=entry(template,cx,cz);assert old is not None and after is not None
  ensure_no_pending(old,positions)
  assert int(old['DataVersion'])==int(after['DataVersion'])
  olds=section_dict(old);afters=section_dict(after);working=copy.deepcopy(old);works=section_dict(working)
  touched={y//16 for x,y,z in positions}
  assert touched<=set(olds) and touched<=set(afters)
  for sy in sorted(touched):
   values=list(section_entries(olds[sy]));target=section_entries(afters[sy]);new=list(values)
   for pos,(prior,desired) in positions.items():
    x,y,z=pos
    if y//16!=sy:continue
    i=idx(x,y,z)
    assert canon(key(values[i]))==canon(prior),('before block mismatch',pos,key(values[i]),prior)
    assert canon(key(target[i]))==canon(desired),('native after mismatch',pos,key(target[i]),desired)
    assert canon(prior)!=canon(desired),'unnecessary plan edit'
    new[i]=target[i];patch_count+=1
   # Compare every cell inside this repacked section; exact non-mask semantics and NBT entry preserved.
   works[sy]['block_states']=encode(new)
   decoded=section_entries(works[sy]);assert len(decoded)==4096 and all(key(a)==key(b) for a,b in zip(decoded,new))
   actual_diff={i for i,(before,after_cell) in enumerate(zip(values,decoded)) if key(before)!=key(after_cell)}
   assert actual_diff=={idx(*p) for p in positions if p[1]//16==sy},('unexpected changed block',cx,cz,sy)
   sections_changed+=1
  # Ensure template's Heightmaps refer to precisely the merged block geometry.
  # Native unrelated normal random-tick differences are never copied.
  same=all(all(canon(key(a))==canon(key(b)) for a,b in zip(section_entries(works.get(sy)),section_entries(afters.get(sy)))) for sy in set(works)|set(afters))
  if same and 'Heightmaps' in after:
   working['Heightmaps']=copy.deepcopy(after['Heightmaps']);map_copy+=1
  else:
   working.pop('Heightmaps',None);map_recompute+=1
  working['isLightOn']=nbtlib.Byte(0)
  for s in working['sections']:
   s.pop('BlockLight',None);s.pop('SkyLight',None)
  # Verify all remaining tag values, especially foreign block entities,
  # structure references, biomes/ticks, inhabited time, and chunk status.
  ignore={'sections','Heightmaps','isLightOn'}
  assert set(old)-ignore==set(working)-ignore
  assert all(equal(old[k],working[k]) for k in set(old)-ignore)
  for sy in olds:
   ignore_section={'block_states','BlockLight','SkyLight'}
   assert set(olds[sy])-ignore_section==set(works[sy])-ignore_section
   assert all(equal(olds[sy][k],works[sy][k]) for k in set(olds[sy])-ignore_section)
   if sy not in touched and 'block_states' in olds[sy]:assert equal(olds[sy]['block_states'],works[sy]['block_states'])
  raw=zlib.compress(nbt_bytes(working),9)
  record=struct.pack('>I',len(raw)+1)+b'\x02'+raw
  sectors=(len(record)+4095)//4096;assert 0<sectors<256
  off=len(data)//4096;assert off<2**24
  data.extend(record);data.extend(bytes(sectors*4096-len(record)))
  header=4*((cx%32)+(cz%32)*32)
  data[header:header+4]=off.to_bytes(3,'big')+bytes([sectors])
  check=entry(data,cx,cz)
  assert nbt_bytes(check)==nbt_bytes(working),'unexpected serialized chunk difference'
  chunk_count+=1
 # Preserve all original sectors, timestamp table and all unmodified location headers.
 assert data[4096:len(base)]==base[4096:]
 for i in range(1024):
  cx=32*rx+(i%32);cz=32*rz+(i//32)
  if (cx,cz) not in MASK:assert data[i*4:i*4+4]==base[i*4:i*4+4]
 target=out/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
 report[str(name).replace('\\','/')]={'before':h(backup/name),'after':h(target)}
 print('REGION',name.name,'bytes',len(base),'->',len(data))
assert patch_count==expected
# Config before hashes taken from verified exact backup. Old signed master files retained.
for f in sorted((plan/'after').rglob('*')):
 if not f.is_file():continue
 rel=Path('config/copimine')/f.relative_to(plan/'after')
 a=backup/rel;b=out/rel;b.parent.mkdir(parents=True,exist_ok=True);b.write_bytes(f.read_bytes())
 report[str(rel).replace('\\','/')]={'before':h(a) if a.exists() else None,'after':h(b)}
route=Path('CopiMine/data/copimine-dungeon-route/route.properties');a=backup/route;b=out/route;b.parent.mkdir(parents=True,exist_ok=True)
data=a.read_bytes();assert data.count(b'radius=34\n')==1
b.write_bytes(data.replace(b'radius=34\n',b'radius=41\n'))
report[str(route).replace('\\','/')]={'before':h(a),'after':h(b)}
# The sanctioned old attempt reset must be produced by native command separately.
proven={'cells':patch_count,'chunks':chunk_count,'changedSections':sections_changed,'heightmapsNativeCopied':map_copy,'heightmapsNeedRecompute':map_recompute,'planSha256':h(plan/'cells.tsv'),'backupProofSha256':h(backup/'BACKUP-PROOF.json'),'files':report,'protectedDataUnchanged':True,'ownerApprovedCenterClear':expected==45919}
(out/'CAS-PROOF.json').write_text(json.dumps(proven,indent=2))
print('CAS_MERGE_PASS',json.dumps({k:v for k,v in proven.items() if k!='files'}),out)
