import sys, json, hashlib, re, zipfile, runpy
from pathlib import Path

root = Path(__file__).resolve().parent
info = json.loads((root / 'release.json').read_text(encoding='utf-8'))
sys.path.insert(0, '/opt/copimine-site')
runpy.run_path('/usr/local/bin/copimine-publish-launcher')['load_env']('/etc/copimine-site.env')
from backend.config import Settings
from backend.db import Database
from backend import agent_api as agent

database = Database(Settings.from_env().database_url)
cmd = sys.argv[1]
actor = info['actor']

FORBIDDEN_TEST_CLASSES = (
    'NativePhaseThreeTrial', 'FullBridgeTrial', 'MapTrial', 'MapTrial106', 'RouteTrial',
    'CivicBridgeTest', 'VerifyMotion', 'WaveCold', 'BrewLabTrial', 'BrewMeshCheck',
    'CheckR93Bytecode', 'FactoryBatchMatrix', 'CapacityMatrix', 'MatrixHeadless',
    'GeyserMeshContract', 'ProcessionCheck', 'WristCheck', 'DynamicsCheck',
    'BytecodeCheck', 'VaultCheck', 'AntiCheatTrial', 'AntiCheatTrial106',
    'AntiCheatCheck', 'LaunchProofCheck', 'LaunchProofCheck106', 'Pipework106',
    'AuthLayoutCheck106', 'LaneWalker',
)

def active(db):
    return db.execute("SELECT id,sha256 FROM cm_launcher_releases WHERE kind='mod' AND is_active=1 FOR UPDATE").fetchall()

old = info['old']
sha = info['sha']
assert re.fullmatch(r'[0-9a-f]{64}', sha or ''), f"Invalid release SHA-256: {sha!r}"
assert re.fullmatch(r'[0-9a-f]{64}', old or ''), f"Invalid prior SHA-256: {old!r}"

if cmd == 'preflight':
    with database.transaction() as db:
        rows = active(db)
        assert len(rows) == 1 and rows[0]['sha256'] == old and rows[0]['id'] == info['priorId'], f"Unexpected active mod: {rows}"
    print('PRIOR_RELEASE_OK')
elif cmd == 'restore-launcher':
    with database.transaction() as db:
        rows = db.execute("SELECT id,sha256 FROM cm_launcher_releases WHERE kind='launcher' AND is_active=1 FOR UPDATE").fetchall()
        assert len(rows) == 1 and rows[0]['sha256'] in (info['launcherOld'], info['launcherNew'])
        if rows[0]['sha256'] == info['launcherNew']:
            db.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s", (rows[0]['id'],))
            db.execute("UPDATE cm_launcher_releases SET is_active=1 WHERE kind='launcher' AND id=%s AND sha256=%s", (info['launcherPrior'], info['launcherOld']))
            assert db.execute("SELECT id FROM cm_launcher_releases WHERE kind='launcher' AND is_active=1").fetchone()['id'] == info['launcherPrior']
    print('LAUNCHER_RESTORED')
elif cmd == 'stage':
    with database.transaction() as db:
        rows = active(db)
        assert len(rows) == 1 and rows[0]['sha256'] == old and rows[0]['id'] == info['priorId'], "Unexpected active release"
    src = root / info['filename']
    with zipfile.ZipFile(src) as z:
        assert not z.testzip() and json.loads(z.read('fabric.mod.json'))['id'] == 'copimine_rift'
        assert not any(t in n for n in z.namelist() for t in FORBIDDEN_TEST_CLASSES), "Test class detected in release JAR"
    dest, digest, size = agent._write_verified_bytes('mod', info['filename'], src.read_bytes(), sha)
    assert sha == digest
    who = info['who']
    rec = agent._record_release_or_catalog(
        database, who, 'mod', info['version'], '26.4', '0.20.1',
        info['filename'], dest, digest, size, info['changelog'], False,
        pack_version='2026.12.29', java_min=25, min_launcher_version='2.0.15',
        meta_json=json.dumps({'commit': info['commit'], 'build': info['commit'], 'branch': info.get('branch', 'release/copimine-r106-20261229')}),
    )
    stage = agent._stage_server_deploy(database, who, 'mod', rec['id'])
    database.audit(actor, 'agent.release.upload', rec['id'], details={'kind': 'mod', 'target': 'server', 'sha256': sha, 'deployId': stage['deployId']})
    out = {'id': rec['id'], 'deploy': stage['deployId'], 'sha': sha}
    (root / 'stage.json').write_text(json.dumps(out), encoding='utf-8')
    print(json.dumps(out))
elif cmd in ('activate', 'rollback'):
    stage = json.loads((root / 'stage.json').read_text(encoding='utf-8'))
    previous, current = (info['priorId'], stage['id']) if cmd == 'activate' else (stage['id'], info['priorId'])
    with database.transaction() as db:
        rows = active(db)
        if cmd == 'rollback' and len(rows) == 1 and rows[0]['id'] == current and rows[0]['sha256'] == old:
            print('Launcher already on previous release')
            sys.exit(0)
        assert len(rows) == 1 and rows[0]['id'] == previous, "Unexpected active release"
        chosen = db.execute("SELECT sha256,storage_path FROM cm_launcher_releases WHERE kind='mod' AND id=%s FOR UPDATE", (current,)).fetchone()
        assert chosen['sha256'] == (sha if cmd == 'activate' else old)
        assert hashlib.sha256(Path(chosen['storage_path']).read_bytes()).hexdigest() == chosen['sha256']
        if cmd == 'activate':
            import os
            src = Path(chosen['storage_path'])
            name = info['filename']
            assert re.fullmatch(r'CopiMine-[A-Za-z0-9._-]+[.]jar', name)
            assert src.is_file() and not src.is_symlink()
            public = src.with_name(name)
            if public.exists() and not public.samefile(src):
                public.unlink()
            if not public.exists():
                os.link(src, public)
            assert not public.is_symlink() and public.samefile(src)
            assert hashlib.sha256(public.read_bytes()).hexdigest() == sha
        db.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s", (previous,))
        db.execute("UPDATE cm_launcher_releases SET is_active=1 WHERE id=%s", (current,))
        assert active(db)[0]['id'] == current
    database.audit(actor, 'launcher.release_activated', 'mod', details={'id': current, 'operation': cmd})
    print('launcher', cmd, current)
else:
    raise ValueError(cmd)
