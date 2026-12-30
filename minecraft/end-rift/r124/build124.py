"""Compile CopiMine R124 (Live Anti-Cheat Overhaul + GrimAC Correlation + Periodic Heartbeat) on top of exact prod CopiMine-R123-26.4.jar:
  - Server:
      * GrimLiveFeed (async read-only SQLite correlator reading GrimAC history.v1.db 5-min violations per UUID)
      * WatchlistStore (extended regexes for R124 live checks + activeCount())
      * BlacklistRules (2025/2026 Fabric 26.x cheat patterns & class signatures)
      * ServerCheatGuard (6 new live checks: COMBAT_SILENT_AIM, COMBAT_MACE_EXPLOIT, COMBAT_VELOCITY, MOVE_PHASE, INV_MOVE, PLAYER_FASTUSE + computeRiskScore/riskTier)
      * ServerAntiCheat (GrimLiveFeed lifecycle, 3-min periodic live re-attestation heartbeat + timeout kick, RELEASE_USE_ITEM hook, /cmac live|watchlist|recheck, liveStatusJson)
      * AppealBridgeServer (GET /internal/admin/anticheat-live, POST /internal/admin/anticheat-recheck)
  - Client:
      * ClientAntiCheat (mid-session server-initiated Challenge heartbeat handler reusing session proof, 5s RP swap probe, 30s JVM runtime anomaly probe)
      * ClientModScanner (kept synced with R124 BlacklistRules)
"""
from pathlib import Path
import ast
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

_JDK25_CANDIDATES = [
    Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin\javac.exe"),
    Path(r"C:\Program Files\Java\jdk-26\bin\javac.exe"),
]
JAVAC = next((str(p) for p in _JDK25_CANDIDATES if p.is_file()), "javac")

EXPECTED_R123_SHA = "e343a857869464c24dd388db81bf14ba91697c88e7850848dc77cef6752e0527"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(r"D:\Desktop\Copimine\dot-site-r123-build\CopiMine-R123-26.4.jar")
assert base.is_file(), f"Missing R123 base jar: {base}"
base_sha = hashlib.sha256(base.read_bytes()).hexdigest()
assert base_sha == EXPECTED_R123_SHA, f"Base JAR SHA mismatch: {base_sha} != {EXPECTED_R123_SHA}"

target = root / "CopiMine-R124-26.4.jar"
release_dir = root / "release124"
release_dir.mkdir(exist_ok=True)
release_copy = release_dir / "CopiMine-R124-26.4.jar"

libs = [p for d in ("versions", "libraries", "api") for p in sorted((root / "lab" / d).rglob("*.jar"))]
assert libs, "Missing lab/versions|libraries|api jars"

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        java_files = sorted((src / folder).rglob("*.java"))
        if not java_files:
            continue
        cp = [work, base, *([root / "map74/client-api.jar"] if folder == "client" else []), *libs]
        cmd = [
            JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8",
            "-d", work,
            "-cp", os.pathsep.join(map(str, cp)),
            *map(str, java_files),
        ]
        print(f"Compiling {folder} ({len(java_files)} files)...", flush=True)
        subprocess.run(cmd, check=True)

    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}
    expected_classes = (
        "me/copimine/fabric/anticheat/GrimLiveFeed.class",
        "me/copimine/fabric/anticheat/WatchlistStore.class",
        "me/copimine/fabric/anticheat/BlacklistRules.class",
        "me/copimine/fabric/anticheat/ServerCheatGuard.class",
        "me/copimine/fabric/anticheat/ServerAntiCheat.class",
        "me/copimine/fabric/anticheat/AppealBridgeServer.class",
        "me/copimine/client/anticheat/ClientAntiCheat.class",
        "me/copimine/client/anticheat/ClientModScanner.class",
    )
    for expected in expected_classes:
        assert expected in files, f"Missing compiled class: {expected}"

    # Ensure zero test/qa classes accidentally compiled
    for k in files:
        assert not re.search(r"(Trial|Check1|Test|Fixture)[$.]", k), f"Unexpected test class: {k}"

    # Collect old inner classes of recompiled top-level classes so stale anonymous/record/lambda classes don't linger
    recompiled_prefixes = tuple(c[:-6] + "$" for c in expected_classes)

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json").decode("utf-8-sig"))
        meta.setdefault("custom", {})["copimine:anticheat_revision"] = "R124"
        meta["custom"]["copimine:live_anticheat_revision"] = "R124"
        meta["custom"]["copimine:release_revision"] = "R124"
        files["fabric.mod.json"] = json.dumps(meta, ensure_ascii=False, indent=2).encode("utf-8")

        removed_stale = []
        replaced = []
        for i in old.infolist():
            if i.filename in files:
                zi = zipfile.ZipInfo(i.filename, (2026, 12, 30, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                new.writestr(zi, files.pop(i.filename), compress_type=zipfile.ZIP_DEFLATED)
                replaced.append(i.filename)
            elif i.filename.startswith(recompiled_prefixes) and i.filename.endswith(".class"):
                removed_stale.append(i.filename)
            else:
                new.writestr(i, old.read(i))

        added = []
        for k in sorted(files):
            zi = zipfile.ZipInfo(k, (2026, 12, 30, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            new.writestr(zi, files[k], compress_type=zipfile.ZIP_DEFLATED)
            added.append(k)
        new.comment = old.comment

    target.with_suffix(".partial").replace(target)

# Post-build sanity checks: testzip + 25/25 R76 civic classes untouched + LaunchAccess/NativeGameSetup untouched
raw_ast = ast.parse((root / "r105/build_r102.py").read_text(encoding="utf-8"))
civic_names = next(
    ast.literal_eval(n.value)
    for n in raw_ast.body
    if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "R76_CIVIC_CLASSES"
)
assert len(set(civic_names)) == 25

with zipfile.ZipFile(target) as z, zipfile.ZipFile(base) as orig:
    assert z.testzip() is None, "Corrupt ZIP entry!"
    for name in civic_names:
        assert z.read(name) == orig.read(name), f"Civic class modified: {name}"
    for preserved in (
        "me/copimine/fabric/anticheat/LaunchAccess.class",
        "me/copimine/fabric/anticheat/NativeGameSetup.class",
        "me/copimine/fabric/anticheat/SupremeAdmins.class",
        "me/copimine/fabric/anticheat/FlightExemptionTracker.class",
    ):
        assert z.read(preserved) == orig.read(preserved), f"Preserved class modified: {preserved}"

shutil.copy2(target, release_copy)
sha = hashlib.sha256(target.read_bytes()).hexdigest()
print(f"BUILD_R124_OK {target} sha256={sha} size={target.stat().st_size} ({target.stat().st_size/1048576:.2f} MB)")
print(f"  replaced={len(replaced)} added={len(added)} removed_stale={len(removed_stale)}")
print(f"  release_copy={release_copy}")
