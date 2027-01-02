"""Build the client-only R140 victory delta against the pinned R139 artifact.
Usage: python build.py BASE_JAR TARGET_JAR CLIENT_JAR FABRIC_LAB JDK_HOME
"""
from pathlib import Path
import copy, hashlib, os, subprocess, sys, tempfile, zipfile, json
Q=Path(__file__).resolve().parent
BASE='fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c'
P='me/copimine/client/'
CHANGED=[P+x+'.class' for x in ('Devour','VictoryConsume','VictoryCinemaPath','VictorySkyVortex','VictorySpace','SealVictoryRenderer')]+['me/copimine/fabric/SealVictoryTimeline$Cue.class','me/copimine/fabric/event/SealArenaPresentation.class']
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def jars(root): return sorted(root.rglob('*.jar'))
def java(jdk,run,argv,folder,key):
    args=folder/(key+'.args')
    args.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in argv),encoding='utf8')
    subprocess.run([str(jdk/'bin'/run),'@'+str(args)],check=True)
def compile(jdk,cp,sources,dest,folder,key):
    dest.mkdir(parents=True,exist_ok=True)
    java(jdk,'javac',['--release','25','-encoding','UTF-8','-proc:none','-d',dest,'-cp',os.pathsep.join(map(str,cp)),*sources],folder,key)
def paths(client,lab):
    return [client,*jars(lab/'libraries'),*jars(lab/'api')]
def main():
    base,out,client,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:]);assert digest(base)==BASE and digest(client)=="14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3" and out.parent==Q and not out.exists()
    with tempfile.TemporaryDirectory(dir=Q) as td, zipfile.ZipFile(base) as z:
        tmp=Path(td); cs=tmp/'c'; t=tmp/'t';deps=paths(client,lab); asm=[p for p in jars(lab/'libraries') if p.name.startswith('asm')]
        compile(jdk,[base,*deps],[Q/'VictoryAsh.java',Q/'VictoryAshCue.java'],cs,tmp,'src')
        compile(jdk,asm,[Q/'PatchVictory.java'],t,tmp,'asm')
        edits={p.relative_to(cs).as_posix():p.read_bytes() for p in cs.rglob('*.class')}
        added=sorted(edits);assert added and all((k.startswith(P+'VictoryAsh') or k=='me/copimine/fabric/event/VictoryAshCue.class') and k not in z.namelist() for k in added)
        for k in CHANGED:
            inp=tmp/'in.class';dst=tmp/'out.class';inp.write_bytes(z.read(k))
            java(jdk,'java',['-cp',os.pathsep.join(map(str,[t,*asm])),'PatchVictory',inp,dst],tmp,'patch')
            edits[k]=dst.read_bytes()
        with zipfile.ZipFile(out,'x') as w:
            for i in z.infolist(): w.writestr(copy.copy(i),edits[i.filename] if i.filename in edits else z.read(i))
            for k in added:
                info=zipfile.ZipInfo(k,(2027,1,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED
                w.writestr(info,edits[k])
            w.comment=z.comment
        with zipfile.ZipFile(out) as v:
            assert v.testzip() is None and len(v.namelist())==len(set(v.namelist()))
            assert set(v.namelist())-set(z.namelist())==set(added) and set(z.namelist())-set(v.namelist())==set()
            assert sorted(k for k in z.namelist() if z.read(k)!=v.read(k))==sorted(CHANGED)
        result=dict(base=BASE,jar=digest(out),added=added,changed=CHANGED);out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(result)
if __name__=='__main__':main()
