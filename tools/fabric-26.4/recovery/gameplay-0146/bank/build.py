#!/usr/bin/env python3
"""Deterministic, strictly scoped CopiMine Fabric bank overlay; no deploy."""
import argparse,hashlib,json,os,subprocess,tempfile,zipfile
from pathlib import Path
p=argparse.ArgumentParser()
p.add_argument('base',type=Path);p.add_argument('runtime',type=Path);p.add_argument('output',type=Path)
p.add_argument('--manifest',type=Path,required=True)
a=p.parse_args()
root=Path(__file__).resolve().parent
sha=lambda x:hashlib.sha256(x).hexdigest()
pin='c5f3c7f1685cc016c98f03f8ee87df0c90a953b542afcf633bec72b467e8a663'
assert sha(a.base.read_bytes())==pin, 'Incorrect source artifact'
assert not a.output.exists() and not a.manifest.exists()
classes={'me/copimine/fabric/PlayerMenu','me/copimine/fabric/ServiceScreen','me/copimine/fabric/economy/Delivery','me/copimine/fabric/economy/EconomyModule'}
src=list(sorted((root/'src').rglob('*.java')))
assert {x.relative_to(root/'src').with_suffix('').as_posix() for x in src}==classes
with tempfile.TemporaryDirectory() as d:
 d=Path(d)
 libs=list(sorted((a.runtime/'libraries').rglob('*.jar')))+[a.runtime/'client.jar']
 subprocess.run([str(a.runtime/'jdk/bin/javac'),'-J-XX:ActiveProcessorCount=2','--release','25','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,[a.base,*libs])),'-d',str(d),*map(str,src)],check=True)
 patch={f.relative_to(d).as_posix():f.read_bytes() for f in d.rglob('*.class')}
 assert all(x[:-6].split('$')[0] in classes for x in patch)
 with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.output,'x',zipfile.ZIP_DEFLATED) as out:
  names=z.namelist()
  assert len(names)==len(set(names))
  assert set(patch).issubset(names),'Unexpected added compiled class'
  keep={x+'.class' for x in ('me/copimine/fabric/PlayerMenu$Action','me/copimine/fabric/PlayerMenu$Page',
      'me/copimine/fabric/ServiceScreen','me/copimine/fabric/economy/Delivery','me/copimine/fabric/economy/EconomyModule',
      'me/copimine/fabric/economy/EconomyModule$1')}
  assert keep.issubset(patch)
  # Line-number shifts also recompile unchanged nested types. Require bytecode/method
  # parity before discarding them and retaining the original bytes instead.
  javap=str(a.runtime/'jdk/bin/javap')
  for path,new in patch.items():
   if path in keep or new==z.read(path):continue
   with tempfile.TemporaryDirectory() as jd:
    left,right=Path(jd)/'old.class',Path(jd)/'new.class'
    left.write_bytes(z.read(path));right.write_bytes(new)
    def code(f):
     return subprocess.check_output([javap,'-c','-p','-s',str(f)],text=True)
    assert code(left)==code(right),f'Unscoped behavior change: {path}'
  patch={k:v for k,v in patch.items() if k in keep}
  meta=json.loads(z.read('fabric.mod.json'))
  assert meta['version']=='0.14.5+26.4'
  meta['version']='0.14.6+26.4'
  patch['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
  diff={}
  for n in names:
   old=z.read(n);new=patch.get(n,old)
   if old!=new:diff[n]={'before':sha(old),'after':sha(new)}
   info=zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0))
   info.compress_type=zipfile.ZIP_DEFLATED
   info.external_attr=0o644<<16
   out.writestr(info,new,compresslevel=9)
 with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.output) as out:
  assert out.testzip() is None
  assert z.namelist()==out.namelist()
  for n in ('ArNote','ArLedger','BankTransfers','ShopModule'):
   path='me/copimine/fabric/economy/'+n+'.class'
   assert z.read(path)==out.read(path)
   assert path not in diff
  assert z.read('me/copimine/fabric/mixin/OreDropMixin.class')==out.read('me/copimine/fabric/mixin/OreDropMixin.class')
 a.manifest.write_text(json.dumps({'baseSha':pin,'jarSha':sha(a.output.read_bytes()),'changed':diff,'unchanged':len(names)-len(diff)},indent=2)+'\n')
 print('AR_CIRCULATION_BUILD',sha(a.output.read_bytes()),len(diff),'changed')
