"""Cross-check every server result against the actual artifact installed in the fixture."""
from hashlib import sha256
from pathlib import Path
import re
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
digest = sha256((root / "CopiMine-R93.jar").read_bytes()).digest()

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

verify("brew93Final", "logs/latest.log", "BREW_LAB_TRIAL PASS","R93_OPERATOR PASS stirring=true press=3 deposited=true trace=true","R93_CATALOG PASS recipes=11","R93_MECHANICS PASS","R91_COLD_FACTORY PASS","R85_BATCH PASS liveResize=true atomic=true wrongPotion=true portions=2 deliveries=2 branch=true","R85_FACTORY PASS wet=9 chimney=64 paid=9 output=27 blocked=true","R82_EGRESS PASS", "R82_COOK PASS pickupWait=400 residualSteam=0", "R81_HEAT_RESTORE PASS",
       "R81_INSPECTION PASS relief=true rhythm=3 duplicate=false", "TEST_WIRE_CODECS PASS",
       "TEST_BLASTS PASS .*manual=7.8 cascade=8t owned=true", "TEST_ROOM_MERGE_20 PASS rooms=1 mergedStills=20",
       "TEST_PLAYER PASS .*forms=4 evidence=true")
verify("route93Ready", "play.log", "ROUTE_NATIVE PASS .*ninePortalCells")
verify("plate93Ready", "none.log", "BOSS_III_NATIVE PASS .*participants=10 .*plate=[1-9]\\d* jet=[1-9]\\d* badYaw=0",
       "KILN_WALL_RESTORE .*unrelatedPreserved=0", "BOSS_III_NATIVE SPLASH_POOL_DAMAGE")
verify("cold93Ready", "first.log", "BOSS_III_NATIVE COLD_CHECKPOINT")
verify("cold93Ready", "resume.log", "BOSS_III_NATIVE COLD_NATIVE_PASS")
verify("live93Ready", "play.log", "MAP_NATIVE PASS halls=2", "R81_VAULT radius=58.0 seals=3",
       "R81_SEAL_COLLECT", "R81_OUTER_RESCUE PASS hp=17.0", "MAP_NATIVE VICTORY PASS portal=9",
       "MAP_NATIVE CROSS minecraft:the_end")
verify("live93Ready", "resume.log", "Done ", "Saving chunks for level")
if (root / "live93Ready/mods/test-only.jar").exists():
    raise AssertionError("Remove QA fixture from map before restart")
subprocess.run([sys.executable, str(root / "r93/tests/walk.py")], check=True, cwd=root)
verify("w693Ready", "first.log", "W6_NATIVE COLD_CUT afterFivePhysicalContacts actualArmor=2")
verify("w693Ready", "resume.log", "W6_NATIVE PASS")
verify("w793Ready", "first.log", "W7_NATIVE COLD_CUT beforeZombieCombat")
verify("w793Ready", "resume.log", "W7_NATIVE PASS .*actualZombieKills=1")
text = verify("full93Ready", "none.log", "PVP_SCOPE PASS","WAVE2_TIMING n=[1-9]","JDBC_OK 3.50","FULL_NATIVE PASS .*sameRoster=10 .*endOpen=true",
    "W6_NATIVE PASS members=10 .*sevenActualContacts=", "W7_NATIVE PASS members=10 actualEchoKills=10 actualZombieKills=10")
for wave in range(1,8):
    if not re.search(f"FULL_NATIVE WAVE {wave} .*roster=10", text):
        raise AssertionError(f"Unverified wave {wave}")
print("R93_SAME_ARTIFACT PASS",digest.hex())
