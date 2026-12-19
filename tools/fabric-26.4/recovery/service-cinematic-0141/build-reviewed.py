#!/usr/bin/env python3
"""Source-only, deterministic Fabric scene and service UI composition. No network or deploy."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
BASE = '19dc9fe5c63f075a78a70fba223f70f689d90acfec3362009b0bad2adb1b5f50'
JARS = {'client.jar':'14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3',
        'server.jar':'1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d'}
OLD, NEW = '0.14.0+26.4', '0.14.1+26.4'
CLIENT, FABRIC = 'me/copimine/client/', 'me/copimine/fabric/'
MIXIN = 'copimine.arenaiv.client.mixins.json'
SCOPE = {
    # explicit first set replaces legacy classes; second set adds new class families
    'scene': ({CLIENT+'SealArenaRevealMesh', CLIENT+'SealVictoryMesh'},
              {CLIENT+'SealCeilingRift','me/copimine/arenaiv/mixin/SealCeilingRiftMixin'}),
    'services': ({FABRIC+x for x in ('ServiceScreen', 'LabScreen', 'economy/EconomyModule')},
                 {FABRIC+'ServiceCatalog'+x for x in ('Rules','Protocol','Frame','Client')}),
    'rest': ({CLIENT+'AdminScreen', CLIENT+'WorldScreen', FABRIC+'dungeon/BuilderScreen'}, {CLIENT+'StoneToolPanel'}),
}
ENTRY = {'main':'me.copimine.fabric.ServiceCatalogProtocol','client':'me.copimine.fabric.ServiceCatalogClient'}
MIXIN_EXACT = {'required':True,'package':'me.copimine.arenaiv.mixin','compatibilityLevel':'JAVA_25',
               'client':['SealCeilingRiftMixin'],'injectors':{'defaultRequire':1}}

def require(ok, msg):
    if not ok:
        raise SystemExit(msg)

def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def java_names(s):
    return {f.relative_to(s).as_posix().removesuffix('.java') for f in s.rglob('*.java')}

def class_of(n):
    return n.removesuffix('.class').split('$',1)[0]

def update_manifest(before, selected):
    original = json.loads(before)
    require(original.get('version') == OLD and original.get('id') == 'copimine_rift',
            'Wrong Fabric mod id/version')
    original['version'] = NEW
    if 'scene' in selected:
        require(all(MIXIN not in str(x) for x in original['mixins']), 'Duplicate scene declaration')
        original['mixins'].append({'config':MIXIN,'environment':'client'})
    if 'services' in selected:
        for side, entry in ENTRY.items():
            group = original['entrypoints'][side]
            require(entry not in group, f'Duplicate entrypoint: {side}')
            group.append(entry)
    return (json.dumps(original,ensure_ascii=False,indent=2)+'\n').encode()

def main(a):
    require(a.output.suffix == '.jar' and not a.output.exists(), 'Choose a new .jar path')
    for f, pin in [(a.base,BASE),*((a.runtime/q,p) for q,p in JARS.items())]:
        require(f.is_file() and digest(f)==pin, f'Pinned SHA does not match: {f.name}')
    selected=set(a.piece or SCOPE)
    require(a.piece is None or a.output.name.endswith('.test.jar'),
            'Isolated subsets must end with .test.jar')
    if a.piece is None:
        require(a.output.name == 'CopiMine-0.14.1+26.4.jar' or a.output.name.endswith('.test.jar'),
                'Use the canonical release name or an explicit .test.jar')
    selected_repr=','.join(sorted(selected))
    replace=set().union(*(SCOPE[s][0] for s in selected))
    added=set().union(*(SCOPE[s][1] for s in selected))
    roots=replace|added
    require(not (replace&added), 'Scope intersection')
    files={}
    for group in sorted(selected):
        p = ROOT/'pieces'/group/'src'
        want=set().union(*SCOPE[group])
        require(java_names(p)==want, f'Changed source allowlist {group}: {java_names(p)^want}')
        inputs=sorted(p.rglob('*.java'))
        require(all(not f.is_symlink() for f in inputs), 'Never follow symbolic sources')
        files[group]=inputs
    resources={}
    if 'scene' in selected:
        p = ROOT/'pieces'/'scene'/'resources'/MIXIN
        require(p.is_file() and not p.is_symlink() and json.loads(p.read_bytes())==MIXIN_EXACT,
                'Correct strict client-only Mixin config required')
        resources[MIXIN]=p.read_bytes()
    libs=[sorted((a.runtime/'libraries'/g).rglob('*.jar')) for g in ('fabric','mojang','compile-api')]
    require(all(libs),'Missing official Fabric, Mojang or compile API dependencies')
    cp=os.pathsep.join(map(str,[a.base,a.runtime/'client.jar',*(f for group in libs for f in group)]))
    a.output.parent.mkdir(exist_ok=True,parents=True)
    with tempfile.TemporaryDirectory(prefix='.service-scene.',dir=a.output.parent) as tmp:
        tmp=Path(tmp); classes=tmp/'classes'; target=tmp/'output.jar'
        compiled={}
        for group, sources in files.items():
            dest=classes/group
            flags=['-g'] if group=='scene' else []
            subprocess.run([a.runtime/'jdk/bin/javac','--release','25','-encoding','UTF-8','-proc:none',
                            *flags,'-cp',cp,'-d',dest,*sources],check=True)
            binary={f.relative_to(dest).as_posix():f.read_bytes() for f in dest.rglob('*.class')}
            require({class_of(n) for n in binary}==set().union(*SCOPE[group]), f'Unexpected compiled scope: {group}')
            require(not (binary.keys()&compiled.keys()), f'Cross-group duplicate: {group}')
            compiled.update(binary)
        require({class_of(n) for n in compiled}==roots,'Wrong compiled class families')
        require(all(r+'.class' in compiled for r in roots),'Top level class missing from compilation')
        with ZipFile(a.base) as src, ZipFile(target,'w',compression=ZIP_DEFLATED) as out:
            names=src.namelist(); before=set(names)
            require(len(before)==len(names),'Duplicate base ZIP members')
            exact_replace={n for n in before if n.endswith('.class') and class_of(n) in replace}
            require(all(r+'.class' in exact_replace for r in replace),'Original class family missing')
            require(before&compiled.keys()==exact_replace and not before&resources.keys(),
                    'Unexpected override or missing legacy nested class')
            manifest=update_manifest(src.read('fabric.mod.json'),selected)
            for info in src.infolist():
                n=info.filename
                out.writestr(info,manifest if n=='fabric.mod.json' else compiled[n]
                             if n in exact_replace else src.read(n))
            for n,data in sorted((compiled|resources).items()):
                if n not in before:
                    entry=ZipInfo(n,(1980,1,1,0,0,0)); entry.compress_type=ZIP_DEFLATED
                    out.writestr(entry,data)
        with ZipFile(a.base) as src, ZipFile(target) as out:
            names=out.namelist()
            retained=before-exact_replace-{'fabric.mod.json'}
            require(len(names)==len(set(names)) and out.testzip() is None,'Invalid output ZIP')
            require(all(src.read(n)==out.read(n) for n in retained),'Untouched class/resource changed')
            require(set(names)-before==(compiled.keys()-before)|resources.keys(),'Unexpected file added')
            require([n for n in names if n.startswith('META-INF/jars/') and n.endswith('.jar')]
                    ==[n for n in src.namelist() if n.startswith('META-INF/jars/') and n.endswith('.jar')],
                    'Changed nested Fabric API')
            require(json.loads(out.read('fabric.mod.json'))['version']==NEW,'Wrong final version')
        target.rename(a.output)
    print(f'COPIMINE_0141_COMPOSE_PASS scope={selected_repr} retained={len(retained)} '
          f'overrides={len(exact_replace)} additions={len(set(compiled)-before)+len(resources)}')
    print(digest(a.output),a.output)

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for name in ('runtime','base','output'):
        p.add_argument('--'+name,type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--piece',action='append',choices=tuple(SCOPE),
                   help='Isolated local QA subset; no flags is required for public build')
    main(p.parse_args())
