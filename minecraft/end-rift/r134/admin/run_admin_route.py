from pathlib import Path
from types import SimpleNamespace
import argparse,sys,secrets
base=Path(__file__).resolve().parent
parser=argparse.ArgumentParser(description='Run isolated R134 admin-routing regression.')
parser.add_argument('jar',type=lambda s:Path(s).resolve())
for arg in ('lab','jdk','sqlite','alchemy'):
 parser.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
parser.add_argument('--tree',type=lambda s:Path(s).resolve(),default=base.parents[1])
a=parser.parse_args()
ROOT=a.tree
sys.path.insert(0,str(ROOT/'r132'))
from run_trials import TRIALS,run
from build import compile_java
args=SimpleNamespace(lab=a.lab,jdk=a.jdk,jar=a.jar,sqlite=a.sqlite,alchemy=a.alchemy,cloud_dir=None)
folder=base/('route-qa-'+secrets.token_hex(4));classes=folder/'classes';classes.mkdir(parents=True)
print(folder,flush=True)
compile_java(args.jdk,args.lab,args.jar,[base/'AdminRouteTrial.java',ROOT/'r109/tests/FixturePeer.java'],classes)
TRIALS['adminroute']=('AdminRouteTrial.java','ADMIN_ROUTING_PASS')
raise SystemExit(0 if run('adminroute',args,folder,classes,'me.copimine.fabric.admin.AdminRouteTrial') else 1)

