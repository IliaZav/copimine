#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rt="$(realpath ../runtime)"
baseline="$rt/release.jar"
sha=8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df
[ "$(sha256sum "$baseline" | cut -d' ' -f1)" = "$sha" ]
mkdir -p classpath out/{classes,tools,test}
python3 - "$baseline" <<'PY'
from pathlib import Path
import sys, zipfile
queue=[Path(sys.argv[1])]
while queue:
 p=queue.pop()
 with zipfile.ZipFile(p) as z:
  for k in z.namelist():
   if k.startswith('META-INF/jars/') and k.endswith('.jar'):
    w=Path('classpath')/Path(k).name
    w.write_bytes(z.read(k))
    queue.append(w)
PY
cp="$baseline:$rt/client.jar:$(find "$rt/libraries" "$(realpath classpath)" -type f -name '*.jar' | sort | paste -sd:)"
asm="$(find "$rt/libraries/fabric" -type f \( -name 'asm-tree-9.10.1.jar' -o -name 'asm-9.10.1.jar' \) | sort | paste -sd:)"
"$rt/jdk/bin/javac" -proc:none -cp "$cp" -d out/classes $(find src -name '*.java' | sort)
"$rt/jdk/bin/javac" -proc:none -cp "$asm" -d out/tools test/CameraClockPatch.java
"$rt/jdk/bin/java" -cp "out/tools:$asm" CameraClockPatch "$baseline" out/classes
"$rt/jdk/bin/javac" -proc:none -cp out/classes -d out/test test/FlightWitnessTest.java
"$rt/jdk/bin/java" -cp out/test:out/classes me.copimine.fabric.event.FlightWitnessTest
python3 resources-refine.py
python3 - "$baseline" <<'PY'
import hashlib,sys,zipfile
from pathlib import Path
archive=Path('out/wave34-overlay.jar')
layer={}
for root in ('out/classes','resources'):
 for p in Path(root).rglob('*'):
  if p.is_file(): layer[p.relative_to(root).as_posix()]=p.read_bytes()
assert len(layer)==13, list(layer)
with zipfile.ZipFile(sys.argv[1]) as old, zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as output:
 changed=0
 for n, data in sorted(layer.items()):
  if n in old.namelist() and old.read(n)==data:continue
  info=zipfile.ZipInfo(n,(1980,1,1,0,0,0))
  info.compress_type=zipfile.ZIP_DEFLATED
  output.writestr(info,data,compresslevel=9)
  changed+=1
  print(f"{hashlib.sha256(data).hexdigest()}  {n}")
print(f"WAVE34_OVERLAY_READY entries={changed} sha={hashlib.sha256(archive.read_bytes()).hexdigest()}")
PY
