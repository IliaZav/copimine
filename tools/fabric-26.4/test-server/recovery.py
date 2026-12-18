from pathlib import Path
import os, shutil, socket, subprocess, tempfile, time

root=Path(__file__).resolve().parents[3]
cache=root/"build/fabric-26.4"
jdk=Path(os.environ["JAVA_HOME"])/"bin/java" if "JAVA_HOME" in os.environ else shutil.which("java")
if not jdk: raise SystemExit("JDK 25 not found")
stand=Path(tempfile.mkdtemp(prefix="copimine-recovery-"))
(stand/"mods").mkdir()
for name in ("server.jar","fabric-server-launch.jar","libraries"):
    (stand/name).symlink_to(cache/name)
shutil.copy2(cache/"CopiMine-26.4-preview.jar",stand/"mods/CopiMine.jar")
with socket.socket() as reserve:
    reserve.bind(("127.0.0.1",0))
    port=reserve.getsockname()[1]
(stand/"server.properties").write_text(f"""server-ip=127.0.0.1
server-port={port}
enable-rcon=false
enable-query=false
online-mode=true
enforce-secure-profile=true
white-list=true
enforce-whitelist=true
level-name=eventflat
level-type=minecraft:flat
spawn-protection=0
simulation-distance=5
view-distance=6
generate-structures=false
max-tick-time=-1
""")
(stand/"eula.txt").write_text("eula=true\n")
print(f"HEADLESS_STAND {stand}",flush=True)

class Server:
    def __init__(self,index):
        self.log=stand/f"boot{index}.log"
        self.pipe=self.log.open("wb")
        env={**os.environ,"COPIMINE_FEED_PORT":"0"}
        self.proc=subprocess.Popen([jdk,"-Xms1G","-Xmx2G","-jar","fabric-server-launch.jar","nogui"],
                                   cwd=stand,stdin=subprocess.PIPE,stdout=self.pipe,stderr=subprocess.STDOUT,env=env)
    def wait(self, needle, timeout=160):
        end=time.monotonic()+timeout
        while time.monotonic()<end:
            contents=self.log.read_text(errors="replace")
            if needle in contents:return
            if "SELFTEST FAILED" in contents or self.proc.poll() is not None:break
            time.sleep(.25)
        raise AssertionError(f"Missing {needle!r}:\n"+contents[-6000:])
    def command(self,value):
        self.proc.stdin.write((value+"\n").encode())
        self.proc.stdin.flush()
    def __enter__(self):
        return self
    def __exit__(self,typ,val,tb):
        if self.proc.poll() is None:
            try: self.command("stop"); self.proc.wait(timeout=45)
            except (BrokenPipeError,subprocess.TimeoutExpired):
                if self.proc.poll() is None: self.proc.terminate(); self.proc.wait(timeout=30)
        self.pipe.close()

with Server(1) as first:
    first.wait('Done (')
    first.wait('COPIMINE_RIFT_READY 26.4')
    first.command("setworldspawn 0 -60 0")
    first.command("cmrift selftest")
    first.wait('SELFTEST OK: 7 waves, 4 Guardian forms, cleanup')
    first.command("forceload add 512 512")
    first.wait("force load")
    for attempt in range(10):
        first.command("setblock 512 -60 512 minecraft:crying_obsidian")
        time.sleep(1)
        if "Changed the block" in first.log.read_text(errors="replace"): break
    first.wait("Changed the block",5)
    first.command("forceload remove 512 512")
    first.command("save-all flush")
    first.wait("Saved the game",45)
    print("HEADLESS_PASS seven wave starts, four Guardian forms, cleanup",flush=True)

config=stand/"config/copimine"
(config/"arena.properties").write_text("world=minecraft\\:overworld\nx=512.5\ny=-60\nz=512.5\nradius=40\ncoreX=520.5\ncoreY=-60\ncoreZ=512.5\n")
(config/"event.properties").write_text("generation=707\nphase=BOSS_FINISH\nwave=8\nofficial=true\nprogress=0\ntarget=1\nroster=00000000-0000-0001-0000-000000000002\n")
(config/"arena.journal").write_text("V2 minecraft:overworld\n512 -60 512 obsidian\n")
with Server(2) as second:
    second.wait('Done (')
    second.command("cmrift status")
    second.wait("RECOVERY_REQUIRED")
    second.command("cmrift resumeempty")
    second.wait("RIFT_RESUME generation=707 phase=BOSS_FINISH")
    end=time.monotonic()+30
    while time.monotonic()<end and "phase=UNLOCKED" not in (config/"event.properties").read_text():time.sleep(.25)
    assert "phase=UNLOCKED" in (config/"event.properties").read_text(), second.log.read_text()[-5000:]
    assert "end=true" in (config/"worlds.properties").read_text()
    assert not (config/"arena.journal").exists()
    pending=(config/"pending-rewards.tsv").read_text()
    assert pending.count("707:")==2 and "SEAL:1" in pending and "AR:250" in pending,pending
    assert (config/"rewards.log").read_text().count("707:")==2
    second.command("forceload query")
    second.wait("No force loaded chunks")
    second.command("forceload add 512 512")
    second.wait("force load")
    for attempt in range(10):
        second.command("execute if block 512 -60 512 minecraft:air run say VERIFIED_JOURNAL_BLOCK_RESTORED")
        time.sleep(1)
        if "VERIFIED_JOURNAL_BLOCK_RESTORED" in second.log.read_text(errors="replace"):break
    second.wait("VERIFIED_JOURNAL_BLOCK_RESTORED",5)
    second.command("forceload remove 512 512")
    print("HEADLESS_PASS cold arena journal restored to air, no permanent force loads, confirmed victory resumed, item and AR queues distinct with bank off, End unlock",flush=True)
with Server(3) as third:
    third.wait('Done (')
    third.command("cmrift status")
    third.wait("UNLOCKED")
    third.command("cmrift resumeempty")
    third.wait("Нет доступного восстановления")
    assert (config/"pending-rewards.tsv").read_text()==pending
    assert (config/"rewards.log").read_text().count("707:")==2
    print("HEADLESS_PASS no replay after second restart",flush=True)
