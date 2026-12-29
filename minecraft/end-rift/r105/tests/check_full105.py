"""Check one continuous ten-player dungeon-to-End run, including direct hits."""
import hashlib
from pathlib import Path
import re
import sys

if not __debug__:
    raise RuntimeError("Enable assertions")
trial = Path(sys.argv[1])
expected = hashlib.sha256(Path("CopiMine-R105.jar").read_bytes()).digest()
assert expected == hashlib.sha256((trial / "mods/CopiMine.jar").read_bytes()).digest()
log = (trial / "play.log").read_text(encoding="utf-8", errors="replace")
for marker in (
    "R105_PREBATTLE loaded cells=16053",
    "MAP_NATIVE PASS halls=2 admission=1 wave=1 official=true",
    "R105_WAVES PASS [1, 2, 3, 4, 5, 6, 7]",
    "PHASE_III_FURNACE_FULL physicalCells=25739",
    "KILN_WHIP_HIT",
    "IV_STAGE_CONTACT_HANDOFF",
    "provenContact=true",
    "R105_GRIP_START targets=4",
    "R105_CONCURRENT",
    "R106_TACTICAL_PICK",
    "R106_SCATTER_VOLLEY",
    "R106_ERUPTION_CASCADE",
    "R106_CROSS_START",
    "R106_CROSS_END",
    "R106_IMPLOSION_START",
    "R106_IMPLOSION_END",
    "R104_SECTOR_PAIR_PASS insideDamaged=true outsideSafe=true noHeal=true",
    "MAP_NATIVE VICTORY PASS portal=9 gates=35 official=true radius=58",
    "MAP_NATIVE CROSS minecraft:the_end",
):
    assert marker in log, marker
for failure in ("MAP_NATIVE FAIL", "EVENT_SURFACE_REFUSED", "Encountered an unexpected exception",
                "VerifyError", "Invalid Wave 2 aperture", "DIRECT_PHASE_I", "KILN_PROBE",
                "R81_SEAL_COLLECT", "R81_OUTER_RESCUE PASS"):
    assert failure not in log, failure
waves = re.findall(r"R105_WAVE_START (\d+) radius=(\d+)", log)
assert waves == [(str(n), "34") for n in range(1, 8)], waves
samples = re.findall(r"MAP_NATIVE BOSS tick=\d+ phase=BOSS_ACTIVE radius=(\d+) .*?actor=(\d)/", log)
# The actor switches form at the start of the cinematic, before the walls give way.
assert all(phase == "3" or radius == "34" for radius, phase in samples)
phases = {int(phase): int(radius) for radius, phase in samples}
assert phases == {0: 34, 1: 34, 2: 34, 3: 58}, phases
assert {"FORGE", "KILN", "METEORS"} <= set(re.findall(r"CALDERA_CAST kind=([A-Z]+)", log))
restores = re.findall(r"KILN_WALL_RESTORE restored=\d+ unrelatedPreserved=(\d+)", log)
assert restores and set(restores) == {"0"}, restores
counts = re.findall(r"R105_GRIP_END targets=4 contact=(\d+) thrown=(\d+)", log)
assert ("4", "4") in counts, counts
assert re.search(r"R105_KILN_CONTACT jet=[1-9]\d* plate=[1-9]", log)
print("FULL_NATIVE PASS serverBots=10 waves=7 phases=4 radii=", phases, "grips=", counts,
      "endOpen=true clientLaunched=false")
