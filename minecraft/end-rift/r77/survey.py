import nbtlib,zlib,io,pathlib,numpy as np,collections
d=next(pathlib.Path("map74").rglob("region"))
m=np.full((96,160,256),'?',object)
for file in d.glob('*.mca'):
 f=file.read_bytes()
 for i in range(1024):
  x=(int(file.name[2])*32+i%32-118)*16
  z=(int(file.name[4])*32+i//32-123)*16
  if not 0<=x<256 or not 0<=z<160:continue
  j=int.from_bytes(f[4*i:4*i+3])*4096
  if not j:continue
  n=int.from_bytes(f[j:j+4])
  a=nbtlib.File.parse(io.BytesIO(zlib.decompress(f[j+5:j+4+n])))
  for t in a['block_entities']:
   if 60<=t['y']<150:print('tile',str(t['id']),*[int(t[k]) for k in 'xyz'])
  for b in a['sections']:
   y=int(b['Y'])*16-48
   if not 0<=y<96:continue
   p=b['block_states']
   arr=np.array([str(k if isinstance(k,str) else k.get('Name',k.get('',k.get('id',str(k))))).split(':')[-1] for k in p['palette']],object)
   v=arr[0]
   if len(arr)>1:
    bits=max(4,(len(arr)-1).bit_length())
    idx=(np.array(p['data'],np.uint64)[:,None]>>np.arange(64//bits,dtype=np.uint64)*bits)&((1<<bits)-1)
    v=arr[idx.ravel()[:4096]].reshape(16,16,16)
   m[y:y+16,z:z+16,x:x+16]=v
np.save('map74/base.npy',m)
for y in [65,68,70,71,72,73,75,78,82,86,92,98,105,110,112,118,123,128]:
 print(y,collections.Counter(m[y-48,10:151,90:232].ravel()).most_common(8))
