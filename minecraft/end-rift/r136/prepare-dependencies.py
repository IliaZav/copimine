"""Extract exact locally supplied Grim nested compile deps into a fresh dir; no downloads."""
import argparse,pathlib,zipfile,io,hashlib
p=argparse.ArgumentParser();p.add_argument('--grim',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
assert hashlib.file_digest(a.grim.open('rb'),'sha256').hexdigest()=='22dde5fb2564812be660f3c9e5007c8902d83f0e04fd8bb0ee9abe4caa4ed768'
a.out.mkdir(parents=True,exist_ok=False)
def walk(z):
 for n in z.namelist():
  if n.endswith('.jar'):
   data=z.read(n); name=pathlib.PurePosixPath(n).name; dest=a.out/name
   if not dest.exists():dest.write_bytes(data)
   with zipfile.ZipFile(io.BytesIO(data)) as child:walk(child)
with zipfile.ZipFile(a.grim) as z:walk(z)
print('Pinned dependencies extracted',len(list(a.out.glob('*.jar'))))