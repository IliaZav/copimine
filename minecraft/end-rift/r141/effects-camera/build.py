"""Read-only pinned CopiMine release and game dependencies; build an isolated, scoped presentation overlay."""
from pathlib import Path
import copy, hashlib, os, subprocess, sys, tempfile, zipfile,json
Q=Path(__file__).resolve().parent
BASE='5d126925a43ad62821e7f611d849ad0613a58cd948587bdf1ecb861debdb056a'
CLIENT_SHA='14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3'
P='assets/copimine/post_effect/'
SHADER='assets/copimine/shaders/post/batch_profile.fsh'
MIXIN='copimine.client.mixins.json'
MODES={'feta':1,'kola':2,'girion':3,'sbp':4,'sos':5,'drun':6,'chups':7,'borshevik':8,'ashveil':9,'soulfire':10,'voidtear':11,'zhuzevo':12,'prism':13,'ember':14,'current':15,'eclipse':16}
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def jars(root):return sorted(root.rglob('*.jar'))
def paths(lab):return [lab/'client-api.jar',*jars(lab/'libraries'),*jars(lab/'api')]
def java(jdk,run,argv,folder,key):
    assert folder.resolve().is_relative_to(Q)
    args=folder/(key+'.args')
    args.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in argv),encoding='utf8')
    subprocess.run([str(jdk/'bin'/run),*(['-J-Xmx650m','-J-XX:ActiveProcessorCount=2'] if run=='javac' else []),'@'+str(args)],check=True)
def compile(jdk,cp,sources,dest,folder,key):
    assert dest.resolve().is_relative_to(Q)
    dest.mkdir(parents=True,exist_ok=True)
    java(jdk,'javac',['--release','25','-encoding','UTF-8','-proc:none','-d',dest,'-cp',os.pathsep.join(map(str,cp)),*sources],folder,key)
def dumps(obj):return (json.dumps(obj,ensure_ascii=False,indent=2)+'\n').encode()
def profile(data,mode):
    p=data['passes'][0]
    p['fragment_shader']='copimine:post/batch_profile'
    old=p['uniforms'].get('TripConfig')
    if old is None:
        assert mode==4
        old=[{'name':'Dye','type':'vec4','value':[1.0,1.0,1.0,.75]},
             {'name':'Drift','type':'vec4','value':[0.,0.,0.,0.]},
             {'name':'Style','type':'vec4','value':[4,1.25,0.,0.]}]
    assert [x['name'] for x in old]==['Dye','Drift','Style']
    old[2]['value'][0]=mode
    # Failed/uninitialized envelope is neutral instead of a static full strength.
    p['uniforms']={'TripConfig':old,'CopimineTripEnvelope':[{'name':'GradeTime','type':'vec4','value':[0.,0.,1.,0.]}]}
    return data
def main():
    base,out,lab,jdk=map(lambda s:Path(s).resolve(),sys.argv[1:])
    assert sha(base)==BASE and sha(lab/'client-api.jar')==CLIENT_SHA
    assert out.parent==Q and not out.exists() and out!=base
    with tempfile.TemporaryDirectory(dir=Q) as td,zipfile.ZipFile(base) as z:
        tmp=Path(td);cls=tmp/'c';deps=paths(lab)
        compile(jdk,[base,*deps],[Q/n for n in ('TripCameraRig.java','TripCameraCollision.java','TripScaleCameraMixin.java')],cls,tmp,'compile')
        repl={p.relative_to(cls).as_posix():p.read_bytes() for p in cls.rglob('*.class')}
        added=sorted(repl)
        assert added==['me/copimine/client/TripCameraCollision.class','me/copimine/client/TripCameraRig$State.class','me/copimine/client/TripCameraRig$View.class','me/copimine/client/TripCameraRig.class','me/copimine/client/input/TripScaleCameraMixin.class']
        assert not(set(added)&set(z.namelist()))
        mix=json.loads(z.read(MIXIN));assert mix['package']=='me.copimine.client.input' and 'SealSceneCameraMixin' in mix['client'] and 'TripScaleCameraMixin' not in mix['client'];mix['client'].append('TripScaleCameraMixin')
        repl[MIXIN]=dumps(mix);repl[SHADER]=(Q/'batch_profile.fsh').read_bytes()
        for name,mode in MODES.items():
            f=P+'trip_'+name+'.json'
            new=dumps(profile(json.loads(z.read(f)),mode))
            repl[f]=new
        with zipfile.ZipFile(out,'x') as w:
            for i in z.infolist():w.writestr(copy.copy(i),repl.get(i.filename,z.read(i)))
            for k in added:
                i=zipfile.ZipInfo(k,(2027,1,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;w.writestr(i,repl[k])
            w.comment=z.comment
        with zipfile.ZipFile(out) as v:
            assert v.testzip() is None and len(v.namelist())==len(set(v.namelist()))
            assert set(v.namelist())-set(z.namelist())==set(added) and not(set(z.namelist())-set(v.namelist()))
            actual=sorted(k for k in z.namelist() if z.read(k)!=v.read(k))
            expected=sorted(set(repl)-set(added));assert actual==expected
            assert not any(k.startswith('me/copimine/fabric/') for k in actual+added)
        result=dict(base=BASE,jar=sha(out),added=added,changed=actual,shaderSHA=sha(Q/'batch_profile.fsh'))
        out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
if __name__=='__main__':main()
