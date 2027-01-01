"""Combine non-overlapping, verified R133 overlays without modifying the base."""
import argparse, copy, hashlib, json, zipfile
from pathlib import Path
from contextlib import ExitStack

BASE_SHA = '42e4dc3c0c9ef063b0c3200f728acdce93c7e38940b5d98d82b7b178e884ba1f'
def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()

def index(z):
    infos = z.infolist()
    assert len({x.filename for x in infos}) == len(infos), 'duplicate ZIP entry'
    return {x.filename: x for x in infos}

def merge(base, overlays, out):
    assert sha(base) == BASE_SHA, 'wrong base'
    assert not Path(out).exists(), 'refusing overwrite'
    with ExitStack() as stack:
        b = stack.enter_context(zipfile.ZipFile(base))
        bi = index(b)
        changes = {}
        report = {}
        for file in overlays:
            z = stack.enter_context(zipfile.ZipFile(file))
            zi = index(z)
            assert set(bi) <= set(zi), 'unexpected deletion: '+file
            diff = {k for k in zi if k not in bi or z.read(k) != b.read(k)}
            assert all(k.endswith('.class') or k.endswith('.mixins.json') or k in ('fabric.mod.json',) for k in diff), ('unexpected asset change', diff)
            assert not changes.keys() & diff, ('overlapping changes', changes.keys() & diff)
            for k in diff:
                changes[k] = (z, zi[k])
            basename = Path(file).name
            label = {'CopiMine-R134-admin-only.jar':'admin', 'CopiMine-R133-brew-candidate.jar':'brew',
                     'CopiMine-R134-grief-candidate.jar':'rollback'}.get(basename, 'overlay') + '/' + basename
            assert label not in report, 'duplicate logical overlay name'
            report[label] = {'sha256':sha(file), 'entries':sorted(diff)}
        with zipfile.ZipFile(out,'x',allowZip64=True) as w:
            for k, info in bi.items():
                z,i = changes.get(k,(b,info))
                w.writestr(copy.copy(i),z.read(k))
            for k in sorted(changes.keys()-bi.keys()):
                z,i=changes[k]
                w.writestr(copy.copy(i),z.read(k))
        with zipfile.ZipFile(out) as result:
            ri=index(result)
            assert result.testzip() is None
            assert set(ri)==set(bi)|set(changes)
            for k in ri:
                z,_=changes.get(k,(b,None))
                assert result.read(k)==z.read(k),k
        summary={'base':BASE_SHA,'candidate':sha(out),'overlays':report,'total_changes':len(changes),'verified_entries':len(ri)}
        Path(out+'.merge.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
        print(json.dumps(summary,indent=2))
if __name__ == '__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--base',required=True)
    p.add_argument('--out',required=True)
    p.add_argument('overlays',nargs='+')
    a=p.parse_args()
    merge(a.base,a.overlays,a.out)
