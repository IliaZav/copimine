#!/usr/bin/env bash
set -eu
if [ "$#" -ne 1 ]; then echo "Usage: bash prepare-runtime.sh <new-runtime-dir>" >&2; exit 2; fi
runtime="$(realpath -m "$1")"
mkdir -p "$runtime"
cd "$runtime"
api=https://maven.fabricmc.net
mods=https://copimine.ru/assets/downloads
pin() {
  local sum="$1" url="$2" dest="$3" tool="$4"
  if [[ -f "$dest" ]] && printf '%s  %s\n' "$sum" "$dest" | "$tool" --check --status; then return; fi
  curl -fsSL --retry 2 --connect-timeout 12 "$url" -o "$dest.part"
  printf '%s  %s\n' "$sum" "$dest.part" | "$tool" --check --status
  mv "$dest.part" "$dest"
}
pin 195cb914d0b2986d33012482f306dddfc6fd95f5e01f792c5cf3c81441ac99b2 "$mods/copimine-fabric-0.13.7-mc26.4-504f57f79877.zip" prod-client.zip sha256sum &
j1=$!
pin 61082a6d523bb729ae1e775a0c3c74bdee576c27 https://piston-data.mojang.com/v1/objects/61082a6d523bb729ae1e775a0c3c74bdee576c27/server.jar server.jar sha1sum &
j2=$!
pin 4c2bf9e253762186ec9d85a4583ace96caa2a82e https://piston-data.mojang.com/v1/objects/4c2bf9e253762186ec9d85a4583ace96caa2a82e/client.jar client.jar sha1sum &
j3=$!
mkdir -p libraries/fabric
pin d0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad "$api/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar" libraries/fabric/fabric-loader-0.20.1.jar sha256sum &
j4=$!
(
 if [ ! -x jdk/bin/java ]; then
   curl -fsSL --retry 2 https://jdk.java.net/archive/ -o jdk-archive.html
   jurl=$(python3 - <<'PY'
from pathlib import Path
import re
s=Path('jdk-archive.html').read_text()
m=re.findall(r'https://download\.java\.net/java/GA/jdk25\.0\.1/[^"/]+/[^"/]+/GPL/openjdk-25\.0\.1_linux-x64_bin\.tar\.gz',s)
assert m
print(m[0])
PY
)
   sha=$(curl -fsSL --connect-timeout 15 "$jurl.sha256" | tr -d '[:space:]')
   [[ "$sha" =~ ^[0-9a-f]{64}$ ]]
   pin "$sha" "$jurl" jdk25.tar.gz sha256sum
   mkdir -p jdk
   tar xzf jdk25.tar.gz --strip-components=1 -C jdk
 fi
) &
j5=$!
curl -fsSL --retry 2 "$api/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.json" -o loader.json
for pid in "$j1" "$j2" "$j3" "$j4" "$j5"; do wait "$pid"; done
if ! [ -f release.jar ]; then unzip -p prod-client.zip 'mods/CopiMine-0.13.7+26.4.jar' > release.jar; fi
printf '%s  %s\n' 504f57f79877fd58958e3d64810cfe064dfdfbf0753c52e62355248511dd485a release.jar | sha256sum --check
unzip -p release.jar 'META-INF/jars/fabric-api-0.169.4+26.4.jar' > fabric-api.jar
printf '%s  %s\n' 789eaeb483dc47eb26946550e3df675c44051d92f7c5d1658a585e9c5fcc29a7 fabric-api.jar | sha256sum --check
python3 - <<'PY'
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib,json,subprocess,zipfile
common=json.loads(Path('loader.json').read_text())['libraries']['common']
def check_lib(d):
    assert d['url']=='https://maven.fabricmc.net/'
    g,c,v=d['name'].split(':')
    name=f'{c}-{v}.jar'
    dest=Path('libraries/fabric')/name
    if not dest.is_file() or hashlib.sha256(dest.read_bytes()).hexdigest()!=d['sha256']:
        url=d['url']+g.replace('.','/')+f'/{c}/{v}/{name}'
        tmp=dest.with_suffix('.part')
        subprocess.run(['curl','-fsSL','--retry','2','--connect-timeout','9','--max-time','30',url,'-o',str(tmp)],check=True)
        assert hashlib.sha256(tmp.read_bytes()).hexdigest()==d['sha256'],name
        tmp.replace(dest)
with ThreadPoolExecutor(5) as pool:list(pool.map(check_lib,common))
for jar,dest,prefix in [('server.jar','libraries/mojang',('META-INF/libraries/','META-INF/versions/')),('fabric-api.jar','libraries/compile-api',('META-INF/jars/',))]:
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.startswith(prefix) and n.endswith('.jar'):
                p=Path(dest)/n; p.parent.mkdir(parents=True,exist_ok=True)
                assert '..' not in n.split('/')
                p.write_bytes(z.read(n))
print('PINNED_RUNTIME_READY')
PY
jdk/bin/java -version
