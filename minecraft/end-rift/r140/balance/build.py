"""Build the composable R140 boss balance delta on pinned R139 v2. No installed-file mutations."""
from pathlib import Path
import copy, hashlib, os, subprocess, sys, tempfile, zipfile, json
Q=Path(__file__).resolve().parent
BASE='fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c'
E='me/copimine/fabric/event/'
F='me/copimine/client/finalrift/'
PATCHED=[E+'FirstSealBeam.class','me/copimine/fabric/RiftMobs$Guardian.class',F+'FractureClient.class']
REPLACED=[E+'ForgeRest.class']
ADDED=[E+'PrismAnchor.class',F+'PrismBeamArt.class']
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def jars(root): return sorted(root.rglob('*.jar'))
def java(jdk,run,argv,folder,key):
    args=folder/(key+'.args')
    args.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in argv),encoding='utf8')
    subprocess.run([str(jdk/'bin'/run),*(['-J-Xmx512m','-J-XX:ActiveProcessorCount=2'] if run=='javac' else []),'@'+str(args)],check=True)
def compile(jdk,cp,sources,dest,folder,key):
    dest.mkdir(parents=True,exist_ok=True)
    java(jdk,'javac',['--release','25','-encoding','UTF-8','-proc:none','-d',dest,'-cp',os.pathsep.join(map(str,cp)),*sources],folder,key)
def main():
    base,out,client,lab,jdk=map(lambda x:Path(x).resolve(),sys.argv[1:]);assert digest(base)==BASE and not out.exists()
    with tempfile.TemporaryDirectory(dir=Q) as td, zipfile.ZipFile(base) as z:
        tmp=Path(td); cs=tmp/'c'; t=tmp/'t'; deps=[client/'versions/26.4/26.4.jar',*jars(client/'libraries'),*jars(lab/'api'),*jars(lab/'versions')]
        asm=[p for p in jars(lab/'libraries') if p.name.startswith('asm')]
        compile(jdk,[base,*deps],[Q/(x+'.java') for x in ('ForgeRest','PrismAnchor','PrismBeamArt')],cs,tmp,'src')
        compile(jdk,asm,[Q/'PatchBalance.java'],t,tmp,'asm')
        edits={p:(cs/p).read_bytes() for p in REPLACED+ADDED}
        for k in PATCHED:
            inp=tmp/'in.class';dst=tmp/'out.class';inp.write_bytes(z.read(k))
            java(jdk,'java',['-cp',os.pathsep.join(map(str,[t,*asm])),'PatchBalance',inp,dst],tmp,'patch')
            edits[k]=dst.read_bytes()
        with zipfile.ZipFile(out,'x') as w:
            for i in z.infolist(): w.writestr(copy.copy(i),edits[i.filename] if i.filename in edits else z.read(i))
            for p in ADDED:
                info=zipfile.ZipInfo(p,(2027,1,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED
                w.writestr(info,edits[p])
            w.comment=z.comment
        with zipfile.ZipFile(out) as v:
            assert v.testzip() is None and len(v.namelist())==len(set(v.namelist()))
            assert set(v.namelist())-set(z.namelist())==set(ADDED) and set(z.namelist())-set(v.namelist())==set()
            assert sorted(k for k in z.namelist() if z.read(k)!=v.read(k))==sorted(PATCHED+REPLACED)
        result=dict(base=BASE,jar=digest(out),added=ADDED,changed=PATCHED+REPLACED);out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(result)
if __name__=='__main__':main()
