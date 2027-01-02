"""Run the pure seat persistence checks with a supplied mapped-game classpath."""
import argparse, os, subprocess, tempfile
from pathlib import Path
p=argparse.ArgumentParser()
p.add_argument("--jdk",type=Path,required=True)
p.add_argument("--classpath",required=True)
a=p.parse_args()
a.classpath=os.pathsep.join(str(Path(x).resolve()) for x in a.classpath.split(os.pathsep))
root=Path(__file__).resolve().parents[1]
suffix=".exe" if os.name=="nt" else ""
def run(tool,args,w):
    f=w/(tool+".args")
    f.write_text("\n".join('"'+str(x).replace("\\","/")+'"' for x in args),encoding="utf-8")
    subprocess.run([a.jdk/"bin"/(tool+suffix),"@"+str(f)],cwd=w,check=True)
with tempfile.TemporaryDirectory() as td:
    dest=Path(td)
    run("javac",["--release","25","-proc:none","-cp",a.classpath,"-d",dest,root/"public-tests/CoreSeatsPropertiesTrial.java"],dest)
    run("java",["-Djava.awt.headless=true","-cp",str(dest)+os.pathsep+a.classpath,"me.copimine.fabric.event.CoreSeatsPropertiesTrial"],dest)
