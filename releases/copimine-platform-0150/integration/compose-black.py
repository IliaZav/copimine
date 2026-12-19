#!/usr/bin/env python3
"""Merge only reviewed Black election, quota and CM candidate paths against the known local baseline.
This prepares an isolated source tree; no network, server, databases or payment actions.
"""
from pathlib import Path, PurePosixPath
import argparse, difflib, hashlib, json, shutil

BRANCHES={
 "elections":{
    "web/app.py","web/election_web.py","templates/admin.html","templates/base.html",
    "templates/election_admin.html","templates/election_retry.html","templates/elections.html",
    "static/elections.css","static/site.css","deploy/nginx/copimine-black-public.conf","deploy/web.env.example",
 },
 "quota":{
    "web/account.py","web/app.py","web/migrate.py","web/quota.py","web/quota.sql","web/quota_admin.py",
    "templates/admin-quota.html","templates/admin.html",
 },
 "cm":{
    "web/app.py","web/cm_admin.py","web/cm_admin.sql","web/migrate.py",
    "templates/admin-cm.html","templates/admin.html","deploy/web.env.example",
 },
}
ROOTS=("web","static","templates","deploy","tests","requirements.txt","requirements-test.txt","constraints-verified.txt")
PATHS=("web","static","templates","deploy")
IGNORE=shutil.ignore_patterns("__pycache__","*.pyc",".pytest_cache")
SHARED_IMPORT="from . import account,admin,bank,bridge,web_accounts\n"

def sha(blob):
    return hashlib.sha256(blob).hexdigest()

def walk(scope):
    for anchor in PATHS:
        segment=scope/anchor
        if not segment.exists():continue
        for p in segment.rglob("*"):
            rel=p.relative_to(scope).as_posix()
            if any(part in ('__pycache__','.pytest_cache') for part in PurePosixPath(rel).parts) or rel.endswith('.pyc'):
                continue
            if p.is_symlink():raise ValueError(f'no symbolic file allowed: {rel}')
            if p.is_file():yield rel,p.read_bytes()

def lines(data):
    return data.decode('utf-8').splitlines(keepends=True)

def merge_text(name,base,revisions):
    before=lines(base)
    edits={}
    for layer,raw in revisions:
        arr=lines(raw)
        for tag,i,j,k,l in difflib.SequenceMatcher(None,before,arr,autojunk=False).get_opcodes():
            if tag=='equal':continue
            edits.setdefault((i,j),[]).append((layer,arr[k:l]))
    end=0; dest=[]
    for (a,b),changes in sorted(edits.items()):
        if a<end:raise ValueError(f'{name}: overlapping line ranges around {a}')
        dest.extend(before[end:a])
        texts=list(dict.fromkeys(tuple(x) for _,x in changes))
        if len(texts)==1:replacement=texts[0]
        elif name=="web/app.py" and before[a:b]==[SHARED_IMPORT]:
            added={'elections':'election_web','quota':'quota_admin','cm':'cm_admin'}
            stem="from . import "
            approved=SHARED_IMPORT[len(stem):].strip().split(",")
            extras=[]
            for layer,x in changes:
                if len(x)!=1 or not x[0].startswith(stem):raise ValueError("unexpected import format")
                names=x[0][len(stem):].strip().split(",")
                member=added[layer]
                if names.count(member)!=1 or [n for n in names if n!=member]!=approved:
                    raise ValueError(f'{name}: new import outside exact scope for {layer}')
                extras.append(member)
            replacement=[stem+','.join(approved+extras)+'\n']
        elif name=="web/app.py" and before[a:b]==["def create_app(cfg=None):\n"]:
            expected={"def create_app(cfg=None, *, election_options=None):\n","def create_app(cfg=None,cm_settings=None):\n"}
            if any(not x[0] in expected for _,x in changes):raise ValueError("unexpected app option")
            first=[]
            for _,x in changes:first.extend(x[1:])
            replacement=["def create_app(cfg=None,cm_settings=None, *, election_options=None):\n",*first]
        elif a==b:
            # One position may append independent lines, ordered by explicit overlay order.
            replacement=[line for block in texts for line in block]
        else:
            raise ValueError(f'{name}: conflicting approved edit at {a}:{b}')
        dest.extend(replacement);end=b
    dest.extend(before[end:])
    return ''.join(dest).encode('utf-8')

def compose(base,forks,dest):
    if dest.exists() or dest==base or base in dest.parents:
        raise ValueError("use a new independent output directory")
    common=dict(walk(base))
    layers={}; report={"baseAppSha256":sha(common["web/app.py"]),"layers":{},"combined":{}}
    for team in BRANCHES:
        changed={n:d for n,d in walk(forks[team]) if common.get(n)!=d}
        if set(changed)!=BRANCHES[team]:
            raise ValueError(f"unapproved or missing paths for {team}: +{sorted(set(changed)-BRANCHES[team])} -{sorted(BRANCHES[team]-set(changed))}")
        removed=[n for n in common if n.split('/')[0] in ('web','templates','static') and not (forks[team]/n).is_file()]
        if removed:raise ValueError(f'unexpected missing original files for {team}: {removed}')
        layers[team]=changed
        report['layers'][team]={n:sha(d) for n,d in sorted(changed.items())}
    dest.mkdir()
    for path in ROOTS:
        source=base/path
        if not source.exists():continue
        if source.is_dir():shutil.copytree(source,dest/path,ignore=IGNORE)
        elif source.is_file():shutil.copy2(source,dest/path)
    changed=list(sorted(set().union(*(set(d) for d in layers.values()))))
    for label in changed:
        revisions=[(team,d[label]) for team,d in layers.items() if label in d]
        if len(revisions)==1:out=revisions[0][1]
        elif label in common:out=merge_text(label,common[label],revisions)
        else:raise ValueError(f'unexpected double addition {label}')
        file=dest/label
        file.parent.mkdir(parents=True,exist_ok=True)
        file.write_bytes(out)
        report['combined'][label]=sha(out)
    readback=dict(walk(dest))
    if set(common)-set(readback) or {n for n,d in readback.items() if common.get(n)!=d}!=set(changed):
        raise ValueError('combined file readback differs from explicit scope')
    for hold in ('templates/home.html','templates/shop.html','templates/account.html','web/bank.py','web/schema.sql'):
        if readback[hold]!=common[hold]:raise ValueError(f'unrelated player/payment surface changed at {hold}')
    # Route specificity and gate evidence. The pytest fixtures run separately on the resulting tree.
    app=readback['web/app.py']
    if b'election_web.mount' not in app or app.index(b'election_web.mount')>app.index(b"@app.post('/action/{operation}')"):
        raise ValueError('commission route is shadowed by the generic account action route')
    if b'rentals' in app:raise ValueError('unapproved rental activation or payment surface')
    for hold in ('deploy/legacy_cm.py','web/bank.py'):
        if readback[hold]!=common[hold]:raise ValueError(f"unrelated checkout modified: {hold}")
    if b'cm_operator' not in app or b"operation=='cm-adjust'" not in app or b"operation=='account-quota'" not in app:
        raise ValueError('missing approved operator feature handler')
    (dest/'integration-entry-audit.json').write_text(json.dumps(report,indent=2)+'\n')
    print(f"BLACK_LOCAL_COMPOSE_PASS changed={len(changed)} election_quota_cm=true rent=false ar_unchanged=true")

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for x in ('base','elections','quota','cm','out'):p.add_argument(x,type=Path)
    a=p.parse_args()
    compose(a.base.resolve(),{'elections':a.elections.resolve(),'quota':a.quota.resolve(),'cm':a.cm.resolve()},a.out.resolve())
