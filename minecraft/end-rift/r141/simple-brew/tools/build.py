from pathlib import Path
import copy, argparse, hashlib,json,os,subprocess,tempfile,zipfile
ROOT=Path(__file__).resolve().parents[1]
PATCHED=["me/copimine/fabric/brew/"+n for n in ("BrewLabModule","BrewEngineering","BrewBlueprintModule","BrewContracts","BrewGolemManager","FactoryFittings")]+["me/copimine/fabric/narcotics/Laboratory","me/copimine/client/brew/BrewEngineerClient","me/copimine/client/brew/FactorySkin","me/copimine/client/brew/mixin/AdminEngineerMenuMixin","me/copimine/client/brew/BrewLabClient","me/copimine/client/admin/AdminHubScreen","me/copimine/fabric/admin/AdminHubServer","me/copimine/fabric/admin/AdminBridgeOps","me/copimine/fabric/anticheat/AppealBridgeServer"]
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(tool,args,where):
    f=where/(tool.name+".args")
    f.write_text("\n".join('"'+str(a).replace("\\","/")+'"' for a in args),encoding="utf-8")
    subprocess.run([str(tool),"@"+str(f)],check=True)
def build(a):
    assert sha(a.base)==a.sha.lower(),"Wrong supplied baseline"
    deps=[a.base,*[p for d in ['versions','libraries','api'] for p in (a.lab/d).rglob('*.jar')],a.lab/'client-api.jar']
    jdk=a.jdk/'bin';cp=os.pathsep.join(map(str,deps))
    with tempfile.TemporaryDirectory(dir=ROOT) as td,zipfile.ZipFile(a.base) as z:
        w=Path(td);out=w/'out';out.mkdir();patch=w/'patch';patch.mkdir()
        run(jdk/'javac',['--release','25','-encoding','UTF-8','-proc:none','-cp',cp,'-d',out,*sorted((ROOT/'src').glob('*.java'))],w)
        run(jdk/'javac',['--release','25','-proc:none','-cp',cp,'-d',patch,ROOT/'tools/PatchSimpleBrew.java'],w)
        for n in PATCHED:
            f=out/(n+'.class');f.parent.mkdir(exist_ok=True,parents=True);f.write_bytes(z.read(n+'.class'))
        run(jdk/'java',['-XX:ActiveProcessorCount=2','-Xmx650m','-cp',str(patch)+os.pathsep+str(out)+os.pathsep+cp,'PatchSimpleBrew',out,*PATCHED],w)
        delta={p.relative_to(out).as_posix():p.read_bytes() for p in out.rglob('*.class')}
        meta=json.loads(z.read('fabric.mod.json'));meta['entrypoints']['main'].append('me.copimine.fabric.brew.SimpleBrewFrame$Init')
        meta['entrypoints']['client'].append('me.copimine.client.brew.SimpleBrewClient')
        cfg='copimine.simple-brew.mixins.json';meta['mixins'].append(cfg)
        delta['fabric.mod.json']=(json.dumps(meta,ensure_ascii=False,indent=2)+'\n').encode()
        delta[cfg]=(json.dumps(dict(required=True,package="me.copimine.fabric.brew.mixin",compatibilityLevel="JAVA_25",mixins=["SimpleBrewDropMixin"],injectors={"defaultRequire":1}),indent=2)+'\n').encode()
        with zipfile.ZipFile(a.out,'w') as dst:
            for item in z.infolist():dst.writestr(copy.copy(item),delta.get(item.filename,z.read(item)))
            for n in sorted(set(delta)-set(z.namelist())):
                item=zipfile.ZipInfo(n,(2027,1,2,0,0,0));item.compress_type=zipfile.ZIP_DEFLATED;dst.writestr(item,delta[n])
            dst.comment=z.comment
        with zipfile.ZipFile(a.out) as new:
            assert new.testzip() is None and not set(z.namelist())-set(new.namelist())
            assert {n for n in new.namelist() if n not in z.namelist() or z.read(n)!=new.read(n)}==set(delta)
        manifest=dict(sha256=sha(a.out),base=a.sha,entries=sorted(delta))
        a.out.with_suffix('.json').write_text(json.dumps(manifest,indent=2));print(manifest)
if __name__=='__main__':
    p=argparse.ArgumentParser()
    for n in ('base','jdk','lab','out'):p.add_argument('--'+n,type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--sha',required=True)
    build(p.parse_args())
