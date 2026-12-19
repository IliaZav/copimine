#!/usr/bin/env bash
set -euo pipefail
D=$(cd "$(dirname "$0")"&&pwd); BASE=$(realpath "$1"); R=$(realpath "$2"); OUT=$(realpath -m "$3")
echo "5a229a6389caa8c061a0c796153c14259ed07425619ccfb951228c2afddf28d4  $BASE" | sha256sum --check
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
CP=$(cat "$R/compile.cp")
"$R/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$BASE:$CP" -d "$WORK" "$D"/src/*.java
"$R/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$WORK:$BASE:$CP" -d "$WORK" "$D"/tests/DirectorVisualContract.java
"$R/jdk/bin/java" -cp "$WORK:$BASE:$CP" me.copimine.client.DirectorVisualContract
python3 - "$BASE" "$OUT" "$WORK" <<'PY'
from pathlib import Path
import sys
import zipfile
original, target, classes = map(Path, sys.argv[1:])
assert original != target
names = {'me/copimine/client/'+n+'.class' for n in ('SealArenaRevealRenderer','SealArenaRevealMesh','SealCeilingRift')}
with zipfile.ZipFile(original) as before, zipfile.ZipFile(target,'w') as after:
    assert names.issubset(before.namelist())
    for item in before.infolist():
        data = (classes/item.filename).read_bytes() if item.filename in names else before.read(item)
        after.writestr(item,data)
with zipfile.ZipFile(original) as before, zipfile.ZipFile(target) as after:
    assert before.namelist() == after.namelist()
    assert {n for n in names if before.read(n)!=after.read(n)} == names
    assert {n for n in before.namelist() if before.read(n)!=after.read(n)} == names
print('EXACT_OVERLAY_PASS', *sorted(names), sep='\n')
PY
sha256sum "$OUT"
