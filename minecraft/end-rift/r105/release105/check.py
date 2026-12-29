"""Production read-only gates. Do not log request payloads."""
import json, sys, urllib.request, urllib.error, urllib.parse
from pathlib import Path
assert __debug__
info=json.loads(Path("release.json").read_text(encoding="utf-8"))
local='http://127.0.0.1:8001'
site='https://copimine.ru'
mode=sys.argv[1]
def read(url):
    with urllib.request.urlopen(url,timeout=10) as res:
        assert res.status==200
        return json.load(res)
def status(base,idle):
    st=read(base+'/api/v6/game/status')
    assert st['online'] and st['ready'] and st['version']=='26.4'
    assert st['linkReady'] and st['gameSkinSync']
    if idle: assert st['players']==0, "Players online, cancelled"
    print("STATUS_OK version=26.4 linkReady=true gameSkinSync=true ready=true players=",st['players'])
def civic(base):
    el=read(base+'/api/v6/elections')
    assert el['bridgeMode']=='civic_v2' and el['funds']['connected'] and el['funds']['model']=='single_treasury'
    print('CIVIC_OK civic_v2 single_treasury connected=true')
if mode in ('idle','ready','live'):
    status(local,mode=='idle')
    if mode=='live':civic(local)
elif mode in ('pre','post'):
    status(site,mode=='pre')
    civic(site)
    manifest=read(site+'/api/v1/launcher/manifest')
    mod=manifest['mod']
    req=manifest['anticheat']['requiredMods'][0]
    assert manifest['launcher']['version']==('2.0.13' if mode=='pre' else '2.0.14')
    assert manifest['launcher']['sha256']==info['launcherOld' if mode=='pre' else 'launcherNew']
    if mode=='pre': assert manifest['launcher']['id']==info['launcherPrior']
    if mode=='pre':
        assert mod['id']==info['priorId'] and mod['sha256']==info['old']
    else:
        assert mod['version']==info['version'] and mod['sha256']==info['sha'] and mod['id']==json.load(open('stage.json'))['id']
        assert mod['bytes']==Path(info['filename']).stat().st_size
        import hashlib
        direct=urllib.parse.urljoin(site+'/',mod['url'])
        assert direct==site+'/api/v1/launcher/files/mod/'+info['filename']
        with urllib.request.urlopen(direct,timeout=45) as res:
            assert res.status==200 and hashlib.file_digest(res,'sha256').hexdigest()==info['sha']
        for name in (manifest['launcher']['url'],'/api/v1/launcher/files/launcher/CopimineSetup-x64.exe'):
            assert name.startswith('/api/v1/launcher/files/launcher/')
            with urllib.request.urlopen(site+name,timeout=32) as res:
                assert res.status==200 and hashlib.file_digest(res,'sha256').hexdigest()==info['launcherNew']
        with urllib.request.urlopen(urllib.parse.urljoin(site+'/',manifest['launcher']['torrentUrl']),timeout=15) as res:
            assert res.status==200 and res.read(1)==b'd'
        for path in ['/downloads/copimine-mods.zip','/downloads/copimine-mods.manifest.json','/assets/downloads/copimine-fabric-0.15.2-mc26.4-539acc3dabd4.zip']:
            try: urllib.request.urlopen(site+path,timeout=10)
            except urllib.error.HTTPError as ex:assert ex.code in (404,410)
            else:raise AssertionError(path)
        print('DIRECT_DOWNLOAD_OK 200 sha256=match launcher=match setup=match torrent=200 zip=retired')
    assert req['sha256']==mod['sha256'] and req['bytes']==mod['bytes']
    assert mod['mcVersion']=='26.4' and mod['loaderVersion']=='0.20.1'
    url=urllib.parse.urljoin(site+'/',mod['torrentUrl'])
    assert url.startswith(site+'/')
    with urllib.request.urlopen(url,timeout=12) as res:
        assert res.status==200 and res.read(1)==b'd'
    try: read(site+'/api/v6/admin/narcotics')
    except urllib.error.HTTPError as ex:assert ex.code==401
    else: raise RuntimeError("Unauthenticated admin endpoint")
    print("MANIFEST_OK",mod['id'],mod['version'],mod['sha256'],'anticheat=match torrent=200 admin=401')
else:raise ValueError(mode)
