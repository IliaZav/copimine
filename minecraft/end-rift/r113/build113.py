"""Compile CopiMine R113 (Comprehensive Multi-Layer Anti-Cheat & Flight Exemption Overhaul) on top of verified CopiMine-R112-26.4.jar:
  - Server:
      * BlacklistRules (expanded global + CIS 2025/2026 hacked/ghost/injectable client, module, bytecode, thread & X-Ray blockstate/model/texture/shader signatures)
      * FlightExemptionTracker (authoritative immunity for Angel Wings WINGS, Angel Seal, Elytra+BOOST, BLINK/HOME/GRAVE, Creative/Spectator + safe mid-air landing transitions, Admin attributes/pranks, Boss fights, Slime/Bubble/Riptide, server lag)
      * ServerCheatGuard (22 low-CPU behavioral & packet checks: Fly/Ascend/Glide/AirJump, AbilityFlySpoof, BoatFly/VehicleFly, Elytra+/Spoof, NoFall 1-tick flicker, Jesus, Spider/Step, Speed/Blink/NoSlow, Timer, Reach/Hitbox/BackHit/3-Ray WallHit/MultiAura/CPS/AutoClicker/MultiAction/PacketCrits, Scaffold/AirPlace/FarPlace, Nuker/FarBreak immune to ShopTools, ChestStealer, BadPackets/Flood)
      * ServerAntiCheat (R113 packet & state hooks, Supreme Admin owner-attested Freecam fix, /cmac inspect|reset|exempt)
      * AntiCheatPacketMixin, AntiCheatStateMixin, AntiCheatGameModeMixin + updated copimine.r106.server.mixins.json
  - Client:
      * ClientModScanner (expanded cheat classes, shaderpacks scan, JVM env vars, live cheat thread detection, fast runtime probe)
      * ClientAntiCheat (lightweight 60s mid-session injection & directory mtime recheck)
"""
from pathlib import Path
import tempfile, hashlib, zipfile, subprocess, os, sys, json

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe") if (JDK25_BIN / "javac.exe").is_file() else "javac"

src = Path(__file__).resolve().parent
root = src.parent
os.chdir(root)

base = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("release112/CopiMine-R112-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R112-26.4.jar")
assert hashlib.sha256(base.read_bytes()).hexdigest() == "c4ff423cbc448248048755e7faa6d46ad47f31116b675feba818883ec7ee6080"

target = Path("CopiMine-R113-26.4.jar")
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

with tempfile.TemporaryDirectory() as work:
    for folder in ("src", "client"):
        cp = [work, base, *(["map74/client-api.jar"] if folder == "client" else []), *libs]
        subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-d", work,
                        "-cp", os.pathsep.join(map(str, cp)), *sorted((src / folder).rglob("*.java"))], check=True)
    files = {p.relative_to(work).as_posix(): p.read_bytes() for p in Path(work).rglob("*.class")}
    res_dir = src / "resources"
    if res_dir.is_dir():
        for p in sorted(res_dir.rglob("*")):
            if p.is_file():
                files[p.relative_to(res_dir).as_posix()] = p.read_bytes()

    for expected in (
        "me/copimine/fabric/anticheat/BlacklistRules.class",
        "me/copimine/fabric/anticheat/FlightExemptionTracker.class",
        "me/copimine/fabric/anticheat/ServerCheatGuard.class",
        "me/copimine/fabric/anticheat/ServerAntiCheat.class",
        "me/copimine/fabric/r106mixin/AntiCheatPacketMixin.class",
        "me/copimine/fabric/r106mixin/AntiCheatStateMixin.class",
        "me/copimine/fabric/r106mixin/AntiCheatGameModeMixin.class",
        "me/copimine/client/anticheat/ClientModScanner.class",
        "me/copimine/client/anticheat/ClientAntiCheat.class",
        "copimine.r106.server.mixins.json",
    ):
        assert expected in files, f"Missing compiled entry: {expected}"

    with zipfile.ZipFile(base) as old, zipfile.ZipFile(target.with_suffix(".partial"), "w") as new:
        meta = json.loads(old.read("fabric.mod.json"))
        meta.setdefault("custom", {})["copimine:command_revision"] = "R113"
        meta["custom"]["copimine:event_revision"] = "R113"
        meta["custom"]["copimine:anticheat_revision"] = "R113"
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
