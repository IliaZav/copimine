#!/usr/bin/env python3
"""Merge two reviewed, disjoint terminal overlays of the exact last tested AR build."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

BASE_SHA = '5a229a6389caa8c061a0c796153c14259ed07425619ccfb951228c2afddf28d4'
MANIFEST = 'fabric.mod.json'
MIXINS = 'copimine.seal-collapse.server.mixins.json'
CLIENT = {f'me/copimine/client/{name}.class' for name in (
    'SealCeilingRift', 'SealArenaRevealMesh', 'SealArenaRevealRenderer')}
SERVER = {f'me/copimine/fabric/event/{name}.class' for name in (
    'SealCollapseSchedule', 'SealPresentationRoof', 'SealVaultRibCells',
    'mixin/SealCollapsePacingMixin', 'mixin/SealDirectorPresentationRoofMixin',
    'mixin/SealVaultPreflightMixin', 'mixin/SealVaultRibCellsMixin')} | {MIXINS}


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def inventory(z):
    entries = {i.filename: i for i in z.infolist()}
    if len(entries) != len(z.infolist()):
        raise ValueError(f'{z.filename}: duplicate ZIP path')
    return entries


def verify(base, overlay, added, modified):
    b, o = inventory(base), inventory(overlay)
    actual_added = set(o) - set(b)
    removed = set(b) - set(o)
    changed = {n for n in b.keys() & o.keys() if base.read(b[n]) != overlay.read(o[n])}
    if (actual_added, removed, changed) != (added, set(), modified):
        raise ValueError(f'{overlay.filename}: unexpected delta {actual_added=}; {removed=}; {changed=}')


def server_meta(base):
    result = json.loads(base.read(MANIFEST))
    result['mixins'].append({'config': MIXINS, 'environment': 'server'})
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('base', type=Path)
    parser.add_argument('server', type=Path)
    parser.add_argument('client', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--server-sha', required=True)
    parser.add_argument('--client-sha', required=True)
    args = parser.parse_args()
    sources = (args.base, args.server, args.client)
    if args.output.resolve() in {p.resolve() for p in sources} or args.output.exists():
        parser.error('output must be a new path and not overwrite any input')
    for path, want in zip(sources, (BASE_SHA, args.server_sha, args.client_sha), strict=True):
        actual = digest(path)
        if actual != want:
            parser.error(f'{path}: wrong SHA256 ({actual})')
        print(f'INPUT_OK {actual} {path.name}')
    tmp = args.output.with_name(f'.{args.output.name}.tmp')
    if tmp.exists():
        parser.error(f'not overwriting {tmp}')
    try:
        with zipfile.ZipFile(args.base) as b, zipfile.ZipFile(args.server) as s, zipfile.ZipFile(args.client) as c:
            verify(b, s, SERVER, {MANIFEST})
            verify(b, c, set(), CLIENT)
            manifest = server_meta(b)
            assert manifest == json.loads(s.read(MANIFEST)), 'listener registration or version unexpectedly changed'
            assert manifest['version'] == '0.14.4+26.4'
            config = json.loads(s.read(MIXINS))
            assert config['required'] and config['compatibilityLevel'] == 'JAVA_25'
            assert config['injectors']['defaultRequire'] == 1
            manifest['version'] = '0.14.5+26.4'
            with zipfile.ZipFile(tmp, 'x', zipfile.ZIP_DEFLATED) as out:
                for name, info in inventory(b).items():
                    if name == MANIFEST:
                        data = (json.dumps(manifest, ensure_ascii=False, indent=2) + '\n').encode()
                    elif name in CLIENT:
                        data = c.read(name)
                    else:
                        data = b.read(info)
                    out.writestr(info, data)
                for name in sorted(SERVER):
                    out.writestr(s.getinfo(name), s.read(name))
        with zipfile.ZipFile(args.base) as b, zipfile.ZipFile(tmp) as out:
            assert out.testzip() is None
            verify(b, out, SERVER, CLIENT | {MANIFEST})
            assert json.loads(out.read(MANIFEST)) == manifest
        tmp.replace(args.output)
    finally:
        if tmp.exists():
            tmp.unlink()
    print('COMPOSITION_OK new=8 changed=4 removed=0; base economy/items/packets byte-identical')
    print('MOD_VERSION 0.14.5+26.4')
    print(f'CANDIDATE_SHA256 {digest(args.output)}')


if __name__ == '__main__':
    main()
