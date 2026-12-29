"""Run full R107 JVM contract checks (mesh, kagune, geysers, civic, bytecode, DSP, pack, AC) without launching MC client."""
from pathlib import Path
import os, subprocess

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

out = Path("verify110qa")
out.mkdir(exist_ok=True)
cp = [
    str(out),
    "CopiMine-R110-26.4.jar",
    "map74/client-api.jar",
    "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar",
] + [str(p) for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

# Headless copy of the exact R107 BrewLabClient geometry code (thinner pipes, redesigned flue, custom rotary valves, top+side gauges)
mesh = Path("r107/client/me/copimine/client/brew/BrewLabClient.java").read_text(encoding="utf-8")
submit = "collector.submitCustomGeometry(new PoseStack(),RenderTypes.entitySolid(PRESSURE_SCALE),(pose,buf)->emitFace(pose,buf,eye,plate,0x00e000d0));"
assert mesh.count(submit) == 1
cpu = out / "InstrumentCpu.java"
cpu.write_text(mesh.replace("class BrewLabClient ", "class InstrumentCpu ").replace(submit, "solid.add(plate);"), encoding="utf-8")

view = Path("r106/client/me/copimine/client/brew/BrewSteamState.java").read_text(encoding="utf-8")
world = "geometry(Minecraft.getInstance().level,frame,tick);"
assert view.count(world) == 1
state = out / "BrewSteamState.java"
state.write_text(view.replace(world, "flow=me.copimine.fabric.brew.StillFlow.trace(frame,sleeves);"), encoding="utf-8")

subprocess.run([
    str(JDK25_BIN / "javac.exe"), "--release", "25", "-proc:none", "-encoding", "UTF-8",
    "-d", str(out), "-cp", os.pathsep.join(cp),
    str(cpu), str(state),
    "r105/tests/AntiCheatCheck.java",
    "r105/tests/Hands105.java",
    "r105/tests/boss/AuthoredKaguneContract.java",
    "r105/tests/boss/GeyserMeshContract.java",
    "r105/tests/boss/GeyserTargetContract.java",
    "r105/tests/ProcessionCheck.java",
    "r105/tests/BrewMeshCheck.java",
    "r105/tests/VaultCheck.java",
    "r105/tests/BytecodeCheck.java",
    "r105/tests/WristCheck.java",
    "r105/tests/DynamicsCheck.java",
    "r105/tests/CivicBridgeTest.java",
    "r105/tests/TripDspCheck.java",
    "r105/tests/PackCheck.java",
], check=True)

for klass in [
    "me.copimine.fabric.anticheat.AntiCheatCheck",
    "me.copimine.client.Hands105",
    "me.copimine.client.AuthoredKaguneContract",
    "me.copimine.client.GeyserMeshContract",
    "me.copimine.fabric.event.GeyserTargetContract",
    "me.copimine.fabric.election.CivicBridgeTest",
    "BytecodeCheck",
    "me.copimine.client.WristCheck",
    "me.copimine.fabric.event.DynamicsCheck",
    "me.copimine.client.VaultCheck",
    "me.copimine.client.brew.BrewMeshCheck",
    "me.copimine.client.ProcessionCheck",
    "me.copimine.client.TripDspCheck",
    "me.copimine.fabric.auth.PackCheck",
]:
    args = [str(JDK25_BIN / "java.exe"), "-Xverify:all", "-cp", os.pathsep.join(cp), klass]
    if klass == "BytecodeCheck":
        args.append("CopiMine-R110-26.4.jar")
    if klass.endswith("AuthoredKaguneContract"):
        args.append(str(out / "mesh"))
    if subprocess.run(args).returncode:
        raise SystemExit(1)

print("VERIFY_RELEASE_110 ALL 14 CONTRACTS PASS")

