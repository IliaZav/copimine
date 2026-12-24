#!/usr/bin/env bash
# Build the installed VII cover component from own sources. No global waves companion required.
set -euo pipefail
: "${JAVA_HOME:?JDK 25}" "${COPIMINE_E2_CORE:?linked E3 server}" "${COPIMINE_SDK_CLASSPATH:?Minecraft 26.4 and Fabric dev classpath}"
here="$(cd "$(dirname "$0")"&&pwd)";orig="$here/../echo-cover/src/main";out="${1:?new output JAR}"
[[ ! -e "$out" ]];d="$(mktemp -d)";trap 'rm -rf -- "$d"' EXIT
mapfile -d '' src < <(find "$here/src/cover/java" -name '*.java' -print0)
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$COPIMINE_E2_CORE:$COPIMINE_SDK_CLASSPATH" -d "$d" "${src[@]}" "$orig/me/copimine/waves/echo/Claim.java" "$orig/me/copimine/waves/echo/mixin/EchoDuelHook.java"
python3 - "$orig" "$d" "$out" <<'PY'
from pathlib import Path
import sys,zipfile,hashlib
res,classes,out=map(Path,sys.argv[1:]);items={}
for p in classes.rglob('*.class'):items[p.relative_to(classes).as_posix()]=p.read_bytes()
for p in res.rglob('*.json'):items[p.relative_to(res).as_posix()]=p.read_bytes()
with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as z:
 for k,b in sorted(items.items()):
  i=zipfile.ZipInfo(k,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
print(hashlib.sha256(out.read_bytes()).hexdigest(),out.name)
PY
