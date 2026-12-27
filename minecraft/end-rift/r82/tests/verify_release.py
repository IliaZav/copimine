from pathlib import Path
import os, subprocess

JDK25_BIN = Path(r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin")
if not (JDK25_BIN / "javac.exe").is_file() or not (JDK25_BIN / "java.exe").is_file():
    raise SystemExit(f"JDK 25 not found at {JDK25_BIN}")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

out = Path("verify82")
out.mkdir(exist_ok=True)
cp = [
    "CopiMine-R82.jar",
    "map74/client-api.jar",
    str(out),
] + [str(p) for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]

subprocess.run([str(JDK25_BIN/'javac.exe'),'--release','25','-proc:none','-encoding','UTF-8','-d',str(out),'-cp',os.pathsep.join(cp),'r82/tests/ProcessionCheck.java','r82/tests/BrewMeshCheck.java','r82/tests/VaultCheck.java','r82/tests/BytecodeCheck.java','r82/tests/WristCheck.java','r82/tests/DynamicsCheck.java','r82/tests/CivicBridgeTest.java'],check=True)
for klass in ['me.copimine.fabric.election.CivicBridgeTest','BytecodeCheck','me.copimine.client.WristCheck','me.copimine.fabric.event.DynamicsCheck','me.copimine.client.VaultCheck','me.copimine.client.brew.BrewMeshCheck','me.copimine.client.ProcessionCheck']:
    if subprocess.run([str(JDK25_BIN/'java.exe'),'-Xverify:all','-cp',os.pathsep.join(cp),klass]).returncode:
        raise SystemExit(1)
