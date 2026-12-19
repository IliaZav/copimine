#!/usr/bin/env python3
"""Merge narrowly reviewed 26.4 wave layers, never change the approved parent JAR."""
from pathlib import Path, PurePosixPath
import argparse, copy, hashlib, json, os, re, tempfile, zipfile

MANIFEST='fabric.mod.json'
PARENT='8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df'
VERSION='0.14.9+26.4'

def sha(path):
    with Path(path).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()

def entries(z):
    out={}
    for i in z.infolist():
        n=i.filename
        if not n or n in out or n.startswith('/') or '\\' in n or '..' in PurePosixPath(n).parts:
            raise ValueError(f'unsafe/ambiguous entry {n!r}')
        out[n]=i
    return out

def approved(name):
    return (re.fullmatch(r'copimine\.[a-z0-9._-]+[.]mixins[.]json',name) or
            name.startswith(('me/copimine/fabric/','me/copimine/client/','me/copimine/patch/wave7/')) and name.endswith('.class') or
            name.startswith(('assets/copimine/','assets/copimineclient/')) and name.endswith(('.png','.png.mcmeta','.json','.fsh','.vsh','.ogg')))

def check_payload(name,data):
    if name.endswith('.class') and (data[:4]!=bytes.fromhex('cafebabe') or len(data)<10 or int.from_bytes(data[6:8],'big')>69):
        raise ValueError(f'bad Java 25 payload {name}')
    if name.endswith('.png') and not data.startswith(bytes.fromhex('89504e470d0a1a0a')):
        raise ValueError(f'bad PNG {name}')
    if name.endswith('.json') or name.endswith('.mcmeta'):json.loads(data)

def decorations(raw):
    result=[]
    for name,side in raw.items():
        if not name.endswith('.mixins.json') or not approved(name) or side not in ('server','client','*'):
            raise ValueError(f'bad additive mixin declaration {name!r} {side!r}')
        result.append({'config':name,'environment':side})
    return result

def show_conflict(old,added,side):
    names=[(x if isinstance(x,str) else x.get('config')) for x in old+added]
    if any(not isinstance(n,str) for n in names) or len(names)!=len(set(names)):
        raise ValueError(f'{side} mixin config conflict')

def compose(plan,output):
    base=Path(plan['base']).resolve(); output=Path(output).resolve()
    if sha(base)!=PARENT or os.path.lexists(output):raise ValueError('bad baseline or output exists')
    overlay={}; regs=[]
    with zipfile.ZipFile(base) as b:
        prior=entries(b); meta=json.loads(b.read(MANIFEST))
        if meta.get('id')!='copimine_rift' or meta.get('version')!='0.14.8+26.4':raise ValueError('unexpected Fabric parent')
        parent_regs=meta.get('mixins',[])
        for layer in plan['layers']:
            label=layer['name']; path=Path(layer['file']).resolve(); pin=layer['sha256']; mode=layer['mode']; allowed=layer['paths']
            if not re.fullmatch('[a-z0-9-]+',label) or not re.fullmatch('[a-f0-9]{64}',pin) or sha(path)!=pin:
                raise ValueError(f'layer {label} not pinned')
            if not allowed or len(set(allowed))!=len(allowed) or any(not approved(n) for n in allowed):
                raise ValueError(f'layer {label} has an invalid explicit scope')
            more=decorations(layer.get('registrations',{}))
            if any(m['config'] not in allowed for m in more):raise ValueError(f'layer {label} lacks declared mixin files')
            show_conflict(parent_regs+regs,more,label)
            with zipfile.ZipFile(path) as patch:
                pi=entries(patch)
                if mode=='thin':
                    actual=set(pi)
                elif mode=='full':
                    if (left:=set(prior)-set(pi)):raise ValueError(f'layer {label} removed {left}')
                    actual={n for n in pi if n!=MANIFEST and (n not in prior or patch.read(n)!=b.read(n))}
                    pmeta=json.loads(patch.read(MANIFEST)); expected=copy.deepcopy(meta);expected['mixins']=parent_regs+more
                    if pmeta!=expected:raise ValueError(f'layer {label} changes Fabric metadata beyond its declaration')
                else:raise ValueError(f'layer {label} has bad package kind')
                if set(allowed)!=actual:raise ValueError(f'layer {label} unexpected={sorted(actual-set(allowed))} missing={sorted(set(allowed)-actual)}')
                if collisions:=set(overlay)&actual:raise ValueError(f'layer {label} overlaps {sorted(collisions)}')
                for name in sorted(actual):
                    data=patch.read(name);check_payload(name,data);overlay[name]=data
            regs+=more
            print(f'WAVE_LAYER_PASS {label} paths={len(actual)} sha256={pin}',flush=True)
        if not overlay:raise ValueError('no changes')
        meta['mixins']=parent_regs+regs;meta['version']=VERSION
        fd,tmp=tempfile.mkstemp(prefix='.'+output.name+'.',dir=output.parent);os.close(fd);tmp=Path(tmp)
        try:
            with zipfile.ZipFile(tmp,'w',compression=zipfile.ZIP_DEFLATED) as out:
                for name,info in prior.items():
                    data=(json.dumps(meta,indent=2,ensure_ascii=False)+'\n').encode() if name==MANIFEST else overlay.get(name)
                    if data is None:data=b.read(info)
                    out.writestr(copy.copy(info),data)
                for name in sorted(set(overlay)-set(prior)):
                    info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED
                    out.writestr(info,overlay[name])
            with zipfile.ZipFile(tmp) as final:
                actual={n for n in final.namelist() if n!=MANIFEST and (n not in prior or final.read(n)!=b.read(n))}
                if final.testzip() is not None or not set(prior)<=set(entries(final)) or actual!=set(overlay) or json.loads(final.read(MANIFEST))!=meta:
                    raise ValueError('integrated readback failed')
            os.link(tmp,output)
        finally:tmp.unlink(missing_ok=True)
    checksum=sha(output)
    print(f'COPIMINE_WAVES_0149_COMPOSE_PASS unchanged_parent={PARENT} changes={len(overlay)} additive_mixins={len(regs)} SHA256={checksum}',flush=True)
    return {"sha256":checksum,"version":VERSION,"bytes":output.stat().st_size,"changed":sorted(overlay),"mixinAdditions":regs,
            "entryHashes":{name:hashlib.sha256(data).hexdigest() for name,data in sorted(overlay.items())}}

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('plan',type=Path);p.add_argument('output',type=Path);p.add_argument('--receipt',type=Path)
    a=p.parse_args();plan=json.loads(a.plan.read_text());out=compose(plan,a.output)
    if a.receipt:
        with a.receipt.open('x') as f:json.dump(out,f,indent=2);f.write('\n')
if __name__=='__main__':main()
