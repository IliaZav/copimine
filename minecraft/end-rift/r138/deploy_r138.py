"""Activate a verified R138 server/client mod with atomic catalog and server rollback.
Run on the production server with root/service environment after offline tests.
No secrets are embedded. Dry-run is default; apply requires explicit --apply.
"""
from pathlib import Path
import argparse, fcntl, hashlib, json, os, secrets, shutil, subprocess, sys, tarfile, time, urllib.request

SERVER = Path('/var/lib/copimine-fabric-test/server')
UNIT = 'copimine-fabric-test'
GAME = SERVER / 'mods/CopiMine.jar'
CLOUD = SERVER / 'mods/CopiMine-Cloud-26.4.jar'
SITE = Path('/opt/copimine-site')
RELEASE_ROOT = Path(os.environ.get('COPIMINE_LAUNCHER_RELEASES_DIR', '/var/lib/copimine-site/launcher/releases'))
OLD_MOD = ('6a8a323f0211e83f','130a0b05ad0082ffcfb9421522e04df0106829e991ae375d3028293f67f227cd')
OLD_LAUNCHER = ('e39f1aea47d5f7fa','511799566ae79fd61a50acb1714080523596ffb155e108d5282be04e647e7c07')
VERSION = '0.15.2-rift-R138'
CANDIDATE_SHA = '751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398'
CLOUD_SHA = 'df936e5a5e908e51ab235e6247702c9e9e9902f600d08b60a234eaa22dea0b73'
FILE = 'CopiMine-R138-26.4.jar'
CHANGELOG = 'Wave II objective progress and boundary pause; Wave III portal feedback and native Riftling anti-cheat compatibility.'


def require(condition, message):
    if not condition: raise RuntimeError(message)


def digest(path):
    with Path(path).open('rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()


def local_api(path):
    with urllib.request.urlopen('http://127.0.0.1:8001' + path, timeout=8) as r: return json.load(r)


def empty_online():
    s = local_api('/api/v6/game/status')
    return s.get('ready') and s.get('online') and s.get('players') == 0


def control(action): subprocess.run(['systemctl',action,UNIT],check=True)


def atomic(source, dest, owner, group, expected):
    temp = dest.with_name('.'+dest.name+'.'+secrets.token_hex(4))
    try:
        shutil.copyfile(source, temp)
        require(digest(temp)==expected, f'copy digest mismatch: {dest.name}')
        shutil.chown(temp,owner,group); temp.chmod(0o644); temp.replace(dest)
    finally: temp.unlink(missing_ok=True)


def unchanged_mods():
    return {p.name:digest(p) for p in (SERVER/'mods').glob('*.jar') if p not in (GAME,CLOUD)}


def ready(expect_cloud=False, expect_new=False):
    markers = ['BREW_LAB','AC_APPEAL_BRIDGE','GRIM_COMPAT','RIFT','ALCHEMY','PLAY','SITE_BRIDGE','AUTH','ECONOMY','ARTIFACTS']
    if expect_new: markers += ['PE_DAMAGE_REGISTRY','PE_CARRIER_GEOMETRY','PE_RIFTLING_GEOMETRY']
    # A previous latest.log can survive startup for several seconds. Bind readiness
    # to this exact systemd invocation so stale R132 warnings cannot reject R133.
    invocation = subprocess.check_output(['systemctl','show',UNIT,'-p','InvocationID','--value'],text=True).strip()
    require(invocation and set(invocation)!={'0'},'missing service invocation ID')
    for _ in range(90):
        time.sleep(2)
        current = subprocess.check_output(['systemctl','show',UNIT,'-p','InvocationID','--value'],text=True).strip()
        require(current==invocation,'server restarted unexpectedly')
        txt = subprocess.check_output(['journalctl','_SYSTEMD_INVOCATION_ID='+invocation,'--no-pager','-o','cat'],text=True,errors='replace')
        if all('COPIMINE_'+k+'_READY' in txt for k in markers) and 'Done (' in txt:
            bad=['Mixin apply failed','VerifyError','NoSuchMethodError','NoClassDefFoundError','IncompatibleClassChangeError','COPIMINE_GRIM_COMPAT_SUB_WARN']
            if expect_cloud: bad += ['Command Framework failed to load','Grim will run without commands enabled']
            require(not any(m in txt for m in bad),'startup reported an incompatible module')
            try:
                if local_api('/api/v6/game/status').get('ready'): return
            except (OSError,ValueError): pass
    raise RuntimeError('readiness timed out')


def backup(path, prev, baseline):
    path.mkdir(mode=0o700)
    shutil.copy2(GAME,path/'CopiMine.jar')
    require(digest(path/'CopiMine.jar') == OLD_MOD[1], 'baseline JAR backup mismatch')
    if CLOUD.exists(): shutil.copy2(CLOUD,path/CLOUD.name)
    (path/'versions.json').write_text(json.dumps({'active':prev,'other_mods':baseline},indent=2))
    shutil.copy2(__file__,path/'deploy_r138.py')
    # Full world and gameplay config snapshot while server is stopped. Kept private on prod.
    paths=['CopiMine','config','legacy','server.properties','whitelist.json','ops.json','banned-players.json','banned-ips.json','usercache.json']
    with tarfile.open(path/'state.tar.gz','w:gz',compresslevel=3) as archive:
        for name in paths:
            p=SERVER/name
            if p.exists(): archive.add(p,arcname=name)
    with tarfile.open(path/'state.tar.gz','r:gz') as archive:
        names=set(archive.getnames())
        require('CopiMine/level.dat' in names and 'legacy/event-state.yml' in names,'full state backup incomplete')
    (path/'state.sha256').write_text(digest(path/'state.tar.gz')+'  state.tar.gz\n')


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--mod',type=Path,required=True); parser.add_argument('--sha',required=True)
    parser.add_argument('--cloud',type=Path); parser.add_argument('--cloud-sha')
    parser.add_argument('--apply',action='store_true'); args=parser.parse_args()
    require(not args.cloud and not args.cloud_sha,'never modify existing Cloud on R138')
    require(args.sha==CANDIDATE_SHA,'candidate SHA differs from accepted test artifact')
    require(args.mod.name==FILE and digest(args.mod)==args.sha,'candidate mod checksum/name mismatch')
    if args.cloud: require(args.cloud.name==CLOUD.name and digest(args.cloud)==args.cloud_sha,'cloud checksum/name mismatch')
    require(CLOUD.is_file() and not CLOUD.is_symlink() and digest(CLOUD)==CLOUD_SHA,'unexpected existing Cloud artifact')
    require(GAME.is_file() and not GAME.is_symlink() and digest(GAME)==OLD_MOD[1],'unexpected server mod')
    require(empty_online(),'server not ready or players online')
    sys.path.insert(0,str(SITE))
    import psycopg
    from backend.db import Database
    from backend import launcher,torrent
    dburl=os.environ['DATABASE_URL']
    def active(c): return {k:(i,h) for k,i,h in c.execute('SELECT kind,id,sha256 FROM cm_launcher_releases WHERE is_active=1')}
    with psycopg.connect(dburl) as c:
        old=active(c)
        require(old.get('mod')==OLD_MOD and old.get('launcher')==OLD_LAUNCHER,'unexpected active catalog')
        for k,path in c.execute('SELECT kind,storage_path FROM cm_launcher_releases WHERE is_active=1'):
            require(digest(Path(path))==old[k][1],f'active {k} file digest mismatch')
    manifest=local_api('/api/v1/launcher/manifest')
    require(all(manifest[k]['sha256']==h for k,(_,h) in old.items()),'manifest differs from active catalog')
    baseline=unchanged_mods(); print('PREFLIGHT_OK',flush=True)
    if not args.apply: return
    new={**old,'mod':(secrets.token_hex(8),args.sha)}
    def switch(expected,target,add=None):
        with psycopg.connect(dburl) as c:
            c.execute('LOCK TABLE cm_launcher_releases IN SHARE ROW EXCLUSIVE MODE')
            require(active(c)==expected,'concurrent release; do not overwrite')
            c.execute('UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s',(expected['mod'][0],))
            if add:
                with add.open('rb') as f: blocks=[hashlib.sha256(b).hexdigest() for b in iter(lambda:f.read(2097152),b'')]
                c.execute("""INSERT INTO cm_launcher_releases
                  (id,kind,version,mc_version,loader_version,filename,storage_path,sha256,size_bytes,changelog,is_active,
                  uploaded_by,created_s,pack_version,java_min,min_launcher_version,block_size,block_hashes_json,meta_json)
                  VALUES(%s,'mod',%s,'26.4','0.20.1',%s,%s,%s,%s,%s,1,'release-bot',%s,'',25,'2.0.28',2097152,%s,'{}')""",
                  (target['mod'][0],VERSION,FILE,str(add),target['mod'][1],add.stat().st_size,CHANGELOG,int(time.time()),json.dumps(blocks,separators=(',',':'))))
            else: c.execute('UPDATE cm_launcher_releases SET is_active=1 WHERE id=%s',(target['mod'][0],))
            require(active(c)==target,'catalog validation failed')
    def rebuild(expected):
        db=Database(dburl); pack=launcher.rebuild_active_mod_zip(db)
        require(pack and pack['path'].is_file(),'active mod archive missing')
        rows=launcher.get_active_releases(db)
        for k,(_,h) in expected.items():
            require(rows[k]['sha256']==h,'active hash mismatch')
            detail={}; torrent.enrich_manifest_release(dict(rows[k]),detail)
            require(bool(detail.get('torrentUrl')),'torrent missing')
        manifest=local_api('/api/v1/launcher/manifest')
        require(all(manifest[k]['sha256']==h for k,(_,h) in expected.items()),'manifest mismatch')
        print('CATALOG_PACK_TORRENTS_OK',flush=True)
    dest=RELEASE_ROOT/'mod'/(args.sha[:12]+'-'+FILE)
    require(not dest.exists() or digest(dest)==args.sha,'candidate artifact collision')
    atomic(args.mod,dest,'copimine-site','copimine',args.sha)
    require(empty_online(),'players joined; cancel deployment')
    saved=Path('/opt/copimine-backups')/time.strftime('r138-%Y%m%d-%H%M%S')
    stopped=swapped=cloud_added=activated=False
    try:
        control('stop'); stopped=True
        backup(saved,old,baseline); print('BACKUP',saved,flush=True)
        require(digest(GAME)==OLD_MOD[1] and unchanged_mods()==baseline,'unexpected files after stop')
        atomic(args.mod,GAME,UNIT,UNIT,args.sha); swapped=True
        if args.cloud:
            atomic(args.cloud,CLOUD,UNIT,UNIT,args.cloud_sha); cloud_added=True
        control('start'); stopped=False; ready(True,True)
        require(digest(GAME)==args.sha and unchanged_mods()==baseline,'server mods changed')
        require(digest(CLOUD)==CLOUD_SHA,'existing Cloud hash changed')
        print('SERVER_READY',flush=True)
        switch(old,new,dest); activated=True; rebuild(new)
        (saved/'activated.json').write_text(json.dumps(new,indent=2))
        print('ACTIVATED',VERSION,args.sha,flush=True)
    except BaseException:
        print('ROLLING_BACK',flush=True)
        if swapped or cloud_added:
            if not stopped: control('stop'); stopped=True
            if swapped: atomic(saved/'CopiMine.jar',GAME,UNIT,UNIT,OLD_MOD[1])
            if cloud_added: CLOUD.unlink()
        if stopped: control('start'); ready(True)
        if activated: switch(new,old); rebuild(old)
        print('ROLLBACK_COMPLETE',flush=True)
        raise

if __name__=='__main__':
    with open('/run/lock/copimine-release.lock','w') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
        main()