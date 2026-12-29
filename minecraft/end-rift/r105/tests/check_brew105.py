"""Verify the complete headless matrix against the release bytes."""
import hashlib
from pathlib import Path
import re

if not __debug__:
    raise RuntimeError("Enable assertions")
root = Path(__file__).resolve().parents[2]
digest = hashlib.sha256((root / "CopiMine-R105.jar").read_bytes()).digest()


def verify(directory, name, *checks):
    path = root / directory
    assert hashlib.sha256((path / "mods/CopiMine.jar").read_bytes()).digest() == digest, directory
    log = (path / name).read_text(encoding="utf-8", errors="replace")
    assert not re.search(r"AssertionError|VerifyError|NoSuchMethodError|NoSuchFieldError|Encountered an unexpected exception|MATRIX_DEFECT|TRIAL FAIL|_FAIL ", log), directory
    for pattern in checks:
        assert re.search(pattern, log), (directory, name, pattern)
    print(directory, name, "PASS")


verify("brew105Final", "brew93.log", "BREW_LAB_TRIAL PASS", "TEST_ROOM_MERGE_20 PASS rooms=1 mergedStills=20",
       "TEST_PLAYER PASS .*wrongHeat=true .*aging=III powderAndBarrelIsolated=true evidence=true",
       "TEST_BLASTS PASS coldSafe=true dry=true grace=360 rupture=4.0 manual=7.8 cascade=8t owned=true",
       "R93_OPERATOR PASS stirring=true press=3 deposited=true trace=true")
verify("matrix105recipes", "boot1.log", "MATRIX_DONE errors=0 topology=585", "HEADLESS_MATRIX recipes errors=0")
verify("matrix105capacity", "boot1.log", "CAPACITY_DONE errors=0 55 fuels", "HEADLESS_MATRIX capacity errors=0")
verify("matrix105race", "boot1.log", r"WORKER_SETTLE mode=race .*defects=\[\]")
verify("matrix105euphoria", "boot1.log", r"EUPHORIA_SETTLE .*threeSurvivalPeers=true .*defects=\[\]")
verify("matrix105forkFinal", "boot1.log", r"FORK107_SAVED boot=1 .*issues=\[\]")
verify("matrix105forkFinal", "boot2.log", "FORK107_HANDS paid=3 collected=3 leftovers=0", r"FORK107_DONE boot=2 .*issues=\[\]")
for i in range(1, 4):
    verify("matrix105cold", f"boot{i}.log", f"COLD_PAYLOAD_PASS boot={i} products={i} extraOnEmpty=0",
           "HEADLESS_MATRIX cold errors=0")
for name, saved, done in [
    ("valves", "EDGE110_SAVED", "EDGE110_DONE"),
    ("hopper", "HOP105_PAID_HELD", "HOP105_END"),
    ("presscold", "PRESS106_SAVED", "PRESS106_DONE"),
    ("nine", "NINE109_SAVED", "NINE109_DONE"),
    ("elixir", "USE106_SAVED", "USE106_SOBER"),
]:
    verify("matrix105" + name, "boot1.log", saved + r" boot=1 .*issues=\[\]")
    verify("matrix105" + name, "boot2.log", done + r" boot=2 .*issues=\[\]")
print("BREW_MATRIX105 PASS", digest.hex())
