import argparse,zipfile,hashlib,pathlib,json
P=pathlib.Path;a=argparse.ArgumentParser();a.add_argument('base',type=P);a.add_argument('classes',type=P);a.add_argument('output',type=P);v=a.parse_args();assert hashlib.sha256(v.base.read_bytes()).hexdigest()=='1c94bc09d78cb1b34cd080775fc54b386e4429658c1b4d89741814f9822d7e1e';new={x.relative_to(v.classes).as_posix():x.read_bytes() for x in v.classes.rglob('*.class')};assert len(new)==9
with zipfile.ZipFile(v.base) as z,zipfile.ZipFile(v.output,'w') as dst:
 for info in z.infolist():
  b=z.read(info.filename)
  if info.filename=='fabric.mod.json':
   m=json.loads(b);m['entrypoints']['main']=['me.copimine.fabric.auth.GameSetupWire',*m['entrypoints']['main']];m['entrypoints']['server'].append('me.copimine.fabric.anticheat.NativeGameSetup');m['entrypoints']['client'].append('me.copimine.client.auth.NativeGameSetupClient');b=json.dumps(m,indent=2).encode()
  elif info.filename in new:b=new.pop(info.filename)
  dst.writestr(info,b)
 for n,b in new.items():dst.writestr(n,b,compress_type=zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(v.base) as z,zipfile.ZipFile(v.output) as n:
 assert n.testzip() is None;changed=[x for x in z.namelist() if z.read(x)!=n.read(x)];assert set(changed)=={'fabric.mod.json','me/copimine/fabric/anticheat/LaunchAccess.class','me/copimine/fabric/anticheat/LaunchAccess$Proof.class'} or set(changed)=={'fabric.mod.json','me/copimine/fabric/anticheat/LaunchAccess.class'};assert len(set(n.namelist())-set(z.namelist()))==7
print(hashlib.sha256(v.output.read_bytes()).hexdigest())
