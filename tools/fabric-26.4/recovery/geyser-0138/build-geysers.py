"""Reproducible, source-only addition to the verified CopiMine Fabric review.
Builds a dual-side mod; no deployment, graphical client, or world is started.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import subprocess
import tempfile
import zipfile

HERE=Path(__file__).resolve().parent
REVIEW='814740c06700ff2fe216c910cb7c690fc2c5548489d0dcf6c225279132469a00'
BASE='504f57f79877fd58958e3d64810cfe064dfdfbf0753c52e62355248511dd485a'
CLIENT='14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3'
SERVER='1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d'
VERSION='0.13.8+26.4'
WIRE='me.copimine.fabric.GuardianGeyserWire'
CLIENT_IN='me.copimine.client.GuardianGeyserClient'
MIXIN_CFG='copimine.guardian.geyser.mixins.json'

def sha(p):
    with open(p,'rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()

def verified(p, expected):
    if not p.is_file() or sha(p)!=expected:
        raise SystemExit(f'Wrong pinned input: {p.name}')

def register(mod,mixin):
    if mod.get('id')!='copimine_rift' or mod.get('version')!='0.13.7+26.4':
        raise ValueError('Wrong baseline mod metadata')
    mod['version']=VERSION
    mod['entrypoints']['main'].append(WIRE)
    mod['entrypoints']['client'].append(CLIENT_IN)
    mod['mixins'].append({'config':MIXIN_CFG,'environment':'server'})
    package,name=mixin.rsplit('.',1)
    if package!='me.copimine.fabric.mixin' or not name.startswith('Guardian'):
        raise ValueError('Expected exact new scoped Guardian server mixin')
    config={'required':True,'package':package,'compatibilityLevel':'JAVA_25',
            'mixins':[name],'injectors':{'defaultRequire':1}}
    return {f:json.dumps(d,ensure_ascii=False,indent=2).encode()+b'\n'
               for f,d in [('fabric.mod.json',mod),(MIXIN_CFG,config)]}

def build(runtime,review,output,mixin):
    verified(runtime/'release.jar',BASE)
    verified(runtime/'server.jar',SERVER)
    verified(runtime/'client.jar',CLIENT)
    verified(review,REVIEW)
    if output.exists(): raise SystemExit('Choose a new release output filename.')
    output.parent.mkdir(parents=True,exist_ok=True)
    lib_paths=[]
    for group in ('fabric','mojang','compile-api'):
        jars=sorted((runtime/'libraries'/group).rglob('*.jar'))
        if not jars:raise SystemExit(f'Missing pinned classpath: {group}')
        lib_paths.extend(jars)
    cp=os.pathsep.join(map(str,[review,runtime/'client.jar',*lib_paths]))
    sources=sorted((HERE/'src').rglob('*.java'))
    if len(sources) < 5: raise SystemExit('Incomplete source staging tree')
    source_names={p.relative_to(HERE/'src').with_suffix('').as_posix().replace('/','.') for p in sources}
    if not {WIRE,CLIENT_IN,mixin}.issubset(source_names): raise SystemExit(f'Missing expected entrypoint or mixin: {source_names}')
    resources={}
    for p in sorted((HERE/'resources').rglob('*')):
        if not p.is_file():continue
        name=p.relative_to(HERE/'resources').as_posix()
        if not name.startswith(('assets/copimine/','assets/copimineclient/')) or p.suffix not in ('.png','.json','.glsl','.vsh','.fsh') or p.stat().st_size>2097152:
            raise SystemExit(f'Unsafe asset path: {name}')
        resources[name]=p.read_bytes()
    if not any(n.endswith('.png') for n in resources):raise SystemExit('Missing native pixel material for geysers')
    with tempfile.TemporaryDirectory(prefix='.geyser-build.',dir=output.parent) as temp:
        t=Path(temp); out=t/'classes'; test=t/'tests'
        javac=runtime/'jdk/bin/javac'; java=runtime/'jdk/bin/java'
        opts=['--release','25','-encoding','UTF-8','-proc:none']
        subprocess.run([javac,*opts,'-cp',cp,'-d',out,*sources],check=True)
        tests=HERE/'tests'
        for test_source in sorted([*tests.rglob('*Test.java'),*tests.rglob('*Contract.java')]):
            subprocess.run([javac,*opts,'-cp',os.pathsep.join(map(str,[out,cp])),'-d',test,test_source],check=True)
        mains=sorted([*test.rglob('*Test.class'),*test.rglob('*Contract.class')])
        if not mains:raise SystemExit('Missing native geyser regression tests')
        for p in mains:
            cls=p.relative_to(test).with_suffix('').as_posix().replace('/','.')
            subprocess.run([java,'-XX:ActiveProcessorCount=2','-XX:+UseSerialGC',
                            '-cp',os.pathsep.join(map(str,[test,out,cp])),cls],check=True)
        replacements={p.relative_to(out).as_posix():p.read_bytes() for p in out.rglob('*.class')}
        if not replacements or any(not n.startswith('me/copimine/') for n in replacements):
            raise SystemExit('Unexpected classes produced')
        crafted=t/'release.jar'
        with zipfile.ZipFile(review) as before, zipfile.ZipFile(crafted,'w',compression=zipfile.ZIP_DEFLATED) as after:
            original=set(before.namelist())
            if original & (set(replacements)|set(resources)|{MIXIN_CFG}):
                raise SystemExit('A geyser addition collides with existing code or art')
            updates=register(json.loads(before.read('fabric.mod.json')),mixin)
            for info in before.infolist():
                after.writestr(info,updates.get(info.filename,before.read(info)))
            for n, data in sorted((replacements|resources|{MIXIN_CFG:updates[MIXIN_CFG]}).items()):
                after.writestr(zipfile.ZipInfo(n),data,compress_type=zipfile.ZIP_DEFLATED)
        with zipfile.ZipFile(review) as before, zipfile.ZipFile(crafted) as after:
            unchanged=[n for n in before.namelist() if n!='fabric.mod.json']
            assert all(before.read(n)==after.read(n) for n in unchanged),'Non-geyser content changed'
            assert len(after.namelist())==len(set(after.namelist()))
            assert after.testzip() is None
            assert len([n for n in after.namelist() if n.startswith('META-INF/jars/') and n.endswith('.jar')])==1
            assert json.loads(after.read('fabric.mod.json'))['version']==VERSION
        crafted.rename(output)
    print(f'GEYSER_RELEASE_BUILD_PASS version={VERSION} retained={len(unchanged)} classes={len(replacements)} resources={len(resources)}')
    print(f'{sha(output)}  {output}')

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--runtime',type=lambda x:Path(x).resolve(),required=True)
    p.add_argument('--review',type=lambda x:Path(x).resolve(),required=True)
    p.add_argument('--output',type=lambda x:Path(x).resolve(),required=True)
    p.add_argument('--mixin',required=True)
    a=p.parse_args()
    build(a.runtime,a.review,a.output,a.mixin)
