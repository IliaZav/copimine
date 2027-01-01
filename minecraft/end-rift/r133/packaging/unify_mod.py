"""Flatten CopiMine-owned nested modules into the official primary JAR.

No external downloads, source writes or deployment. Preserves opaque audio, classes,
third-party dependencies, notices and IDs used by the runtime. Strictly fails for
unknown first-party metadata/collisions to prevent silent loss in future releases.
"""
from pathlib import Path
import argparse, io, json, zipfile, re, hashlib, os
from verify_unified import IDS, SKIP, check

SUPPORTED={'schemaVersion','id','version','name','description','environment',
           'depends','entrypoints','mixins'}
ICON_PATH='assets/copimine/icon.png'

def load_meta(z):
    return json.loads(z.read('fabric.mod.json'))

def normalize_constraint(value):
    return value.lstrip('=') if isinstance(value,str) else value

def write_info(dst, zi, data):
    dst.writestr(zi,data)

def add_mixins(meta, sub):
    env=sub.get('environment','*')
    for item in sub.get('mixins',[]):
        cfg={'config':item} if isinstance(item,str) else dict(item)
        cfg_env=cfg.get('environment','*')
        if env!='*':
            if cfg_env not in ('*',env):
                raise ValueError(f'conflicting module/mixin environments: {cfg}')
            cfg['environment']=env
        if cfg not in meta.setdefault('mixins',[]):
            meta['mixins'].append(cfg)

def merge_metadata(meta, sub):
    if sub['schemaVersion']!=1 or set(sub)-SUPPORTED:
        raise ValueError(f'unhandled metadata in {sub["id"]}: {set(sub)-SUPPORTED}')
    env=sub.get('environment','*')
    for side,values in sub.get('entrypoints',{}).items():
        if env!='*' and side!=env:
            raise ValueError(f'{sub["id"]}: entrypoint cannot preserve {env} side: {side}')
        dst=meta['entrypoints'].setdefault(side,[])
        for value in values:
            if value in dst:
                raise ValueError(f'duplicate entrypoint: {value}')
            dst.append(value)
    add_mixins(meta,sub)
    for dep,requirement in sub.get('depends',{}).items():
        if dep==meta['id']:
            if requirement not in ('*',meta['version'],'='+meta['version']):
                raise ValueError(f'incompatible first-party version: {requirement}')
            continue
        if dep in IDS:
            raise ValueError(f'unhandled dependency on merged ID: {dep}')
        old=meta['depends'].setdefault(dep,requirement)
        if normalize_constraint(old)!=normalize_constraint(requirement):
            raise ValueError(f'conflicting required versions for {dep}: {old} vs {requirement}')
    # Only universal aliases are necessary. Client-only modules must not claim to
    # be initialized on a dedicated server. Fabric getAllMods lists the root once.
    if env=='*':
        aliases=meta.setdefault('provides',[])
        if sub['id'] not in aliases: aliases.append(sub['id'])
    meta.setdefault('custom',{}).setdefault('copimine:merged_modules',{})[sub['id']]={
        'version':sub['version'],'environment':env}

def unify(source, output, icon):
    source,output,icon=map(Path,(source,output,icon))
    if source.resolve()==output.resolve() or output.exists():
        raise ValueError('output must be a new independent file')
    icon_bytes=icon.read_bytes()
    if not icon_bytes.startswith(b'\x89PNG\r\n\x1a\n'):
        raise ValueError('expected official PNG icon')
    tmp=output.with_suffix(output.suffix+'.tmp')
    if tmp.exists():
        raise ValueError(f'incomplete output exists: {tmp}')
    try:
        with zipfile.ZipFile(source) as src:
            if src.testzip(): raise ValueError('source CRC failure')
            base=load_meta(src)
            if base['id']!='copimine_rift' or base.get('environment')!='*':
                raise ValueError('input is not universal CopiMine')
            children,third,seen=[],[],set()
            for item in base.get('jars',[]):
                raw=src.read(item['file'])
                with zipfile.ZipFile(io.BytesIO(raw)) as child:
                    sub=load_meta(child)
                    if sub['id'] not in IDS:
                        if sub['id'].startswith('copimine_'):
                            raise ValueError(f'unexpected first-party jar: {sub["id"]}')
                        third.append(item)
                        continue
                    if sub['id'] in seen: raise ValueError(f'duplicate module {sub["id"]}')
                    seen.add(sub['id'])
                    if child.testzip(): raise ValueError(f'nested CRC failure {sub["id"]}')
                    merge_metadata(base,sub)
                    children.append((item,raw))
            if seen!=IDS: raise ValueError(f'missing merged ids: {IDS-seen}')
            base['jars']=third
            base['authors']=['Copimine Studio']
            base['icon']=ICON_PATH
            base.setdefault('custom',{})['copimine:packaging_revision']='unified-v1'
            skip={'fabric.mod.json',*(item['file'] for item,_ in children)}
            used=set()
            with zipfile.ZipFile(tmp,'x',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as dst:
                def put(zi,data):
                    n=zi.filename
                    if zi.is_dir(): return
                    if n.startswith('/') or '..' in n.split('/') or '\\' in n:
                        raise ValueError(f'invalid archive path: {n}')
                    if n in used: raise ValueError(f'duplicate archive path: {n}')
                    if re.match(r'^META-INF/[^/]+\.(?:SF|RSA|DSA|EC)$',n,re.I):
                        raise ValueError(f'cannot safely repack signed content: {n}')
                    used.add(n)
                    write_info(dst,zi,data)
                for zi in src.infolist():
                    if zi.filename not in skip and not zi.is_dir():
                        put(zi,src.read(zi))
                for item,raw in children:
                    with zipfile.ZipFile(io.BytesIO(raw)) as child:
                        for zi in child.infolist():
                            if zi.filename in SKIP or zi.is_dir(): continue
                            put(zi,child.read(zi))
                if ICON_PATH in used: raise ValueError('existing icon path collision')
                stamp=src.getinfo('fabric.mod.json').date_time
                info=zipfile.ZipInfo(ICON_PATH,stamp)
                info.compress_type=zipfile.ZIP_DEFLATED
                dst.writestr(info,icon_bytes)
                info=zipfile.ZipInfo('fabric.mod.json',stamp)
                info.compress_type=zipfile.ZIP_DEFLATED
                dst.writestr(info,json.dumps(base,ensure_ascii=False,indent=2)+'\n')
        check(source,tmp,icon)
        os.replace(tmp,output)
        print('SHA256',hashlib.sha256(output.read_bytes()).hexdigest(),output)
    except BaseException:
        tmp.unlink(missing_ok=True)
        raise

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--source',required=True)
    p.add_argument('--output',required=True)
    p.add_argument('--icon',required=True)
    a=p.parse_args()
    unify(a.source,a.output,a.icon)
