"""Surgical patch against the inspected site. Backups and keys stay on the host."""
from pathlib import Path
import hashlib,sys,os,re,shutil,stat,secrets

site=Path('/opt/copimine-site')
grim=Path('/var/lib/copimine-fabric-test/server/config/GrimAC/punishments.yml')
setup=Path('/var/lib/copimine-site/launcher/releases/launcher/CopimineSetup-x64.exe')
keydir=Path('/etc/copimine-play')
old_launcher='bc79a70c654b40145afa8f1c25e72368372b5166b7e537036801fceb1af412eb'
public='frontend/assets/js/app-bundle.js'
def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

def once(s,old,new):
    assert s.count(old)==1,old[:32]
    return s.replace(old,new)

def bundle(s):
    lines=s.splitlines(keepends=True)
    for i,line in enumerate(lines):
        if line.startswith("handlers.play=()=>openModal("):
            lines[i]="handlers.play=()=>openModal('Как начать играть',\x60<p>Вход на сервер доступен через лаунчер CopiMine. Он установит Minecraft, мод и голосовой чат.</p>\x24{btn('Скачать лаунчер','download-launcher','download','primary wide')}\x60);\n"
        elif line.startswith("H.play=()=>M.openModal("):
            part=line.split('<article class="play-option is-secondary">')[0]
            lines[i]=part.replace("Для входа на сервер нужны Minecraft ${E(s().config.gameVersion)}, профиль Fabric и моды CopiMine.","Вход на сервер доступен только через официальный лаунчер CopiMine.").replace("Рекомендуем","Windows x64").replace('class="play-options mt"', 'class="mt"')+'</div><div class="actions mt">'+line.split('</article></div><div class="actions mt">')[-1].replace('#download/mods','#download/launcher')
        elif line.startswith('R.download=(kind='):
            lines[i]=once(line,"const launcher=kind==='launcher';","kind='launcher';const launcher=true;")
        elif line.startswith('async function startDownload(kind){'):
            lines[i]=line.rstrip()+"kind='launcher';\n"
    s=''.join(lines)
    s=s.replace("releaseDownload('mods')","releaseDownload('launcher')").replace("startDownload('mods')","startDownload('launcher')")
    start=s.index('function loadManifest(){',s.index('// Preload live modpack'))
    end=s.index("if(document.readyState===",start)
    s=s[:start]+"function loadManifest(){}\n"+s[end:]
    assert 'play-option is-secondary' not in next(line for line in s.splitlines() if line.startswith('H.play='))
    return s

def files():
    assert sha(site/public)=='75f75b959a19f2354569c9ec94bca17e6a3e2280986f9ac9f4b1dce21d708932'
    assert sha(grim)=='6197ca817f927c3ab491029b69ac2f395cfbfd2e3bc93370b9c1b9082b3808a8'
    assert sha(setup)==old_launcher
    assert not keydir.exists()
    changes={}
    def change(name,func):
        p=site/name
        assert p.is_file() and not p.is_symlink()
        text=p.read_text()
        new=func(text)
        assert text!=new,name
        if name.endswith('.py'): compile(new,name,'exec')
        changes[p]=new.encode()
    def app(s):
        s=once(s,'"/api/v1/launcher/logout",','"/api/v1/launcher/logout", "/api/v1/launcher/play",')
        return s[:s.index('    def client_pack():')]+'''    @app.api_route("/downloads/copimine-mods.zip", methods=["GET","HEAD"])
    @app.api_route("/downloads/copimine-mods.manifest.json", methods=["GET","HEAD"])
    @app.api_route("/assets/downloads/copimine-fabric-{archive}.zip", methods=["GET","HEAD"])
    def retired_mod_archive():
        return error_page(404)

'''+s[s.index('    app.mount("/assets"'):]
    change('backend/app.py',app)
    change('backend/launcher.py',lambda s:once(s,'@router.get("/me")',Path('play.py.inc').read_text()+'@router.get("/me")'))
    change('backend/domain.py',lambda s:once(s,'config["modUrl"] = "/downloads/copimine-mods.zip"','config["modUrl"] = ""'))
    change(public,bundle)
    change('frontend/index.html',lambda s:once(s,'assets/js/app-bundle.js?v=20261227a','assets/js/app-bundle.js?v=play105'))
    change('frontend/download.html',lambda s: '\n'.join(line for line in s.splitlines() if '/downloads/copimine-mods.' not in line and 'Вариант 2' not in line).replace(' или архив модов для своего профиля Fabric 26.4',' для входа на сервер').replace('Вариант 1 — ',''))
    import yaml
    punish=Path('punishments.yml').read_bytes()
    checks=yaml.safe_load(punish)['Punishments']
    assert {'Simulation','Reach','Hitboxes','Knockback'}<=set(checks)
    assert b' ban %player%' not in punish
    changes[grim]=punish
    return changes

def put(p,data):
    temp=p.with_name('.'+p.name+'.play105')
    st=p.stat()
    with temp.open('xb') as f:
        os.fchmod(f.fileno(),stat.S_IMODE(st.st_mode))
        os.fchown(f.fileno(),st.st_uid,st.st_gid)
        f.write(data)
        f.flush()
        os.fsync(f.fileno())
    os.replace(temp,p)

def main(mode,backup):
    if mode=='undo':
        if not (backup/'changed').exists():return
        for line in (backup/'changed').read_text().splitlines():
            p=Path(line)
            assert p in [grim,setup] or p.is_relative_to(site)
            put(p,(backup/('orig-'+p.name)).read_bytes())
        for file in ('site.key','game.key'):
            (keydir/file).unlink(missing_ok=True)
        if keydir.exists():keydir.rmdir()
        print('SITE_RESTORED')
        return
    changes=files()
    print('SITE_PREFLIGHT_OK')
    if mode=='pre':return
    assert mode=='install'
    for p in [*changes,setup]:
        target=backup/('orig-'+p.name)
        shutil.copy2(p,target)
        assert sha(target)==sha(p)
    (backup/'changed').write_text('\n'.join(map(str,[*changes,setup])))
    import pwd
    keydir.mkdir(mode=0o711)
    keydir.chmod(0o711)
    data=secrets.token_bytes(32)
    for suffix,user in [('site','copimine-site'),('game','copimine-fabric-test')]:
        with (keydir/(suffix+'.key')).open('xb') as f:
            os.fchmod(f.fileno(),0o400)
            os.fchown(f.fileno(),pwd.getpwnam(user).pw_uid,-1)
            f.write(data)
    for p,data in changes.items():put(p,data)
    print('SITE_INSTALLED')

if __name__=='__main__':main(sys.argv[1],Path(sys.argv[2]))
