import pathlib,hashlib,time,subprocess,urllib.request,json,os
P=pathlib.Path;game=P('/var/lib/copimine-fabric-test/server');target=game/'mods/CopiMine.jar';assert hashlib.sha256(target.read_bytes()).hexdigest()=='e343a857869464c24dd388db81bf14ba91697c88e7850848dc77cef6752e0527','wrong game build'
ready=game/'config/copimine/identity-whitelist-ready';assert ready.is_file() and abs(time.time()*1000-int(ready.read_text().strip()))<15000,'missing or stale watcher'
subprocess.run(['systemctl','is-active','--quiet','copimine-fabric-test.service'],check=True)
with urllib.request.urlopen('http://127.0.0.1:8001/api/v1/launcher/manifest',timeout=6) as r:m=json.load(r)
assert m['mod']['sha256']=='e343a857869464c24dd388db81bf14ba91697c88e7850848dc77cef6752e0527' and m['launcher']['version']=='2.0.20' and m['launcher']['sha256']=='c220851bcf219c8114dcf066d28aea3e8522199e177b75b50a4406883c0f2a4c','manifest mismatch'
assert hashlib.sha256(P('/usr/local/sbin/copimine-identity-helper').read_bytes()).hexdigest()=='5f349137160ad450c19ed0b983295a8cc8340bf540951ded430a8d4a7bd228f3','helper mismatch'
path=P('/etc/systemd/system/copimine-site.service.d/r123-native-setup.conf');text='[Service]\nEnvironment=COPIMINE_GAME_SETUP_ENABLED=1\n';assert not path.exists(),'unexpected prior config';path.parent.mkdir(exist_ok=True);tmp=path.with_suffix('.tmp');tmp.write_text(text);os.chmod(tmp,0o644);os.replace(tmp,path)
try:
 subprocess.run(['systemctl','daemon-reload'],check=True);subprocess.run(['systemctl','restart','copimine-site.service'],check=True)
 for _ in range(35):
  try:
   with urllib.request.urlopen('http://127.0.0.1:8001/api/v6/session',timeout=2) as r:
    if r.status==200 and json.load(r).get('production') is True:print('NATIVE_GAME_SETUP_ENABLED');break
  except Exception:time.sleep(.4)
 else:raise RuntimeError('site health failed')
except Exception:
 path.unlink();subprocess.run(['systemctl','daemon-reload'],check=False);subprocess.run(['systemctl','restart','copimine-site.service'],check=False);raise
