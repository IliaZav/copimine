"""Compile CopiMine R112 (Phase IV 'Sovereign of the Fractured Sky' Grand Overhaul) on top of exact verified CopiMine-R111-26.4.jar:
  - Server: ArenaFrame (family 0..9), AbyssalSpecials (upgraded Cross + Gravity-Pull Implosion + NEW 3-wave Celestial Storm
    + <20% HP Enrage Overdrive + non-attenuated RiftSounds + visual lightning + raid titles),
    RiftEffects (synchronized III->IV cast==16 cinematic beats, 8-wall lightning shatters & landing burst),
    EventAdminCommands (/cmevent special storm), AdminHubServer (special storm allowlist)
  - Client: PhaseFourSpectacle (cinematic rupture/8-wall beams/shattering monoliths/landing shockwave + combat Sovereign sigil
    + 4-player GRAB_THROW void tethers/arcs + R=58 perimeter embers), AbyssalSpecialRenderer (Cross monoliths+compass+lightning,
    Gargantua black hole+spiraling debris+quasar jets, NEW Celestial Storm sky tears+3D comets+countdown rings+24m spires),
    Sovereign (18m erupting sector jaws), ArtistWave (lateral tentacle lightning+safe-lane beacons),
    LivingGrip (family 9 sky-channeling crown + Enrage predator fury), ArenaSpectacle & AdminHubScreen
"""
from pathlib import Path
import tempfile, hashlib, zipfile, subprocess, os, sys, json

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("release111/CopiMine-R111-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R111-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "a919c371bd8cb5facb7b257b4a26dd6aebce6f5864eb9cd3c9ee5be8a907fc87"

target = Path("CopiMine-R112-26.4.jar")
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        cp = [work, base, *(["map74/client-api.jar"] if folder == "client" else []), *libs]
        subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", work,
                        "-cp", os.pathsep.join(map(str, cp)), *sorted((src / folder).rglob("*.java"))], check=True)
    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}
    for expected in (
        "me/copimine/fabric/event/ArenaFrame.class",
        "me/copimine/fabric/event/AbyssalSpecials.class",
        "me/copimine/fabric/event/RiftEffects.class",
        "me/copimine/fabric/event/EventAdminCommands.class",
        "me/copimine/fabric/admin/AdminHubServer.class",
        "me/copimine/client/PhaseFourSpectacle.class",
        "me/copimine/client/AbyssalSpecialRenderer.class",
        "me/copimine/client/ArenaSpectacle.class",
        "me/copimine/client/Sovereign.class",
        "me/copimine/client/ArtistWave.class",
        "me/copimine/client/LivingGrip.class",
        "me/copimine/client/admin/AdminHubScreen.class",
    ):
        assert expected in files, f"Missing compiled class: {expected}"

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json"))
        meta.setdefault("custom", {})["copimine:command_revision"] = "R112"
        meta["custom"]["copimine:event_revision"] = "R112"
        files["fabric.mod.json"] = json.dumps(meta, ensure_ascii=False, indent=2).encode("utf-8")
        for i in old.infolist():
            if i.filename in files:
                zi = zipfile.ZipInfo(i.filename, (2026, 12, 29, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                new.writestr(zi, files.pop(i.filename), compress_type=zipfile.ZIP_DEFLATED)
            else:
                new.writestr(i, old.read(i))
        for k in sorted(files):
            zi = zipfile.ZipInfo(k, (2026, 12, 29, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            new.writestr(zi, files[k], compress_type=zipfile.ZIP_DEFLATED)
        new.comment = old.comment
    target.with_suffix(".partial").replace(target)

print(target, hashlib.sha256(target.read_bytes()).hexdigest(), f"({target.stat().st_size / 1048576:.2f} MB)")
