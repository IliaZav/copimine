#!/usr/bin/env bash
set -euo pipefail
: "${JAVA_HOME:?JDK 25}" "${COPIMINE_CLIENT_CP:?26.4 client SDK, Fabric/Mixin and ORIGINAL client R1}"
here="$(cd "$(dirname "$0")"&&pwd)"; mod="$here/../echo-eyes/src/main";out="${1:?new output JAR}"
[[ ! -e "$out" ]];tmp="$(mktemp -d)";trap 'rm -rf -- "$tmp"' EXIT
mapfile -d '' src < <(find "$mod" -name '*.java' -print0)
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$COPIMINE_CLIENT_CP" -d "$tmp" "${src[@]}"
python3 - "$mod" "$tmp" "$out" <<'PY'
from pathlib import Path
import sys,zipfile
resources,classes,out=map(Path,sys.argv[1:]);items={}
for base in [resources,classes]:
 for f in base.rglob('*'):
  if f.is_file() and f.suffix not in {'.java','.class'} and base==resources or f.is_file() and f.suffix=='.class' and base==classes:items[f.relative_to(base).as_posix()]=f.read_bytes()
with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
 for k,v in sorted(items.items()):
  it=zipfile.ZipInfo(k,(2026,1,1,0,0,0));it.compress_type=zipfile.ZIP_DEFLATED;z.writestr(it,v)
PY
