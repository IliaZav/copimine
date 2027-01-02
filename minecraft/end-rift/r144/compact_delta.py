"""Lossless two-entry update, preserving original ZIP metadata and compressed payloads."""
import base64,hashlib,json,pathlib,struct,sys,zipfile
def digest(b):return hashlib.sha256(b).hexdigest()
def zm(path):
 b=path.read_bytes()
 with zipfile.ZipFile(path) as z:
  a=z.infolist(); start=z.start_dir; end=start; records={}
  order=sorted(a,key=lambda i:i.header_offset)
  for i in a:
   assert b[end:end+4]==b'PK\x01\x02'
   n,x,c=struct.unpack_from('<HHH',b,end+28); nxt=end+46+n+x+c
   records[i.filename]=b[end:nxt]; end=nxt
  assert b[end:end+4]==b'PK\x05\x06'; assert len(a)==len(records)
  seg={i.filename:b[i.header_offset:(order[k+1].header_offset if k+1<len(order) else start)] for k,i in enumerate(order)}
  return b,seg,records,[i.filename for i in a],z.comment
def make(base,target,out):
 b,bs,bc,bo,bcomment=zm(base); t,ts,tc,to,tcomment=zm(target)
 assert bo==to and bcomment==tcomment and list(bs)==list(ts)
 changes={}
 for n in bo:
  if bs[n]!=ts[n]:
   changes[n]=[base64.b64encode(ts[n]).decode(),base64.b64encode(tc[n]).decode()]
 assert len(changes)==2,changes.keys()
 data={'base':digest(b),'target':digest(t),'changes':changes,'comment':base64.b64encode(tcomment).decode()}
 out.write_text(json.dumps(data,separators=(',',':')))
def apply(base,patch,out):
 p=json.loads(patch.read_text(encoding='utf-8-sig')); b,bs,bc,bo,comment=zm(base); assert digest(b)==p['base']
 changes=p['changes']; assert changes.keys()<=bs.keys()
 centr=[]
 with out.open('xb') as f:
  for n in bo:
   local,central=(map(base64.b64decode,changes[n]) if n in changes else (bs[n],bc[n]))
   c=bytearray(central); struct.pack_into('<I',c,42,f.tell());centr.append(c);f.write(local)
  start=f.tell()
  for c in centr:f.write(c)
  size=f.tell()-start; comment=base64.b64decode(p['comment'])
  f.write(struct.pack('<4s4H2IH',b'PK\x05\x06',0,0,len(centr),len(centr),size,start,len(comment)));f.write(comment)
 assert digest(out.read_bytes())==p['target']
 with zipfile.ZipFile(out) as z:assert z.testzip() is None
 print('EXACT_REBUILT',p['target'],out.stat().st_size)
if __name__=='__main__':
 op=sys.argv[1]; paths=[pathlib.Path(x) for x in sys.argv[2:]]
 {'make':make,'apply':apply}[op](*paths)
