import os,subprocess,tempfile
from pathlib import Path
r=Path(__file__).resolve().parents[2];root=Path(os.environ['COPIMINE_R115_QA_ROOT']);mod=Path(os.environ['COPIMINE_R115_JAR']);jdk=Path(os.environ['JAVA_HOME'])/'bin'
lab=root/'lab';libs=[p for d in ('versions','libraries','api') for p in sorted((lab/d).rglob('*.jar'))];client=root/'map74/client-api.jar';cp=os.pathsep.join(map(str,[mod,client,*libs]))
sources=[r/'r120/tests/PhaseFourCueContract.java',r/'r114/tests/R114PolishContract.java',r/'r112/tests/PhaseFourR112Contract.java',r/'r102/tests/boss/AuthoredKaguneContract.java']
with tempfile.TemporaryDirectory() as work:
    subprocess.run([str(jdk/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',work,'-cp',cp,*map(str,sources)],check=True)
    for name in ('PhaseFourCueContract','R114PolishContract','PhaseFourR112Contract','AuthoredKaguneContract'):
        cmd=[str(jdk/'java.exe'),'-Xmx900m','-cp',os.pathsep.join((work,cp)), 'me.copimine.client.'+name]
        if name=='AuthoredKaguneContract':cmd.append(str(Path(work)/'mesh'))
        subprocess.run(cmd,check=True,timeout=140)
