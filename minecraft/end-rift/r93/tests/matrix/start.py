from pathlib import Path
import sys,os,subprocess as S,secrets,shutil
r=Path(__file__).resolve().parent;b=Path(sys.argv[1]).resolve();v,label=sys.argv[2:4];assert v in ('100','101F')
env=dict(os.environ,COPIMINE_LOCAL_FIXTURE_ACCOUNT=secrets.token_urlsafe(34),COPIMINE_FACTORY_MATRIX=v,GUI_DIR=label,GUI_MOD=v)
S.run([sys.executable,str(r/'prepare.py'),str(b),label],env=env,cwd=b,check=True)
d=b/'gui'/label/'mods';d.mkdir(exist_ok=True);shutil.copyfile(b/'work/release93/copimine-sqlite-jdbc.jar',d/'copimine-sqlite-jdbc.jar')
raise SystemExit(S.run([sys.executable,str(b/'gui_run.py'),'offscreen'],env=env,cwd=b).returncode)
