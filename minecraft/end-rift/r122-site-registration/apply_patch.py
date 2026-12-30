"""Add only the isolated whitelist synchronizer and server entrypoint to a verified JAR copy."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

ENTRY = "me.copimine.fabric.auth.IdentityWhitelistSync"
CLASS = ENTRY.replace('.', '/') + '.class'

def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def patch(base, classes, output, expected):
    if base.resolve() == output.resolve() or output.exists():
        raise ValueError('Output must be an unused separate copy')
    if sha(base) != expected: raise ValueError('Base SHA mismatch')
    source = classes / CLASS
    assert source.is_file() and source.read_bytes()[:4] == b'\xca\xfe\xba\xbe'
    with ZipFile(base) as old, ZipFile(output,'w') as new:
        names = old.namelist()
        assert len(names) == len(set(names)) and CLASS not in names
        manifest = json.loads(old.read('fabric.mod.json'))
        assert manifest['id'] == 'copimine_rift' and ENTRY not in manifest['entrypoints']['server']
        manifest['entrypoints']['server'].append(ENTRY)
        for entry in old.infolist():
            value = (json.dumps(manifest,ensure_ascii=False,indent=2).encode('utf-8') if entry.filename == 'fabric.mod.json' else old.read(entry))
            new.writestr(entry,value)
        new.write(source, CLASS)
    with ZipFile(base) as old, ZipFile(output) as new:
        assert new.testzip() is None
        assert set(new.namelist()) == set(old.namelist()) | {CLASS}
        assert all(old.read(n)==new.read(n) for n in old.namelist() if n!='fabric.mod.json')
    print('base SHA256',expected,'output SHA256',sha(output))

if __name__ == '__main__':
    p=argparse.ArgumentParser();p.add_argument('base',type=Path);p.add_argument('classes',type=Path);p.add_argument('output',type=Path);p.add_argument('--expect-sha256',required=True)
    a=p.parse_args();patch(a.base,a.classes,a.output,a.expect_sha256)
