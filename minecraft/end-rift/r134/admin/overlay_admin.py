"""Merge only tested admin entries into another R133-based candidate; reject overlaps."""
from pathlib import Path
import argparse,hashlib,zipfile
BASE='42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f'
ADMIN='f02cd98e5e646e2a13712c0fbacbbf8ec390e22e12455cde476c9700a6358597'
CHANGED={
'me/copimine/client/DeskReceiver.class',
'me/copimine/client/admin/AdminHubScreen$View.class',
'me/copimine/client/admin/AdminHubScreen.class',
'me/copimine/fabric/RiftClient.class',
'me/copimine/fabric/admin/AdminModule.class',
'me/copimine/fabric/admin/DeskServer.class'
}
ADDED={'me/copimine/fabric/admin/AdminHubRoute.class'}
def digest(path):
 with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def main(a):
 assert digest(a.base)==BASE and digest(a.admin)==ADMIN,'wrong baseline or admin candidate'
 assert not a.out.exists(),'refusing overwrite'
 with zipfile.ZipFile(a.base) as base, zipfile.ZipFile(a.admin) as admin,zipfile.ZipFile(a.target) as target:
  assert len(target.namelist())==len(set(target.namelist())) and target.testzip() is None
  assert set(admin.namelist())-set(base.namelist())==ADDED
  assert {k for k in base.namelist() if admin.read(k)!=base.read(k)}==CHANGED
  for k in CHANGED:
   assert k in target.namelist() and target.read(k)==base.read(k),'CONFLICT: '+k
  for k in ADDED:assert k not in target.namelist(),'CONFLICT: '+k
  with zipfile.ZipFile(a.out,'x',zipfile.ZIP_DEFLATED) as out:
   for item in target.infolist():out.writestr(item,admin.read(item.filename) if item.filename in CHANGED else target.read(item))
   for k in sorted(ADDED):out.writestr(admin.getinfo(k),admin.read(k))
 with zipfile.ZipFile(a.target) as target,zipfile.ZipFile(a.out) as out:
  assert out.testzip() is None and len(out.namelist())==len(set(out.namelist()))
  assert {k for k in target.namelist() if target.read(k)!=out.read(k)}==CHANGED
  assert set(out.namelist())-set(target.namelist())==ADDED
 print('ADMIN_MERGED',a.out.name,digest(a.out))
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for k in ('base','admin','target','out'):p.add_argument('--'+k,type=Path,required=True)
 main(p.parse_args())

