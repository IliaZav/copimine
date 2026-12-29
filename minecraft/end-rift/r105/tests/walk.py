from pathlib import Path
import collections
import sys
for test in sys.argv[1:] or ['live105D']:
    d=Path(test)/'CopiMine/dimensions/minecraft/overworld/region'
    import nbtlib,zlib,io,pathlib,numpy as np,collections

    m=np.full((96,160,256),'?',object)
    for file in d.glob('r.[34].[34].mca'):
     f=file.read_bytes()
     for i in range(1024):
      x=(int(file.name[2])*32+i%32-118)*16
      z=(int(file.name[4])*32+i//32-123)*16
      if not 0<=x<256 or not 0<=z<160:continue
      j=int.from_bytes(f[4*i:4*i+3])*4096
      if not j:continue
      n=int.from_bytes(f[j:j+4])
      a=nbtlib.File.parse(io.BytesIO(zlib.decompress(f[j+5:j+4+n])))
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
    def block(x,y,z):
        return m[y-48,z-1968,x-1888]
    def open_air(b):return b in ('air','light','heavy_weighted_pressure_plate','end_portal')
    def space(x,z):
        return 1928<=x<=2124 and 1998<=z<=2098 and open_air(block(x,72,z)) and open_air(block(x,73,z)) and block(x,71,z) not in ('air','light','?','water','lava')
    def steps(start,end):
        seen={start:0}
        queue=collections.deque([start])
        assert space(*start),(start,block(*[start[0],72,start[1]]))
        while queue:
            x,z=queue.popleft()
            if (x,z)==end:return seen[x,z]
            for p in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                if p not in seen and space(*p):
                    seen[p]=seen[x,z]+1
                    queue.append(p)
        raise AssertionError((start,end,len(seen),min(seen),max(seen)))
    print(test,steps((2056,2048),(2113,2048)),block(2116,72,2048))
    assert all(block(x,72,z)=='end_portal' for x in range(2115,2118) for z in range(2047,2050))
    assert all(block(2106,y,z)=='air' for y in range(72,79) for z in range(2046,2051))
print('ROUTE_WALK PASS saved gate open; 9 portal blocks; 2-high path to rim')
