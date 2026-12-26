from pathlib import Path
import hashlib, io, os, shutil, subprocess, zipfile

base = Path(__file__).resolve().parents[1]
os.chdir(base)

r75 = (base / "CopiMine-R75.jar").resolve()
assert hashlib.sha256(r75.read_bytes()).hexdigest() == "e849d44fa6f8299bb285629195ab88e4a1d9edc3b07f125bcc491179d979f794", "Unexpected R75 base JAR hash!"

lab = base / "lab"
cp = [p for d in ("versions", "libraries", "api") for p in (lab / d).rglob("*.jar")]
javac = r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin\javac.exe"
java = r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot\bin\java.exe"

out = base / "classes76"
if out.exists():
    shutil.rmtree(out)
out.mkdir(parents=True)

srcs = sorted(Path("r76-civic/src").rglob("*.java"))
subprocess.run([
    javac, "--release", "25", "-proc:none", "-encoding", "UTF-8",
    "-cp", os.pathsep.join(map(str, [r75, *cp])),
    "-d", str(out), *map(str, srcs)
], check=True)

# Compile & execute standalone unit tests against CivicStateStore + ElectionLedger
test_out = base / "classes76-test"
if test_out.exists():
    shutil.rmtree(test_out)
test_out.mkdir(parents=True)
test_src = Path("r76-civic/tests/CivicBridgeTest.java")
subprocess.run([
    javac, "--release", "25", "-proc:none", "-encoding", "UTF-8",
    "-cp", os.pathsep.join(map(str, [out, r75, *cp])),
    "-d", str(test_out), str(test_src)
], check=True)
subprocess.run([
    java, "-cp", os.pathsep.join(map(str, [test_out, out, r75, *cp])),
    "me.copimine.fabric.election.CivicBridgeTest"
], check=True)

# Build overlay JAR on top of CopiMine-R75.jar (strictly civic/platform classes only — zero Rift diff!)
overlay = {p.relative_to(out).as_posix(): p for p in out.rglob("*.class")}
allowed_prefixes = ("me/copimine/fabric/election/", "me/copimine/fabric/platform/NativeSiteModule")
assert all(n.startswith(allowed_prefixes) for n in overlay), f"Unexpected overlay class: {sorted(overlay)}"

target = base / "CopiMine-R76.jar"
with zipfile.ZipFile(r75) as z, zipfile.ZipFile(target, "w") as dest:
    for n in z.namelist() + sorted(set(overlay) - set(z.namelist())):
        data = overlay[n].read_bytes() if n in overlay else z.read(n)
        info = zipfile.ZipInfo(n, (2026, 12, 26, 21, 0, 0))
        dest.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=7)

with zipfile.ZipFile(r75) as z, zipfile.ZipFile(target) as d:
    assert set(z.namelist()) | set(overlay) == set(d.namelist())
    changed = [n for n in z.namelist() if z.read(n) != d.read(n)]
    added = sorted(set(d.namelist()) - set(z.namelist()))
    assert set(changed) <= set(overlay)
    assert all(n.startswith(allowed_prefixes) for n in changed + added)
    print("Changed:", len(changed), "Added:", len(added))
    for n in sorted(changed + added):
        print("  ", n)

sha = hashlib.sha256(target.read_bytes()).hexdigest()
print(f"CopiMine-R76.jar size={target.stat().st_size} sha256={sha}")
