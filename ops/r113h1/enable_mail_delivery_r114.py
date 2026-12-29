#!/usr/bin/python3
import sys,os,shutil,tempfile,hashlib,subprocess,re,grp,datetime,py_compile
from pathlib import Path
assert os.geteuid()==0
root=Path('/opt/copimine-site')
backup=Path('/opt/copimine-backups')/('site-mail-r114-'+datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ'))
env=Path('/etc/copimine-site.env')
svc=Path('/etc/systemd/system/copimine-registration-outbox.service');timer=svc.with_suffix('.timer')
if svc.exists() or timer.exists(): raise SystemExit('unit already exists')
key=sys.stdin.buffer.readline(256).decode().strip()
if not re.fullmatch(r'[A-Za-z0-9._~+/-]{24,128}',key):raise SystemExit('invalid mail key format')
files={'mail.py':'21cb92b552c9b7b59050f652069386e14686730036151139ad0cf7d03d6a5099','worker.py':'51e386e4d2e127b7ae7c3f56e8243d6601026fa366f5c4911a77875bf5a5617b','app.py':'5cb2f4f1e6e4dbd96eff9c36889f6e1c4bdf9ef85882be8a16ae1ce5eaae1c44','domain.py':'0c68db7f3f70a75f8f0621be59d8b4b2590e5399686f3ee5b6ff99bee3e4946f'}
changed={}
def once(s,was,new):
 if s.count(was)!=1: raise SystemExit('old code no longer matches')
 return s.replace(was,new)
for f,expected in files.items():
 path=root/'backend'/f;data=path.read_bytes()
 if hashlib.sha256(data).hexdigest()!=expected:raise SystemExit('base changed: '+f)
 s=data.decode('utf-8')
 if f=='mail.py':s=once(s,'import time\n','import time\nimport os\n');s=once(s,'    if not settings.smtp_host or not settings.mail_domain_ready:', '    if not (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) or not settings.mail_domain_ready:')
 if f=='worker.py':s=once(s,'if settings.smtp_host and settings.mail_domain_ready:', 'if (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) and settings.mail_domain_ready:')
 if f=='app.py':s=once(s,'import logging\n','import logging\nimport os\n');s=once(s,'bool(settings.smtp_host), "ready": bool(settings.smtp_host and settings.mail_domain_ready)', 'bool(settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()), "ready": bool((settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) and settings.mail_domain_ready)')
 if f=='domain.py':s=once(s,'"configured": bool(settings.smtp_host), "ready": settings.mail_domain_ready', '"configured": bool(settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()), "ready": settings.mail_domain_ready')
 compile(s,str(path),'exec');changed[path]=s
old=env.read_text()
if re.search(r'^MAILOPOST_API_TOKEN=.+$',old,re.M):raise SystemExit('existing key changed')
def config(s,k,v):
 if re.search('^'+k+'=',s,re.M):return re.sub('^'+k+'=.*$',k+'='+v,s,flags=re.M)
 return s.rstrip()+'\n'+k+'='+v+'\n'
new=config(config(old,'MAIL_DOMAIN_READY','1'),'MAILOPOST_API_TOKEN',key)
def atomic(path,s,mode,uid,gid):
 fd,name=tempfile.mkstemp(prefix='.'+path.name+'.',dir=path.parent)
 try:
  with os.fdopen(fd,'w') as stream:
   stream.write(s);stream.flush();os.fsync(stream.fileno())
  os.chmod(name,mode);os.chown(name,uid,gid);os.replace(name,path)
 finally:
  if os.path.exists(name):os.unlink(name)
def run(*a,required=True):return subprocess.run(a,check=required,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
backup.mkdir(mode=0o700)
for p in [env,*changed]:shutil.copy2(p,backup/p.name)
# Preserve original uid/gid/style and do not write credentials into source or process arguments.
try:
 for p,s in changed.items():
  st=p.stat();atomic(p,s,st.st_mode&0o777,st.st_uid,st.st_gid)
 st=env.stat();atomic(env,new,st.st_mode&0o777,st.st_uid,st.st_gid)
 atomic(svc,"[Unit]\nDescription=CopiMine registration email outbox\nAfter=network-online.target postgresql.service\n[Service]\nType=oneshot\nUser=copimine-site\nWorkingDirectory=/opt/copimine-site\nEnvironmentFile=/etc/copimine-site.env\nEnvironment=PYTHONDONTWRITEBYTECODE=1\nExecStart=/opt/copimine-site/.venv/bin/python -m backend.mail\nNoNewPrivileges=true\nPrivateTmp=true\nProtectSystem=strict\nProtectHome=true\n",0o644,0,0)
 atomic(timer,"[Unit]\nDescription=Deliver queued and unexpired CopiMine verification emails\n[Timer]\nOnBootSec=10s\nOnUnitInactiveSec=10s\nAccuracySec=1s\n[Install]\nWantedBy=timers.target\n",0o644,0,0)
 run('systemctl','daemon-reload'); run('systemctl','restart','copimine-site.service'); run('systemctl','start',svc.name); run('systemctl','enable','--now',timer.name)
 run('systemctl','is-active','--quiet','copimine-site.service'); run('systemctl','is-active','--quiet',timer.name)
except BaseException:
 run('systemctl','disable','--now',timer.name,required=False)
 for p in [env,*changed]:
  st=p.stat();atomic(p,(backup/p.name).read_text(),st.st_mode&0o777,st.st_uid,st.st_gid)
 for p in [svc,timer]:p.unlink(missing_ok=True)
 run('systemctl','daemon-reload',required=False);run('systemctl','restart','copimine-site.service',required=False);raise
print('Mail API configured; site active; delivery timer active. Backup:',backup)
