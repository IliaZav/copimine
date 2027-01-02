import argparse, hashlib, json, zipfile
from pathlib import Path
BASE_SHA='130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd'
def sha(p):
    with open(p,'rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def append_only(old, new, dest):
    if old==new: return
    assert type(old)==type(new)==type(dest)
    if isinstance(old,dict):
        assert old.keys()==new.keys(), ('metadata keys',old.keys(),new.keys())
        for key in old: append_only(old[key],new[key],dest[key])
    elif isinstance(old,list):
        assert new[:len(old)]==old, 'metadata list replaced or reordered'
        for value in new[len(old):]:
            if value not in dest: dest.append(value)
    else: raise AssertionError(('metadata scalar changed',old,new))
def main():
    p=argparse.ArgumentParser()
    p.add_argument('--base', required=True,type=Path)
    p.add_argument('--out',required=True,type=Path)
    p.add_argument('--patch',nargs=2,action='append',required=True,metavar=('JAR','SHA'))
    a=p.parse_args()
    assert sha(a.base)==BASE_SHA
    assert not a.out.exists(), 'output already exists'
    with zipfile.ZipFile(a.base) as b:
        bi={i.filename:i for i in b.infolist()}
        assert len(bi)==len(b.infolist())
        base={n:b.read(n) for n in bi}
        assert b.testzip() is None
        merged=dict(base); info=dict(bi); owner={}
        fm=json.loads(base['fabric.mod.json']); fm2=json.loads(base['fabric.mod.json'])
        for path, digest in a.patch:
            assert sha(path)==digest, ('patch hash',path)
            with zipfile.ZipFile(path) as patch:
                pi={i.filename:i for i in patch.infolist()}
                assert len(pi)==len(patch.infolist())
                assert bi.keys()<=pi.keys(), ('deleted entries',bi.keys()-pi.keys())
                assert patch.testzip() is None
                changes=[]
                for name,zi in pi.items():
                    data=patch.read(name)
                    if base.get(name)==data: continue
                    changes.append(name)
                    if name=='fabric.mod.json':
                        new=json.loads(data)
                        # The only expected shared metadata edits are appended
                        # mixin configs and entrypoints, never identity or deps.
                        assert {k:v for k,v in fm.items() if k not in ('mixins','entrypoints')}=={k:v for k,v in new.items() if k not in ('mixins','entrypoints')}
                        append_only(fm['mixins'],new['mixins'],fm2['mixins'])
                        append_only(fm['entrypoints'],new['entrypoints'],fm2['entrypoints'])
                        continue
                    assert name not in owner or merged[name]==data, ('conflicting patch',name,owner.get(name),path)
                    owner[name]=str(path); merged[name]=data; info[name]=zi
                print('PATCH',path,digest,len(changes),json.dumps(changes))
        if fm!=fm2: merged['fabric.mod.json']=(json.dumps(fm2,indent=2,ensure_ascii=False)+'\n').encode()
        with zipfile.ZipFile(a.out,'w') as out:
            for n,data in merged.items(): out.writestr(info[n],data)
        with zipfile.ZipFile(a.out) as out:
            assert len(out.infolist())==len(merged)
            assert all(out.read(n)==data for n,data in merged.items())
            assert out.testzip() is None
        diff=sorted(n for n,v in merged.items() if base.get(n)!=v)
        report={'base_sha':BASE_SHA,'sha256':sha(a.out),'size':a.out.stat().st_size,'changed':diff,'entries':len(merged),'patches':a.patch}
        a.out.with_suffix('.integration.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
        print(json.dumps(report,indent=2))
if __name__=='__main__': main()
