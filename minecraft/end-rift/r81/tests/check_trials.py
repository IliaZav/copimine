"""Cross-check every server result against the actual artifact installed in the fixture."""
from hashlib import sha256
from pathlib import Path
import re
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
digest = sha256((root / "CopiMine-R81.jar").read_bytes()).digest()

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

verify("brew81", "logs/latest.log", "BREW_LAB_TRIAL PASS", "R81_HEAT_RESTORE PASS",
       "R81_INSPECTION PASS relief=true rhythm=3 duplicate=false", "TEST_WIRE_CODECS PASS",
       "TEST_BLASTS PASS .*manual=7.8 cascade=8t owned=true", "TEST_ROOM_MERGE_20 PASS rooms=1 mergedStills=20",
       "TEST_PLAYER PASS .*forms=4 evidence=true")
verify("route81Final", "play.log", "ROUTE_NATIVE PASS .*ninePortalCells")
verify("plate81Final", "none.log", "BOSS_III_NATIVE PASS .*participants=10 .*plate=[1-9]\\d* jet=[1-9]\\d* badYaw=0",
       "KILN_WALL_RESTORE .*unrelatedPreserved=0", "BOSS_III_NATIVE SPLASH_POOL_DAMAGE")
verify("cold81Final", "first.log", "BOSS_III_NATIVE COLD_CHECKPOINT")
verify("cold81Final", "resume.log", "BOSS_III_NATIVE COLD_NATIVE_PASS")
verify("live81Final", "play.log", "MAP_NATIVE PASS halls=2", "R81_VAULT radius=58.0 seals=3",
       "R81_SEAL_COLLECT", "R81_OUTER_RESCUE PASS hp=17.0", "MAP_NATIVE VICTORY PASS portal=9",
       "MAP_NATIVE CROSS minecraft:the_end")
verify("live81Final", "resume.log", "Done ", "Saving chunks for level")
if (root / "live81Final/mods/test-only.jar").exists():
    raise AssertionError("Remove QA fixture from map before restart")
subprocess.run([sys.executable, str(root / "r81/tests/walk.py")], check=True, cwd=root)
text = verify("full81Final", "none.log", "FULL_NATIVE PASS .*sameRoster=10 .*endOpen=true")
for wave in range(1,8):
    if not re.search(f"FULL_NATIVE WAVE {wave} .*roster=10", text):
        raise AssertionError(f"Unverified wave {wave}")
print("R81_SAME_ARTIFACT PASS",digest.hex())
