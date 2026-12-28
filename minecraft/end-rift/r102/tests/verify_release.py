from pathlib import Path
import os, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

out = Path("verify102qa")
out.mkdir(exist_ok=True)
cp = [
    "CopiMine-R102.jar",
    "map74/client-api.jar",
    "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar",
    str(out),
] + [str(p) for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

# Headless copy of the exact geometry code. Only replace submission to the GPU
# with collection of the single opaque dial quad in a separate CPU list.
mesh=Path('r102/client/me/copimine/client/brew/BrewLabClient.java').read_text(encoding="utf-8")
submit="collector.submitCustomGeometry(new PoseStack(),RenderTypes.entitySolid(PRESSURE_SCALE),(pose,buf)->emitFace(pose,buf,eye,plate,0x00e000d0));"
assert mesh.count(submit)==1
cpu=out/"InstrumentCpu.java"
cpu.write_text(mesh.replace("class BrewLabClient ","class InstrumentCpu ").replace(submit,"solid.add(plate);"),encoding="utf-8")
subprocess.run([str(JDK25_BIN/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(out),'-cp',os.pathsep.join(cp),str(cpu),'r102/tests/boss/GeyserMeshContract.java','r102/tests/boss/GeyserTargetContract.java','r102/tests/ProcessionCheck.java','r102/tests/BrewMeshCheck.java','r102/tests/VaultCheck.java','r102/tests/BytecodeCheck.java','r102/tests/WristCheck.java','r102/tests/DynamicsCheck.java','r102/tests/CivicBridgeTest.java','r102/tests/TripDspCheck.java','r102/tests/PackCheck.java'],check=True)
for klass in ['me.copimine.client.GeyserMeshContract','me.copimine.fabric.event.GeyserTargetContract','me.copimine.fabric.election.CivicBridgeTest','BytecodeCheck','me.copimine.client.WristCheck','me.copimine.fabric.event.DynamicsCheck','me.copimine.client.VaultCheck','me.copimine.client.brew.BrewMeshCheck','me.copimine.client.ProcessionCheck','me.copimine.client.TripDspCheck','me.copimine.fabric.auth.PackCheck']:
    if subprocess.run([str(JDK25_BIN/'java.exe'),'-Xverify:all','-cp',os.pathsep.join(cp),klass]).returncode:
        raise SystemExit(1)
