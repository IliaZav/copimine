from pathlib import Path
import tempfile, argparse, subprocess, os
from build import javac
parser=argparse.ArgumentParser()
for arg in ('base','jar','lab','jdk'):parser.add_argument('--'+arg,type=Path,required=True)
a=parser.parse_args();root=Path(__file__).parent
asm=[p for p in (a.lab/'libraries').rglob('asm*.jar') if 'org' in p.parts]
with tempfile.TemporaryDirectory(dir=root) as t:
    temp=Path(t);classes=temp/'classes'
    javac(a.jdk,asm,[root/'tools/VerifyWaveOneVisualPatch.java'],classes,temp,'scope')
    subprocess.run([str(a.jdk/'bin/java'),'-cp',os.pathsep.join(map(str,[classes,*asm])),'VerifyWaveOneVisualPatch',str(a.base),str(a.jar)],check=True)
