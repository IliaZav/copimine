"""Verify flattened artifact against the unmodified integrated CopiMine release."""
from pathlib import Path
import collections, io, json, struct, sys, zipfile

IDS = {'copimine_bone_hud','copimine_iv_audio','copimine_echo_cover',
       'copimine_wave_echo_eyes','copimine_dungeon_progression'}
SKIP={'fabric.mod.json','META-INF/MANIFEST.MF'}

def meta(z):
    return json.loads(z.read('fabric.mod.json'))

def names(z):
    return {i.filename for i in z.infolist() if not i.is_dir()}

def mixins(m, inherited='*'):
    result=set()
    for item in m.get('mixins',[]):
        n = item if isinstance(item,str) else item['config']
        env = '*' if isinstance(item,str) else item.get('environment','*')
        result.add((n, inherited if env=='*' else env))
    return result

def entry_class(ep):
    return (ep if isinstance(ep,str) else ep['value']).split('::')[0].replace('.','/')+'.class'

def check(source, candidate, icon):
    checks=0
    with zipfile.ZipFile(source) as s,zipfile.ZipFile(candidate) as c:
        sm,cm=meta(s),meta(c)
        assert not c.testzip(),'CRC error in candidate'
        cn=names(c)
        assert len(cn)==len([i for i in c.infolist() if not i.is_dir()]),'duplicate archive entries'
        assert (cm['id'],cm['version'],cm['name'])==(sm['id'],sm['version'],sm['name']), 'base mod identity changed'
        nested=[]
        thirdparty=[]
        for j in sm.get('jars',[]):
            with zipfile.ZipFile(io.BytesIO(s.read(j['file']))) as a:
                am=meta(a)
                if am['id'] in IDS: nested.append((j,am))
                else: thirdparty.append(j)
        assert {am['id'] for _,am in nested}==IDS,'source does not contain expected five CopiMine modules'
        assert cm.get('jars',[])==thirdparty,'first-party nested mod entries still present or third-party jar list changed'
        for j in thirdparty:
            assert s.read(j['file'])==c.read(j['file']),'third-party archive was modified'
        assert cm.get('authors')==['Copimine Studio'],'author metadata not set'
        assert cm.get('icon') in cn,'icon missing'
        b=c.read(cm['icon'])
        assert b==Path(icon).read_bytes(),'incorrect official icon'
        assert b[:8]==b'\x89PNG\r\n\x1a\n' and min(struct.unpack('>II',b[16:24]))>=64,'invalid icon'
        checks+=8
        taken={j['file'] for j,_ in nested}
        for n in names(s)-taken-{'fabric.mod.json'}:
            assert s.read(n)==c.read(n),f'base asset/class altered: {n}'
            checks+=1
        expected_mixins=mixins(sm)
        expected_entries={k:list(v) for k,v in sm['entrypoints'].items()}
        for j,am in nested:
            assert j['file'] not in cn,f'nested first-party jar remains: {j}'
            with zipfile.ZipFile(io.BytesIO(s.read(j['file']))) as a:
                for n in names(a)-SKIP:
                    assert n in cn and a.read(n)==c.read(n),f'nested entry lost or altered: {n}'
                    checks+=1
            expected_mixins |= mixins(am,am.get('environment','*'))
            for side,values in am.get('entrypoints',{}).items():
                expected_entries.setdefault(side,[]).extend(values)
        assert cm['entrypoints']==expected_entries,'entrypoint order/content changed'
        assert mixins(cm)==expected_mixins,'mixin environment or content changed'
        assert all(n in cn for n,_ in expected_mixins),'mixin config missing'
        for ep in cm['entrypoints'].values():
            assert all(entry_class(x) in cn for x in ep),'entrypoint class missing'
        assert cm['depends']['fabric-object-builder-api-v1']=='*','Echo dependency lost'
        assert {'copimine_echo_cover','copimine_dungeon_progression'} <= set(cm.get('provides',[])),'cross-runtime module aliases missing'
        print(f'PASS: {checks+6} metadata and byte-preservation assertions; {len(cn)} entries; {len(expected_mixins)} mixins; {sum(map(len,expected_entries.values()))} entrypoints; one first-party mod.')
if __name__=='__main__': check(*sys.argv[1:])
