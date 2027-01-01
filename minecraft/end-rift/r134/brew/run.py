"""Run the real signed loopback Fabric trial, with ordinary survival packets, in a new disposable world."""
from pathlib import Path
import argparse, secrets
import run_trials
from build import compile_java
home=Path(__file__).parent
parser=argparse.ArgumentParser()
for arg in ('jar','lab','jdk','sqlite','alchemy','out'):
    parser.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
args=parser.parse_args()
qa=args.out/('factory-qa-'+secrets.token_hex(4))
qa.mkdir(parents=True,exist_ok=False)
classes=qa/'classes';classes.mkdir()
compile_java(args.jdk,args.lab,args.jar,[home/'FactoryAssemblyTrial.java',home/'FixturePeer.java'],classes)
run_trials.TRIALS['factory']=('FactoryAssemblyTrial.java','FACTORY_ASSEMBLY_PASS')
ok=run_trials.run('factory',args,qa,classes,'me.copimine.fabric.brew.FactoryAssemblyTrial')
raise SystemExit(0 if ok else 1)
