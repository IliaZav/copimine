import sys,struct,zipfile,hashlib,pathlib
base=pathlib.Path(sys.argv[1]); target=pathlib.Path(sys.argv[2]); output=pathlib.Path(sys.argv[3]); H=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def read_map(path):
 raw=path.read_bytes(); z=zipfile.ZipFile(path); infos=z.infolist(); assert len(infos)==len({i.filename for i in infos}); ordered=sorted(infos,key=lambda i:i.header_offset); seg={i.filename:(i.header_offset, (ordered[k+1].header_offset if k+1<len(ordered) else z.start_dir)) for k,i in enumerate(ordered)}
 cdata={}; off=z.start_dir
 for i in infos:
  assert raw[off:off+4]==b'PK\x01\x02'; a,b,c=struct.unpack_from('<HHH',raw,off+28); end=off+46+a+b+c;cdata[i.filename]=raw[off:end];off=end
 assert raw[off:off+4]==b'PK\x05\x06';return raw,z,infos,seg,cdata
b,bz,bi,bseg,bc=read_map(base);t,tz,ti,tseg,tc=read_map(target);C=[];count=0
with output.open('xb') as f:
 for info in ti:
  n=info.filename; offset=f.tell()
  if n in bseg and bz.read(n)==tz.read(n): raw,seg,central=b,bseg,bc;count+=1
  else:raw,seg,central=t,tseg,tc
  lo,hi=seg[n];f.write(raw[lo:hi]);c=bytearray(central[n]);assert offset<2**32;struct.pack_into('<I',c,42,offset);C.append(c)
 start=f.tell()
 for c in C:f.write(c)
 size=f.tell()-start;comment=tz.comment;assert len(C)<65535;f.write(struct.pack('<4s4H2IH',b'PK\x05\x06',0,0,len(C),len(C),size,start,len(comment)));f.write(comment)
with zipfile.ZipFile(output) as o:
 assert o.namelist()==tz.namelist();assert o.testzip() is None
 assert all(o.read(i.filename)==tz.read(i.filename) for i in ti)
print('PAYLOAD_IDENTICAL',len(ti),'raw unchanged reused',count,'size',output.stat().st_size,'SHA',H(output),'oldSHA',H(target))
