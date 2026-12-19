#!/usr/bin/env python3
"""Build a narrowly scoped local Fabric election+moderation game candidate. No deployment."""
import argparse,copy,hashlib,json,os,tempfile,zipfile
from pathlib import Path,PurePosixPath
BASE='d0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02'
VERSION='0.15.0+26.4'
MANIFEST='fabric.mod.json'
MOD_CONFIG='copimine.moderation.server.mixins.json'
MOD_CLASS='me.copimine.fabric.moderation.ModerationModule'
E_NATIVE='me/copimine/fabric/platform/NativeSiteModule.class'

def H(x):
    return hashlib.sha256(x).hexdigest()
def sha(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def info(z):
    d={}
    for i in z.infolist():
        n=i.filename
        if n in d or not n or n.startswith('/') or '..' in PurePosixPath(n).parts or '\\' in n:raise ValueError('invalid ZIP member')
        d[n]=i
    return d
def m(z):
    return json.loads(z.read(MANIFEST))
def real_diff(b,layer,manifest_ok=False):
    a=info(b);t=info(layer)
    if set(a)-set(t):raise ValueError('candidate removes old assets')
    return {n for n in t if (manifest_ok or n!=MANIFEST) and (n not in a or layer.read(n)!=b.read(n))}
def make(a):
    spec_e=json.loads(a.elections_scope.read_text())
    spec_m=json.loads(a.moderation_scope.read_text())
    if a.out.exists() or a.audit.exists():raise ValueError('refusing to alter an existing result')
    if sha(a.base)!=BASE or any(x['baseSha256']!=BASE for x in (spec_e,spec_m)):raise ValueError('not the 0.14.9 production parent')
    for jar,spec in ((a.elections,spec_e),(a.moderation,spec_m)):
        if sha(jar)!=spec['candidateSha256']:raise ValueError(f'not pinned: {jar.name}')
    with zipfile.ZipFile(a.base) as b,zipfile.ZipFile(a.elections) as e,zipfile.ZipFile(a.moderation) as g:
        baseline=m(b)
        if baseline['id']!='copimine_rift' or baseline['version']!='0.14.9+26.4':raise ValueError('wrong base Fabric metadata')
        if m(e)!=baseline or spec_e['manifestChanges'] or spec_e['mixinChanges']:raise ValueError('elections modified metadata')
        final_meta=copy.deepcopy(baseline)
        assert MOD_CLASS not in final_meta['entrypoints']['server']
        final_meta['entrypoints']['server'].append(MOD_CLASS)
        final_meta['mixins'].append({'config':MOD_CONFIG,'environment':'server'})
        if m(g)!=final_meta:raise ValueError('moderation enables some extra configuration')
        estate=real_diff(b,e);gstate=real_diff(b,g,True)
        if estate!=set(spec_e['entries']) or gstate!=set(spec_m['changed']) or estate&gstate:
            raise ValueError('layer scope mismatch or conflict')
        bad_e=[n for n in estate if n!=E_NATIVE and not (n.startswith('me/copimine/fabric/election/') and n.endswith('.class'))]
        bad_g=[n for n in gstate if n not in (MOD_CONFIG,MANIFEST) and not (n.startswith('me/copimine/fabric/moderation/') and n.endswith('.class'))]
        if bad_e or bad_g or E_NATIVE not in estate or MOD_CONFIG not in gstate:raise ValueError('unapproved feature area')
        extra={n:e.read(n) for n in sorted(estate)}
        if {n:H(x) for n,x in extra.items()}!=spec_e['entries']:raise ValueError('unverified election class')
        extra.update((n,g.read(n)) for n in sorted(gstate-{MANIFEST}))
        for label,val in extra.items():
            if label.endswith('.class') and (val[:4]!=bytes.fromhex('cafebabe') or int.from_bytes(val[6:8],'big')!=69):
                raise ValueError('not a Java 25 class')
            if label==MOD_CONFIG:json.loads(val)
        final_meta['version']=VERSION
        extra[MANIFEST]=(json.dumps(final_meta,ensure_ascii=False,indent=2)+'\n').encode()
        ientries=info(b)
        fd,p=tempfile.mkstemp(prefix='.'+a.out.name+'.',dir=a.out.parent);os.close(fd);p=Path(p)
        try:
            with zipfile.ZipFile(p,'w',compression=zipfile.ZIP_DEFLATED) as out:
                for n,i in ientries.items():out.writestr(copy.copy(i),extra[n] if n in extra else b.read(i))
                for n in sorted(set(extra)-set(ientries)):
                    i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED
                    out.writestr(i,extra[n])
            with zipfile.ZipFile(p) as out:
                if out.testzip() is not None or real_diff(b,out,True)!=set(extra) or m(out)!=final_meta:
                    raise ValueError('scoped build read-back did not match limits')
                if any(H(out.read(n))!=H(v) for n,v in extra.items()):raise ValueError('compiled member changed during assembly')
            os.link(p,a.out)
        finally:p.unlink(missing_ok=True)
    data={'baseSha256':BASE,'localCandidateSha256':sha(a.out),'version':VERSION,'changed':{n:H(v) for n,v in sorted(extra.items())},
          'electionsLayer':spec_e['candidateSha256'],'moderationLayer':spec_m['candidateSha256'],
          'separateObserveOnlyDefenseNotEmbedded':True,'ARBankCheckoutCodeUnchanged':True}
    with a.audit.open('x') as out:json.dump(data,out,indent=2);out.write('\n')
    print(f"COPIMINE_LOCAL_GAME_COMPOSE_PASS version={VERSION} paths={len(extra)} sha256={data['localCandidateSha256']} prod=false")
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for a in ('base','elections','elections_scope','moderation','moderation_scope','out','audit'):p.add_argument(a,type=Path)
    make(p.parse_args())
