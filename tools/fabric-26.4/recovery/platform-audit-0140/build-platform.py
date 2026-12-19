"""Deterministic, source-only scoped CopiMine Event upgrade. No production I/O."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
BASELINE = '468d4d34e4d1c651ac5736b96fac2b61ad771852c3d786582d0da8880cb4c6ac'
CLIENT = '14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3'
SERVER = '1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d'
OLD, VERSION = '0.13.9+26.4', '0.14.0+26.4'
QUALIFIED = re.compile(r'me\.copimine(?:\.[A-Za-z][A-Za-z0-9_]*){2,}')
SIDES = frozenset(('server', 'client', 'common'))
MAX_ASSET = 2 * 1024 * 1024

def require(test, message):
    if not test:
        raise SystemExit(message)

def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()

def qualified(value):
    require(QUALIFIED.fullmatch(value) is not None, f'Unexpected scoped name: {value!r}')
    return value

def matches(path, roots):
    return any(path == r+'.class' or path.startswith(r+'$') for r in roots)

def metadata(before, mixins, entrypoints, classes):
    mod = json.loads(before)
    require(mod.get('id') == 'copimine_rift' and mod.get('version') == OLD,
            'Baseline identity does not match')
    mod['version'] = VERSION
    configs = {}
    groups = {}
    for spec in mixins:
        side, sep, class_name = spec.partition(':')
        require(sep and side in SIDES, f'Unexpected Mixin side: {spec}')
        name = qualified(class_name)
        require(name.replace('.', '/')+'.class' in classes, f'Mixin was not compiled: {name}')
        pkg, cls = name.rsplit('.', 1)
        group = groups.setdefault((side, pkg), [])
        require(cls not in group, f'Duplicate Mixin: {name}')
        group.append(cls)
    for idx, ((side, pkg), group) in enumerate(sorted(groups.items())):
        label = f'copimine.platform-0140.{idx}.{side}.mixins.json'
        configs[label] = {'required':True, 'package':pkg, 'compatibilityLevel':'JAVA_25',
                          'mixins': sorted(group), 'injectors':{'defaultRequire':1}}
        mod['mixins'].append(label if side == 'common' else {'config':label,'environment':side})
    for spec in sorted(entrypoints):
        key, sep, class_name = spec.partition(':')
        require(sep and key in ('main', 'client', 'server'), f'Unknown entrypoint: {spec}')
        name = qualified(class_name)
        require(name.replace('.', '/')+'.class' in classes, f'Entrypoint was not compiled: {name}')
        group = mod['entrypoints'].setdefault(key, [])
        require(name not in group, f'Duplicate entrypoint: {name}')
        group.append(name)
    return {f:(json.dumps(v,ensure_ascii=False,indent=2)+'\n').encode()
            for f,v in [('fabric.mod.json', mod), *configs.items()]}

def build(a):
    for p,want in [(a.runtime/'client.jar', CLIENT), (a.runtime/'server.jar', SERVER), (a.baseline, BASELINE)]:
        require(p.is_file() and sha(p)==want, f'Pinned input mismatch: {p.name}')
    require(not a.output.exists(), 'Choose a new output file; never overwrite a release')
    a.output.parent.mkdir(exist_ok=True,parents=True)
    lib=[]
    for group in ('fabric','mojang','compile-api'):
        jars=sorted((a.runtime/'libraries'/group).rglob('*.jar'))
        require(jars, f'No pinned {group} dependencies')
        lib.extend(jars)
    cp=os.pathsep.join(map(str,[a.baseline, a.runtime/'client.jar', *lib]))
    sources=sorted((HERE/'src').rglob('*.java'))
    require(sources,'No audit fix sources')
    roots={qualified(x).replace('.','/') for x in a.replace}
    assets={}
    folder=HERE/'resources'
    for path in sorted(folder.rglob('*')):
        if not path.is_file():
            continue
        name=path.relative_to(folder).as_posix()
        require(name.startswith(('assets/copimine/','assets/copimineclient/')) and
                path.suffix in ('.png','.json','.glsl','.vsh','.fsh') and
                not path.is_symlink() and path.stat().st_size <= MAX_ASSET, f'Unscoped asset: {name}')
        assets[name]=path.read_bytes()
    replace_assets={
        'assets/copimine/models/block/bank_terminal.json',
        'assets/copimine/models/block/election_tribune.json',
    }
    require(replace_assets.issubset(assets) and len(assets)==8,'Missing/extra reviewed block resources')
    for n,b in assets.items():
        if n.endswith('.json'):
            require(json.loads(b).get('parent')=='minecraft:block/cube_bottom_top','Block geometry family changed')
        else:
            require(n.endswith('.png') and b[:8]==b'\x89PNG\r\n\x1a\n'
                    and int.from_bytes(b[16:20],'big')==int.from_bytes(b[20:24],'big')==16,
                    f'Expected native 16×16 block texture: {n}')
    with tempfile.TemporaryDirectory(prefix='.platform-build.',dir=a.output.parent) as tmp:
        tmp=Path(tmp); compiled=tmp/'classes'; target=tmp/'new.jar'
        subprocess.run([a.runtime/'jdk/bin/javac','--release','25','-encoding','UTF-8','-proc:none',
                        '-cp',cp,'-d',compiled,*sources],check=True)
        changed={p.relative_to(compiled).as_posix():p.read_bytes() for p in compiled.rglob('*.class')}
        require(changed and all(n.startswith('me/copimine/') for n in changed),
                'Unexpected compiled additions')
        with zipfile.ZipFile(a.baseline) as baseline, zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED) as out:
            xs=baseline.namelist()
            old=set(xs)
            require(len(xs)==len(old), 'Duplicate baseline entries')
            updates=metadata(baseline.read('fabric.mod.json'),a.mixin,a.entrypoint,changed)
            overrides={n for n in old if matches(n,roots)}
            require(all(r+'.class' in old and r+'.class' in changed for r in roots),
                    'Replacement must pin an existing and a compiled top-level class')
            require(overrides.issubset(changed), f'Missing compiled nested replacements: {overrides-set(changed)}')
            require(old & changed.keys()==overrides, f'Undeclared class collision: {old & changed.keys() - overrides}')
            require(old & assets.keys()==replace_assets, 'Asset overrides differ from reviewed two block models')
            require(not (old & (updates.keys()-{'fabric.mod.json'})), 'Mixin name collides with baseline')
            for info in baseline.infolist():
                n=info.filename
                out.writestr(info, (updates[n] if n in updates else changed[n] if n in overrides
                                   else assets[n] if n in replace_assets else baseline.read(n)))
            for n,data in sorted((changed|assets|updates).items()):
                if n not in old:
                    out.writestr(zipfile.ZipInfo(n),data,compress_type=zipfile.ZIP_DEFLATED)
            unchanged=old-{'fabric.mod.json'}-overrides-replace_assets
        with zipfile.ZipFile(a.baseline) as baseline, zipfile.ZipFile(target) as out:
            after=out.namelist()
            require(len(after)==len(set(after)) and out.testzip() is None, 'Invalid output ZIP')
            require(all(baseline.read(n)==out.read(n) for n in unchanged),'Non-audit contents changed')
            require(len([n for n in after if n.startswith('META-INF/jars/') and n.endswith('.jar')])==1,
                    'Unexpected Fabric dependency layout')
            require(json.loads(out.read('fabric.mod.json'))['version']==VERSION,'Wrong output version')
        target.rename(a.output)
    print(f'PLATFORM_AUDIT_BUILD_PASS version={VERSION} retained={len(unchanged)} overrides={len(overrides)} additions={len(set(changed)-overrides)}')
    print(sha(a.output), a.output)
if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for name in ('runtime','baseline','output'):
        p.add_argument('--'+name, type=lambda s:Path(s).resolve(),required=True)
    p.add_argument('--replace',action='append',default=[])
    p.add_argument('--mixin',action='append',default=[],help='server|client|common:qualified.mixin.Class')
    p.add_argument('--entrypoint',action='append',default=[],help='main|client|server:qualified.Entrypoint')
    build(p.parse_args())
