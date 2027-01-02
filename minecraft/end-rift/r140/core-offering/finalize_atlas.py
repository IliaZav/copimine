"""Relink only the dedicated core textures into 26.4's item atlas. Every other content byte stays identical."""
from pathlib import Path
import copy,hashlib,zipfile,sys,json,os,zlib,struct
from core_art import assets,ROOT
src,final=map(Path,sys.argv[1:]);out=final.with_suffix('.tmp')
def png_content(data):
 assert data[:8]==b"\x89PNG\r\n\x1a\n";at=8;rows=b"";hdr=None
 while at<len(data):
  n=struct.unpack(">I",data[at:at+4])[0];typ=data[at+4:at+8];v=data[at+8:at+8+n]
  if typ==b"IHDR":hdr=v
  if typ==b"IDAT":rows+=v
  at+=12+n
 return hdr,zlib.decompress(rows)
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert sha(src)=="9bd46f977a0448d74efce6d702213419e3acfe54d1bec747fae7d8fe6152b140"
assets()
with zipfile.ZipFile(src) as z, zipfile.ZipFile(out,'w') as new:
 count=0
 for old in z.infolist():
  name=old.filename; info=copy.copy(old);data=z.read(old)
  if name.startswith('assets/copimine/textures/core/'):
   name=name.replace('/textures/core/','/textures/item/core/');assert png_content(data)==png_content((ROOT/name).read_bytes());info.filename=name;count+=1
  if name in ['assets/copimine/models/item/awakened_core.json','assets/copimine/models/item/slumbering_core.json']:
   data=data.replace(b'copimine:core/',b'copimine:item/core/');assert json.loads(data)==json.loads((ROOT/name).read_bytes());count+=1
  new.writestr(info,data)
 new.comment=z.comment
 assert count==10
with zipfile.ZipFile(out) as z:
 assert z.testzip() is None
 for name in ['awakened_core','slumbering_core']:
  model=json.loads(z.read('assets/copimine/models/item/'+name+'.json'))
  for ident in model['textures'].values():
   assert ident.startswith('copimine:item/core/')
   assert z.read('assets/copimine/textures/'+ident.split(':')[1]+'.png').startswith(b'\x89PNG')
os.replace(out,final);print('OFFER_RELEASE',sha(final),'localized atlas tested',flush=True)
