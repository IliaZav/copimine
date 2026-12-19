#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
r="${COPIMINE_RUNTIME_DIR:-/tmp/copimine-official-runtime-0146}"
base="${1:-$r/release.jar}"
mkdir -p ./deps ./overlay
printf '%s  %s\n' 54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309 "$base" | sha256sum -c
loader="$(find "$r/libraries/fabric" -name 'fabric-loader-0.20.1.jar' -print -quit)"
unzip -p "$loader" META-INF/jars/mixinextras-fabric-0.5.5.jar > deps/mixinextras-fabric.jar
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$base:$(cat "$r/compile.cp"):deps/mixinextras-fabric.jar" -d overlay $(find src -name '*.java' -print | sort)
cp resources/copimine.guardian-early-0147.server.mixins.json overlay/
python3 - "$base" <<'PY'
import json
import pathlib
import sys
import zipfile
base = sys.argv[1]
output = pathlib.Path('CopiMine-0.14.6-early-guardian-0147-test.jar')
root = pathlib.Path('overlay')
registration = dict(config='copimine.guardian-early-0147.server.mixins.json', environment='server')
with zipfile.ZipFile(base) as orig, zipfile.ZipFile(output, 'w') as new:
    for info in orig.infolist():
        data = orig.read(info)
        if info.filename == 'fabric.mod.json':
            current = json.loads(data)
            assert not any(isinstance(c, dict) and c['config'] == registration['config'] for c in current['mixins'])
            current['mixins'].append(registration)
            data = (json.dumps(current, ensure_ascii=False, indent=2) + '\n').encode()
        new.writestr(info, data)
    for path in sorted(root.rglob('*')):
        if path.is_file():
            name = path.relative_to(root).as_posix()
            assert name not in orig.namelist(), name
            info = zipfile.ZipInfo(name)
            info.compress_type = zipfile.ZIP_DEFLATED
            new.writestr(info, path.read_bytes())
print(output)
PY
