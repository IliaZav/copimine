import pathlib,hashlib,time,subprocess,urllib.request,json,os
P=pathlib.Path;game=P('/var/lib/copimine-fabric-test/server');target=game/'mods/CopiMine.jar';assert hashlib.sha256(target.read_bytes()).hexdigest()=='1c94bc09d78cb1b34cd080775fc54b386e4429658c1b4d89741814f9822d7e1e','wrong game build'
ready=game/'config/copimine/identity-whitelist-ready';assert ready.is_file() and abs(time.time()*1000-int(ready.read_text().strip()))<15000,'missing or stale watcher'
subprocess.run(['systemctl','is-active','--quiet','copimine-fabric-test.service'],check=True)
with urllib.request.urlopen('http://127.0.0.1:8001/api/v1/launcher/manifest',timeout=6) as r:m=json.load(r)
assert m['mod']['sha256']=='1c94bc09d78cb1b34cd080775fc54b386e4429658c1b4d89741814f9822d7e1e' and m['launcher']['version']=='2.0.19' and m['launcher']['sha256']=='25ebb50f0ed0da4c17f7130005dfb000588f7b5943b9a371c324c30a140af154','manifest mismatch'
assert hashlib.sha256(P('/usr/local/sbin/copimine-identity-helper').read_bytes()).hexdigest()=='64dbfd0662af8fb140c6b19d484d5755f93c5699e17a6448f38d78b9deb5cd0d','helper mismatch'
path=P('/etc/systemd/system/copimine-site.service.d/r122-general-reservation.conf');text='[Service]\nEnvironment=COPIMINE_GAME_RESERVATIONS_ENABLED=1\n';assert not path.exists(),'unexpected prior config';path.parent.mkdir(exist_ok=True);tmp=path.with_suffix('.tmp');tmp.write_text(text);os.chmod(tmp,0o644);os.replace(tmp,path)
try:
 subprocess.run(['systemctl','daemon-reload'],check=True);subprocess.run(['systemctl','restart','copimine-site.service'],check=True)
 for _ in range(35):
  try:
   with urllib.request.urlopen('http://127.0.0.1:8001/api/v6/session',timeout=2) as r:
    if r.status==200 and json.load(r).get('production') is True:print('GENERAL_RESERVATIONS_ENABLED');break
  except Exception:time.sleep(.4)
 else:raise RuntimeError('site health failed')
except Exception:
 path.unlink();subprocess.run(['systemctl','daemon-reload'],check=False);subprocess.run(['systemctl','restart','copimine-site.service'],check=False);raise
