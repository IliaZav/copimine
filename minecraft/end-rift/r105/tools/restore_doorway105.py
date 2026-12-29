"""One-off operator tool for the six approved positions. Requires an explicit switch.
Run on the game host as root, next to the read-only survey tools.
"""
import os,tempfile,shutil,fcntl,subprocess,sys,hashlib,time,json,urllib.request
from pathlib import Path
from doorway105 import prepare,REG
from preflight_arena_snapshot import sample
from prepare_upper_forge import run
BASE=Path("/var/lib/copimine-fabric-test/server")
WORLD=BASE/"CopiMine"
CFG=BASE/"config/copimine"
SERVICE="copimine-fabric-test.service"
OLD="fd28859d5dc967cf6da25eeb195f50ef572e63d4a7a10997fa26a16d925ec282"
MOD=BASE/"mods/CopiMine.jar"
def cmd(*args):
    subprocess.run(args,check=True)
def digest(p):
    return hashlib.sha256(p.read_bytes()).digest()
def checkpoint():
    data=dict(l.split("=",1) for l in (CFG/"event.properties").read_text().splitlines() if "=" in l)
    assert data["phase"]=="RECOVERY_REQUIRED" and data["official"]=="false" and data["wave"]=="8"
    assert data["bossPhase"]=="0" and float(data["bossHealth"])==1024
    assert digest(MOD).hex()==OLD
def status():
    with urllib.request.urlopen("http://127.0.0.1:8001/api/v6/game/status",timeout=8) as response:
        data=json.load(response)
    assert data["online"] and data["ready"] and data["version"]=="26.4" and data["players"]==0
    print("R102 online, ready, players=0",flush=True)
def restore_copy(source,destination):
    tmp=destination.with_name("."+destination.name+".door105")
    assert not tmp.exists() and not tmp.is_symlink()
    cmd("cp","-a","--",source,tmp)
    assert digest(tmp)==digest(source)
    os.replace(tmp,destination)
def stage(shadow):
    (shadow/REG).mkdir(parents=True)
    route=Path("data/copimine-dungeon-route/route.properties")
    (shadow/route).parent.mkdir(parents=True)
    shutil.copyfile(WORLD/route,shadow/route)
    for x in (3,4):
        for z in (3,4):
            path=REG/f"r.{x}.{z}.mca"
            cmd("cp","-a","--",WORLD/path,shadow/path)
    prepare(WORLD,shadow,CFG)
if __name__=="__main__":
    if not __debug__ or sys.argv[1:]!=["--apply-six"] or os.geteuid()!=0:sys.exit("explicit operator mode required")
    os.umask(0o077)
    lock=open("/run/lock/copimine-mod-release.lock","a")
    fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    checkpoint();status()
    cmd("systemctl","is-active","--quiet",SERVICE)
    files=[WORLD/REG/f"r.3.{z}.mca" for z in (3,4)]
    assert all(f.is_file() and not f.is_symlink() for f in files)
    backup=Path(tempfile.mkdtemp(prefix="doorway-r105-",dir="/opt/copimine-backups"))
    print("BACKUP",backup,flush=True)
    status()
    done=[]
    try:
        cmd("systemctl","stop",SERVICE)
        state=dict(line.split("=",1) for line in subprocess.check_output(["systemctl","show",SERVICE,"-p","ActiveState,MainPID,ExecMainStatus,SubState"],text=True).splitlines())
        assert state["MainPID"]=="0"
        assert state["ActiveState"]=="inactive" or (state["ActiveState"]=="failed" and state["ExecMainStatus"]=="143" and state["SubState"]=="failed")
        import socket
        with socket.socket() as sock:assert sock.connect_ex(("127.0.0.1",25565))!=0
        checkpoint()
        for p in [MOD,*files]:
            target=backup/("prior.jar" if p==MOD else p.name)
            cmd("cp","-a","--",p,target)
            assert digest(p)==digest(target)
        cmd("tar","-cf",backup/"config.tar","-C",BASE,"config")
        cmd("tar","-df",backup/"config.tar","-C",BASE)
        os.sync()
        try:
            with tempfile.TemporaryDirectory(dir=backup) as tmp:
                shadow=Path(tmp)
                stage(shadow)
                for f in files:
                    assert digest(f)==digest(backup/f.name)
                    done.append(f)
                    restore_copy(shadow/REG/f.name,f)
                assert sample(WORLD,CFG)["ready"] and run(WORLD,CFG)["realCells"]==9113
                checkpoint()
                os.sync()
        except BaseException:
            for f in done:restore_copy(backup/f.name,f)
            raise
    finally:
        cmd("systemctl","start",SERVICE)
    for _ in range(70):
        try:status();break
        except Exception:time.sleep(3)
    else:sys.exit("R102 readiness timeout")
    checkpoint()
    print("RESTORED_SIX_PASS R102 recovery checkpoint retained")
