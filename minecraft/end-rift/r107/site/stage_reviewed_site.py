"""Produce a reviewed overlay in a NEW empty directory. Never modifies/runs the supplied site or PostgreSQL.
Capture the eight original paths' hashes during read-only release review, then supply a pinned JSON file.
Example: python stage_reviewed_site.py --baseline X --expected preflight.json --out NEW
"""
import argparse, ast, hashlib, json, re
from pathlib import Path
src=Path(__file__).resolve().parent
def sha(data):return hashlib.sha256(data).hexdigest()
def one(s,a,b):
    if s.count(a)!=1: raise ValueError("Unexpected baseline; review the original source")
    return s.replace(a,b,1)
def patch_backend(launcher,domain,app):
    # Apply only on the diagnosed R106 guards. Refuse partial installs or a future different layout.
    start=launcher.index('_R106_SUPREME_NAMES = frozenset(')
    stop=launcher.index('def _collect_user_bans(',start)
    old=launcher[start:stop]
    assert old.count('def _is_supreme_admin_identity(')==1 and old.count('\ndef ')==1
    launcher=launcher[:start]+'from .owner_policy_107 import protected_site_row, protected_game_target, site_principal\n\n'+launcher[stop:]
    launcher=one(launcher,'if _is_supreme_admin_identity(mc_name, mc_uuid, uname):','if protected_site_row(user_row):')
    launcher=one(launcher,'if _is_supreme_admin_identity(target_name, target_uuid):','if protected_game_target(database, target_uuid):')
    begin=domain.index('    _sup_names = {')
    end=domain.index('        fail(403, "supreme_admin_protected",',begin)
    check=domain[begin:end]
    assert 'if blocked and (' in check and '_sup_uuids' in check and len(check)<800 and all('def ' not in x for x in check.splitlines())
    domain=domain[:begin]+'    from .owner_policy_107 import protected_site_row\n    if blocked and protected_site_row(target):\n'+domain[end:]
    if 'app.include_router(admin_console.router)' not in app:
        app=one(app,'from . import anticheat_appeals','from . import anticheat_appeals\nfrom . import admin_console')
        app=one(app,'    app.include_router(anticheat_appeals.admin_router)','    app.include_router(anticheat_appeals.admin_router)\n    app.include_router(admin_console.router)')
    # The prod launcher and installed mod each enforce the exact launcher version.
    # Update this literal only in the actual /play route. Keep hash/profile checks unchanged.
    if 'def launcher_play(' in launcher:
        launcher=one(launcher,'or version != "2.0.15":','or version != "2.0.17":')
        launcher=one(launcher,'    msg = f"play1|{name}|{version}|{sha}|{ticket}".encode("utf-8")',
               '    owner = protected_site_row(user) and str(user["minecraft_name"] or "") == name\n'
               '    uid = str(user["minecraft_uuid"] or "").lower()\n'
               '    principal = site_principal(user["id"])\n'
               '    context = f"play2|{name}|{uid}|{principal}|{version}|{sha}|{ticket}" if owner else f"play1|{name}|{version}|{sha}|{ticket}"\n'
               '    msg = context.encode("utf-8")')
        launcher=one(launcher,'JSONResponse({"ok": True, "launch": launch},','JSONResponse({"ok": True, "launch": launch, "ownerUtilityGranted": False},')
    for code in (launcher,domain,app):ast.parse(code)
    return launcher,domain,app
def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--baseline',type=Path,required=True);parser.add_argument('--expected',type=Path,required=True);parser.add_argument('--out',type=Path,required=True)
    opt=parser.parse_args();base=opt.baseline.resolve(strict=True);out=opt.out.resolve()
    if out==base or out.is_relative_to(base) or base.is_relative_to(out) or out.exists():raise ValueError("Use a new independent output path.")
    expected=json.loads(opt.expected.read_text(encoding="utf-8"))
    mapped={'backend/game_identity.py':'game_identity.py','frontend/assets/js/game-identity-20261224.js':'game-identity-20261224.js','backend/admin_console.py':'admin_console.py','backend/owner_policy_107.py':'owner_policy_107.py','backend/anticheat_appeals.py':'anticheat_appeals.py','frontend/assets/js/ac-appeals-20261229.js':'ac-appeals-20261229.js','frontend/assets/js/copimine-clean-20261229.js':'copimine-clean-20261229.js','frontend/assets/js/player-ux-20261222.js':'account-state/player-ux-20261222.js'}
    derived=['backend/launcher.py','backend/domain.py','backend/app.py','frontend/index.html']
    paths=sorted(set(mapped)|set(derived));manifest={}
    if set(expected)!=set(paths):raise ValueError("Provide exact expected hashes (or null for an absent file) for: "+", ".join(paths))
    # No surprises, redirects via symlinks, exports outside the reviewed roots, or blindly overwritten production edits.
    for rel in paths:
        f=base/rel
        if not f.resolve().is_relative_to(base):raise ValueError("Unexpected path")
        actual=sha(f.read_bytes()) if f.is_file() else None
        if actual!=expected[rel]:raise ValueError("Baseline hash mismatch: "+rel)
        manifest[rel]={"before":actual}
    old='1f0e79e2656b68127fdd1e8f53f98707a8d7c86336500ac9370d572bf4285282'
    if expected['frontend/assets/js/player-ux-20261222.js']!=old:raise ValueError("Account patch is for exact verified original only.")
    rendered={rel:(src/name).read_bytes() for rel,name in mapped.items()}
    text=lambda name:(base/name).read_text(encoding="utf-8")
    a,b,c=patch_backend(*map(text,derived[:3]))
    for rel,code in zip(derived[:3],(a,b,c)):rendered[rel]=code.encode()
    html=text(derived[3]);scripts=('ac-appeals-20261229.js','copimine-clean-20261229.js','player-ux-20261222.js','game-identity-20261224.js')
    for s in scripts:
        pat=r'(?P<prefix><script\b[^>]*\bsrc="/assets/js/'+re.escape(s)+r')(?P<q>\?[^"]*)?"'
        html,n=re.subn(pat,lambda m:m.group('prefix')+'?v=r107-'+sha(rendered['frontend/assets/js/'+s])[:12]+'"',html,flags=re.I)
        if n>1:raise ValueError("Duplicate script "+s)
        if not n:
            if s!='copimine-clean-20261229.js':raise ValueError("Missing supported script "+s)
            html=one(html,'</head>','<script defer src="/assets/js/'+s+'?v=r107-'+sha(rendered['frontend/assets/js/'+s])[:12]+'"></script></head>')
    rendered[derived[3]]=html.encode()
    out.mkdir()
    for rel,data in rendered.items():
        dest=out/rel;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(data);manifest[rel]["after"]=sha(data)
    (out/"REVIEWED-SHA256.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    print("Staged",len(manifest),"files in independent overlay. No installation or database changes.")
if __name__=="__main__":main()
