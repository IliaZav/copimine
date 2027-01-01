from pathlib import Path
import argparse, os, subprocess, tempfile
ROOT=Path(__file__).resolve().parent
def run(base,jdk,lab):
    deps=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))]
    cp=os.pathsep.join(map(str,[base,*deps]))
    with tempfile.TemporaryDirectory(prefix='auth-regression-',dir=ROOT) as td:
        w=Path(td); out=w/'classes'; out.mkdir()
        sources=list((ROOT/'tests').rglob('*.java'))
        subprocess.run([str(jdk/'bin/javac'), '--release','25','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),*map(str,sources)],check=True)
        subprocess.run([str(jdk/'bin/java'),'-ea','-cp',str(out)+os.pathsep+cp,'me.copimine.fabric.anticheat.LaunchAccessRegression'],cwd=w,check=True)
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for arg in ('base','jdk','lab'):p.add_argument('--'+arg,type=Path,required=True)
    a=p.parse_args();run(a.base,a.jdk,a.lab)
