#!/usr/bin/env bash
set -euo pipefail
own=$(cd "$(dirname "$0")"&&pwd)
runtime=$(realpath "${1:?exact 26.4 runtime}")
artifact=$(realpath "${2:?exact CopiMine artfact}")
mkdir -p "$own/out/classes" "$own/out/test"
"$runtime/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -g:none -cp "$artifact:$(cat "$runtime/compile.cp")" -d "$own/out/classes" $(find "$own/src" -name '*.java' -print | sort)
"$runtime/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$own/out/classes" -d "$own/out/test" $(find "$own/tests" -name '*.java' -print | sort)
"$runtime/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$own/out/classes:$own/out/test" me.copimine.defense.GroundStrideContract
mkdir -p "$own/out"
python3 - "$own" <<'PY'
import pathlib,sys,zipfile
p=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(p/'out/copimine-defense-observe-0.1.0.jar','w') as z:
    for root in (p/'out/classes',p/'resources'):
        for path in sorted(root.rglob('*')):
            if path.is_file():
                info=zipfile.ZipInfo(path.relative_to(root).as_posix(), date_time=(1980,1,1,0,0,0))
                info.compress_type=zipfile.ZIP_DEFLATED
                z.writestr(info,path.read_bytes())
PY
sha256sum "$own/out/copimine-defense-observe-0.1.0.jar"
