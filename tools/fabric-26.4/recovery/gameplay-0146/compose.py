#!/usr/bin/env python3
"""Deterministically compose reviewed CopiMine release layers. Never update an old JAR."""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import os
import re
import tempfile
import zipfile
from pathlib import Path, PurePosixPath

MANIFEST = 'fabric.mod.json'
PATCHABLE_META = {'entrypoints', 'mixins'}


def digest(path):
    with Path(path).open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def require_hash(path, want):
    if not isinstance(want, str) or not re.fullmatch(r'[0-9a-f]{64}', want) or digest(path) != want:
        raise ValueError(f'SHA mismatch: {Path(path).name}')


def index(z):
    result = {}
    for i in z.infolist():
        n = i.filename
        if n in result or not n or '\\' in n or n.startswith('/') or '..' in PurePosixPath(n).parts:
            raise ValueError(f'ambiguous ZIP member: {n!r}')
        result[n] = i
    if MANIFEST not in result:
        raise ValueError('Fabric manifest missing')
    return result


def key(v):
    return json.dumps(v, ensure_ascii=False, sort_keys=True, separators=(',', ':'))


def suffix(before, after, label):
    if not isinstance(before, list) or not isinstance(after, list) or after[:len(before)] != before:
        raise ValueError(f'{label} must be append-only')
    encoded = [key(v) for v in after]
    if len(set(encoded)) != len(encoded):
        raise ValueError(f'duplicate registration: {label}')
    return after[len(before):]


def extended(before, after, final, label):
    tail = suffix(before, after, label)
    identifiers = {key(v) for v in final}
    for value in tail:
        if key(value) in identifiers:
            raise ValueError(f'metadata overlap in {label}')
    return [*final, *tail]


def manifest_merge(prior, newer, merged, release_version):
    for name in set(prior) | set(newer):
        if name == "version" and newer.get(name) in (prior.get(name), release_version):
            continue
        if name not in PATCHABLE_META and (name not in prior or name not in newer or prior[name] != newer[name]):
            raise ValueError(f'manifest field is not an allowed extension: {name}')
    old_mixins, new_mixins = prior.get('mixins', []), newer.get('mixins', [])
    if old_mixins != new_mixins:
        merged['mixins'] = extended(old_mixins, new_mixins, merged.get('mixins', []), 'mixins')
    start, end = prior.get('entrypoints', {}), newer.get('entrypoints', {})
    if not isinstance(start, dict) or not isinstance(end, dict) or set(start) - set(end):
        raise ValueError('existing entrypoint groups cannot be removed')
    for k, entries in end.items():
        if start.get(k, []) != entries:
            bag = merged.setdefault('entrypoints', {})
            bag[k] = extended(start.get(k, []), entries, bag.get(k, []), f'entrypoints/{k}')


def diffs(prior, p, new, n):
    removed = set(p) - set(n)
    if removed:
        raise ValueError(f'jar removals prohibited: {sorted(removed)}')
    return {path for path in n if path != MANIFEST and (path not in p or prior.read(p[path]) != new.read(n[path]))}


def validate_added_metadata(base_meta, final_meta, paths):
    for entry in suffix(base_meta.get('mixins', []), final_meta.get('mixins', []), 'mixins'):
        if not isinstance(entry, (str, dict)):
            raise ValueError('unknown mixin registration')
        cfg = entry if isinstance(entry, str) else entry.get('config')
        if not isinstance(cfg, str) or not cfg.endswith('.json') or cfg not in paths:
            raise ValueError(f'missing mixture configuration: {cfg!r}')
        if isinstance(entry, dict) and entry.get('environment') not in ('server', 'client', '*'):
            raise ValueError(f'unknown mixin configuration environment: {cfg}')
    # Fabric may name non-default language adapters in map entries. New Java layers use literal classes.
    old = base_meta.get('entrypoints', {})
    for side, entries in final_meta.get('entrypoints', {}).items():
        for entry in suffix(old.get(side, []), entries, f'entrypoints/{side}'):
            if not isinstance(entry, str) or not entry or ' ' in entry:
                raise ValueError(f'expected Java entrypoint name in {side}')
            binary = entry.split('::', 1)[0].replace('.', '/') + '.class'
            if binary not in paths:
                raise ValueError(f'missing declared Java entrypoint: {binary}')


def compose(base, base_sha, layers, output, version):
    """Layers tuple: label, input JAR, reviewed overlay JAR, exact path allowlist, input SHA, overlay SHA."""
    base, output = Path(base), Path(output)
    if os.path.lexists(output):
        raise ValueError(f'will not overwrite {output.name}')
    if not re.fullmatch(r'0\.14\.6(?:[-.][A-Za-z0-9.]+)?\+26\.4', version):
        raise ValueError('unexpected release version')
    require_hash(base, base_sha)
    if not layers:
        raise ValueError('specify at least one approved changed layer')
    allowed_parents = {base_sha}
    changed = {}
    with zipfile.ZipFile(base) as b:
        baseline = index(b)
        base_meta = json.loads(b.read(MANIFEST))
        if base_meta.get('id') != 'copimine_rift' or base_meta.get('version') != '0.14.5+26.4':
            raise ValueError('unexpected CopiMine base metadata')
        merged = copy.deepcopy(base_meta)
        for name, old, new, permitted, old_hash, new_hash in layers:
            if old_hash not in allowed_parents:
                raise ValueError(f'{name} has no verified layer parent SHA')
            allowed_paths = set(permitted)
            if len(allowed_paths) != len(permitted) or not allowed_paths or MANIFEST in allowed_paths:
                raise ValueError(f'{name} invalid explicit allowlist')
            require_hash(old, old_hash)
            require_hash(new, new_hash)
            with zipfile.ZipFile(old) as op, zipfile.ZipFile(new) as np:
                pi, ni = index(op), index(np)
                actual = diffs(op, pi, np, ni)
                if actual != allowed_paths:
                    raise ValueError(f'{name} allowlist mismatch: unapproved={sorted(actual-allowed_paths)} missing={sorted(allowed_paths-actual)}')
                overlaps = actual & set(changed)
                if overlaps:
                    raise ValueError(f'{name} cross-layer overlap: {sorted(overlaps)}')
                manifest_merge(json.loads(op.read(MANIFEST)), json.loads(np.read(MANIFEST)), merged, version)
                for n in actual:
                    changed[n] = (ni[n], np.read(ni[n]))
            allowed_parents.add(new_hash)
            print(f'LAYER {name}: {len(actual)} paths {new_hash}')
        validate_added_metadata(base_meta, merged, set(baseline) | set(changed))
        merged['version'] = version
        data = (json.dumps(merged, ensure_ascii=False, indent=2) + '\n').encode()
        with tempfile.NamedTemporaryFile(prefix=f'.{output.name}.', dir=output.parent, delete=False) as ff:
            temp = Path(ff.name)
        try:
            with zipfile.ZipFile(temp, 'w', compression=zipfile.ZIP_DEFLATED) as out:
                for n, i in baseline.items():
                    if n == MANIFEST:
                        value = data
                    elif n in changed:
                        value = changed[n][1]
                    else:
                        value = b.read(i)
                    out.writestr(copy.copy(i), value)
                for n in sorted(set(changed) - set(baseline)):
                    out.writestr(copy.copy(changed[n][0]), changed[n][1])
            with zipfile.ZipFile(temp) as out:
                if out.testzip() is not None or diffs(b, baseline, out, index(out)) != set(changed) or json.loads(out.read(MANIFEST)) != merged:
                    raise ValueError('integrated readback failed')
            # Hard link succeeds atomically only if the release path is still absent.
            os.link(temp, output)
        finally:
            temp.unlink(missing_ok=True)
    sha = digest(output)
    print(f'COMPOSE_PASS base={base_sha} exact_scope={len(changed)} excludes_manifest=true SHA256={sha}')
    return sha


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--config', required=True, type=Path)
    p.add_argument('--output', required=True, type=Path)
    args = p.parse_args()
    plan = json.loads(args.config.read_text())
    directory = args.config.resolve().parent
    specs = [tuple((item['name'], directory/item['input_jar'], directory/item['output_jar'], item['paths'],
              item['input_sha256'], item['output_sha256'])) for item in plan['layers']]
    compose(directory/plan['base_jar'], plan['base_sha256'], specs, args.output, plan['version'])


if __name__ == '__main__':
    main()
