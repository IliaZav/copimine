import argparse,hashlib,json,zipfile
from pathlib import Path
BASE_SHA='5d126925a43ad62821e7f611d849ad0613a58cd948587bdf1ecb861debdb056a'
def sha(p):
 with open(p,'rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def append_only(old,new,dest):
 if old==new:return
 assert type(old)==type(new)==type(dest)
 if isinstance(old,dict):
  assert old.keys()==new.keys(),('metadata keys',old.keys(),new.keys())
  for k in old:append_only(old[k],new[k],dest[k])
 elif isinstance(old,list):
  assert new[:len(old)]==old,('list changed',old,new)
  for val in new[len(old):]:
   if val not in dest:dest.append(val)
 else:raise AssertionError(('metadata scalar',old,new))
def main():
 p=argparse.ArgumentParser();p.add_argument('--base',required=True,type=Path);p.add_argument('--out',required=True,type=Path);p.add_argument('--patch',nargs=2,action='append',required=True);a=p.parse_args();assert sha(a.base)==BASE_SHA;assert not a.out.exists()
 with zipfile.ZipFile(a.base) as z:
  bi={i.filename:i for i in z.infolist()};assert len(bi)==len(z.infolist());base={n:z.read(n) for n in bi};merged=dict(base);info=dict(bi);owner={};fm=json.loads(base['fabric.mod.json']);fm2=json.loads(base['fabric.mod.json'])
  for path,digest in a.patch:
   assert sha(path)==digest,(path,sha(path));changes=[]
   with zipfile.ZipFile(path) as patch:
    pi={i.filename:i for i in patch.infolist()};assert len(pi)==len(patch.infolist());assert bi.keys()<=pi.keys(),('deletions',bi.keys()-pi.keys());assert patch.testzip() is None
    for n,zi in pi.items():
     data=patch.read(n)
     if base.get(n)==data:continue
     changes.append(n)
     if n=='fabric.mod.json':
      new=json.loads(data);assert {k:v for k,v in fm.items() if k not in ('mixins','entrypoints')}=={k:v for k,v in new.items() if k not in ('mixins','entrypoints')}
      append_only(fm['mixins'],new['mixins'],fm2['mixins']);append_only(fm['entrypoints'],new['entrypoints'],fm2['entrypoints']);continue
     assert n not in owner or merged[n]==data,('conflict',n,owner.get(n),path);owner[n]=path;merged[n]=data;info[n]=zi
   print('PATCH',Path(path).name,len(changes),json.dumps(changes),flush=True)
  if fm!=fm2:merged['fabric.mod.json']=(json.dumps(fm2,indent=2,ensure_ascii=False)+'\n').encode()
  with zipfile.ZipFile(a.out,'w') as w:
   for n,data in merged.items():w.writestr(info[n],data)
  with zipfile.ZipFile(a.out) as w:assert len(w.infolist())==len(merged);assert all(w.read(n)==data for n,data in merged.items());assert w.testzip() is None
  diff=sorted(n for n,v in merged.items() if base.get(n)!=v);report={'base_sha':BASE_SHA,'sha256':sha(a.out),'size':a.out.stat().st_size,'changed':diff,'entries':len(merged),'patches':a.patch};a.out.with_suffix('.integration.json').write_text(json.dumps(report,indent=2));print('COMBINED',report['sha256'],report['size'],'ENTRIES',report['entries'],'DIFF',len(diff))
if __name__=='__main__':main()
