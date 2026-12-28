"""Cross-check every server result against the actual artifact installed in the fixture."""
from hashlib import sha256
from pathlib import Path
import re
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
digest = sha256((root / "CopiMine-R102.jar").read_bytes()).digest()

def verify(name, log, *patterns):
    directory = root / name
    if sha256((directory / "mods/CopiMine.jar").read_bytes()).digest() != digest:
        raise AssertionError(f"{name} tested a different JAR")
    text = (directory / log).read_text(encoding="utf-8", errors="replace")
    if re.search(r"NATIVE FAIL|TRIAL FAIL|VerifyError|NoSuchMethodError|NoSuchFieldError|AssertionError", text):
        raise AssertionError(f"Failure in {name}/{log}")
    for pattern in patterns:
        if not re.search(pattern, text):
            raise AssertionError(f"Missing evidence in {name}/{log} for {pattern}")
    print(name, log, "PASS")
    return text

grim=verify("grim102Ready","play.log","Done ","grim-datastore.*SQLite engine 3.50.3","grim-datastore.*storage initialized: 1 backend")
assert not re.search("BackendException|SQLite JDBC driver missing|backend init failed",grim)
assert (root/"grim102Ready/mods/copimine-sqlite-jdbc.jar").read_bytes()==(root/"release102/copimine-sqlite-jdbc.jar").read_bytes()
verify("brew102Final", "logs/latest.log","R102_ASSIGN PASS", "BREW_LAB_TRIAL PASS","R93_OPERATOR PASS stirring=true press=3 deposited=true trace=true","R93_CATALOG PASS recipes=11","R93_MECHANICS PASS","R91_COLD_FACTORY PASS","R85_BATCH PASS liveResize=true atomic=true wrongPotion=true portions=2 deliveries=2 branch=true","R85_FACTORY PASS wet=9 chimney=64 paid=9 output=27 blocked=true","R82_EGRESS PASS", "R82_COOK PASS pickupWait=400 residualSteam=0", "R81_HEAT_RESTORE PASS",
       "R81_INSPECTION PASS relief=true rhythm=3 duplicate=false", "TEST_WIRE_CODECS PASS",
       "TEST_BLASTS PASS .*manual=7.8 cascade=8t owned=true", "TEST_ROOM_MERGE_20 PASS rooms=1 mergedStills=20",
       "TEST_PLAYER PASS .*forms=4 evidence=true")
verify("route102Ready", "play.log", "ROUTE_NATIVE PASS .*ninePortalCells")
verify("plate102Ready", "none.log", "BOSS_III_NATIVE PASS .*participants=10 .*plate=[1-9]\\d* jet=[1-9]\\d* badYaw=0",
       "KILN_WALL_RESTORE .*unrelatedPreserved=0", "BOSS_III_NATIVE SPLASH_POOL_DAMAGE")
verify("cold102Ready", "first.log", "BOSS_III_NATIVE COLD_CHECKPOINT")
verify("cold102Ready", "resume.log", "BOSS_III_NATIVE COLD_NATIVE_PASS")
vault = verify("live102Sector", "play.log", "MAP_NATIVE PASS halls=2", "R81_VAULT radius=58.0 seals=3",
       "R102_SECTOR_PEER registered=true cycle=1", "R102_SECTOR_STRIKE players=1",
       "R81_SEAL_COLLECT", "R81_OUTER_RESCUE PASS hp=17.0", "MAP_NATIVE VICTORY PASS portal=9",
       "MAP_NATIVE CROSS minecraft:the_end")
cycles = vault.split("R81_VAULT radius=58.0")[1:]
assert len(cycles) >= 3 and "R81_SEAL_COLLECT" in cycles[0] and "R102_SECTOR_STRIKE" not in cycles[0]
assert any(f"R102_SECTOR_PEER registered=true cycle={i}" in cycles[i]
           and "R102_SECTOR_STRIKE players=1" in cycles[i] for i in (1, 2))
print("R102_SECTOR_NATIVE PASS cancelledFirst=true hitAfterWarning=true")
verify("live102Sector", "resume.log", "Done ", "Saving chunks for level")
if (root / "live102Sector/mods/test-only.jar").exists():
    raise AssertionError("Remove QA fixture from map before restart")
subprocess.run([sys.executable, str(root / "r102/tests/walk.py")], check=True, cwd=root)
verify("w6102Ready", "first.log", "W6_NATIVE COLD_CUT afterFivePhysicalContacts actualArmor=2")
verify("w6102Ready", "resume.log", "W6_NATIVE PASS")
verify("w7102Ready", "first.log", "W7_NATIVE COLD_CUT beforeZombieCombat")
verify("w7102Ready", "resume.log", "W7_NATIVE PASS .*actualZombieKills=1")
text = verify("full102Final", "none.log", "PVP_SCOPE PASS","WAVE2_TIMING n=[1-9]","JDBC_OK 3.50","FULL_NATIVE PASS .*sameRoster=10 .*endOpen=true",
    "W6_NATIVE PASS members=10 .*sevenActualContacts=", "W7_NATIVE PASS members=10 actualEchoKills=10 actualZombieKills=10")
for wave in range(1,8):
    if not re.search(f"FULL_NATIVE WAVE {wave} .*roster=10", text):
        raise AssertionError(f"Unverified wave {wave}")
for scene, tag in [('recipes','MATRIX_DONE errors=0 topology=585'),('capacity','CAPACITY_DONE errors=0 55 fuels')]:
    verify('matrix102'+scene,'boot1.log',tag,'HEADLESS_MATRIX '+scene+' errors=0')
for i in range(1,4):
    verify('matrix102cold',f'boot{i}.log',f'COLD_PAYLOAD_PASS boot={i} products={i} extraOnEmpty=0','HEADLESS_MATRIX cold errors=0')
print("R102_SAME_ARTIFACT PASS",digest.hex())
