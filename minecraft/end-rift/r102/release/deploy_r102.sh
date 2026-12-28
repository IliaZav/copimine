#!/usr/bin/env bash
set -Eeuo pipefail
cd /tmp/cm_r102
umask 022
unset PYTHONOPTIMIZE
exec 8>/run/lock/copimine-mod-release.lock
flock -n 8
service=copimine-fabric-test.service
server=/var/lib/copimine-fabric-test/server
mod="$server/mods/CopiMine.jar"
pub=/opt/copimine-site/.venv/bin/python
read -r old new filename < <(python3 - <<'PY'
import json,re
d=json.load(open('release.json'))
assert d['old']=='823429bfa299acb93a8ec9ea9848dde32a9ef0198ea31b6de702adbcf6dddb20'
assert d['priorId']=='2030de2d29db40be' and d['version']=='0.15.2-rift-r102'
assert re.fullmatch('[a-f0-9]{64}',d['sha']) and d['filename']=='CopiMine-0.15.2-rift-R102-26.4.jar'
print(d['old'],d['sha'],d['filename'])
PY
)
backup="/opt/copimine-backups/rift-r102-${new:0:12}"
function guard_mods {
  (cd "$server/mods" && find . -maxdepth 1 -type f -name '*.jar' ! -name CopiMine.jar ! -name copimine-sqlite-jdbc.jar -print0 | sort -z | xargs -0 -r sha256sum)
}
function await_ready {
  for i in {1..50}; do
    if systemctl is-active --quiet "$service" && python3 check.py ready 2>/dev/null; then return 0; fi
    sleep 3
  done
  return 1
}
# Do not reset a paused test fight, replace its geometry or cross a new event.
event="$server/config/copimine/event.properties"
function require_checkpoint {
  python3 - "$event" <<'PY'
from pathlib import Path
import sys
data=dict(line.split('=',1) for line in Path(sys.argv[1]).read_text().splitlines() if '=' in line)
assert data['phase']=='RECOVERY_REQUIRED' and data['official']=='false' and data['wave']=='8'
assert data['bossPhase']=='0' and float(data['bossHealth'])==1024
print('PRIOR_CHECKPOINT_OK')
PY
}
require_checkpoint
driver="$server/mods/copimine-sqlite-jdbc.jar"
catalog="$server/config/copimine/alchemy.json"
driverhash=416dcb11a96f9a78105809eceebdafbc75c102a39070a1f5b3c3c8fb1b393f72
cataloghash=70c1552d64027b37fada1b77824e988de86dc474a19073ad3c2a310b46bd4468
[[ ! -e "$driver" && ! -L "$driver" && -f "$catalog" && ! -L "$catalog" ]]
echo "$driverhash  copimine-sqlite-jdbc.jar" | sha256sum -c -
echo "$cataloghash  alchemy-r93.json" | sha256sum -c -
python3 - "$catalog" <<'PY'
import json,sys,hashlib
old=json.load(open(sys.argv[1]))
new=json.load(open("alchemy-r93.json"))
assert hashlib.sha256(json.dumps(old,sort_keys=True).encode()).hexdigest()=="ec1e6ad998afa32bf67fe9ff168655f546bf1bafb6ac616e9ebf68cf0afda0a3"
assert new["revision"]==3 and old["recipes"].keys()==new["recipes"].keys()
PY
echo "$old  $mod" | sha256sum -c -
echo "$new  $filename" | sha256sum -c -
"$pub" publish.py preflight
python3 check.py pre
python3 check.py idle
if [[ "${1:-}" == preflight ]]; then exit 0; fi
if [[ -e "$backup" ]]; then backup="$backup-$(date +%Y%m%d-%H%M%S)"; fi
prior_pid=$(systemctl show -p MainPID --value "$service")
[[ "$prior_pid" -gt 1 ]]
mkdir -m 700 "$backup"
echo "RELEASE_BACKUP=$backup"
cp -a "$mod" "$backup/prior.jar"
echo "$old  $backup/prior.jar" | sha256sum -c -
tar -cf "$backup/config.tar" -C "$server" config
tar -df "$backup/config.tar" -C "$server"
chmod 600 "$backup/config.tar"
guard_mods > "$backup/other-mods"
cp -a "$catalog" "$backup/alchemy.before"
tar -xOf "$backup/config.tar" config/copimine/alchemy.json | cmp - "$backup/alchemy.before"
if [[ "${1:-}" == retry ]]; then
  python3 - <<'PY'
import json
s=json.load(open("stage.json"))
assert s["sha"]==json.load(open("release.json"))["sha"]
PY
else
  "$pub" publish.py stage
fi
id=$(python3 -c 'import json;print(json.load(open("stage.json"))["deploy"])')
cp stage.json release.json "$backup/"
bash ./apply_staged_mod.sh "$id" --dry-run
python3 check.py idle
activating=0
function rollback {
  local rc=$?
  trap - EXIT INT TERM
  set +e
  echo "Deployment interrupted. Restoring R91." >&2
  if [[ "$activating" == 1 ]]; then "$pub" publish.py rollback || echo LAUNCHER_ROLLBACK_FAILED >&2; fi
  if [[ -f "$driver" ]] && echo "$driverhash  $driver" | sha256sum -c --status -; then
    mv "$driver" "$backup/rejected-driver.jar"
  fi
  if echo "$cataloghash  $catalog" | sha256sum -c --status -; then
    cp -a "$backup/alchemy.before" "$catalog.restore.$$" && mv -f "$catalog.restore.$$" "$catalog"
  fi
  if echo "$new  $mod" | sha256sum -c --status -; then
    echo "$old  $backup/prior.jar" | sha256sum -c --status - &&
      cp -a "$backup/prior.jar" "$mod.restore.$$" &&
      mv -f "$mod.restore.$$" "$mod"
  fi
  if [[ $(systemctl show -p MainPID --value "$service") != "$prior_pid" ]] || ! systemctl is-active --quiet "$service"; then systemctl restart "$service"; fi
  echo "$old  $mod" | sha256sum -c -
  await_ready || echo ROLLBACK_READY_FAILED >&2
  "$pub" publish.py preflight
  exit "$rc"
}
trap rollback EXIT
trap 'exit 130' INT TERM
cmp "$catalog" "$backup/alchemy.before"
require_checkpoint
[[ ! -e "$driver" && ! -L "$driver" ]]
install -m 0644 copimine-sqlite-jdbc.jar "$driver.new.$$"
mv -T -n "$driver.new.$$" "$driver"
echo "$driverhash  $driver" | sha256sum -c -
cp -a "$catalog" "$catalog.new.$$"
cat alchemy-r93.json > "$catalog.new.$$"
mv -f "$catalog.new.$$" "$catalog"
echo "$cataloghash  $catalog" | sha256sum -c -
python3 check.py idle
bash ./apply_staged_mod.sh "$id" | tee "$backup/apply.txt"
await_ready
current_pid=$(systemctl show -p MainPID --value "$service")
[[ "$current_pid" -gt 1 && "$current_pid" != "$prior_pid" ]]
python3 - "$service" "$prior_pid" "$current_pid" <<'PY'
import re, subprocess, sys, time
def journal(pid):
    return subprocess.check_output(['journalctl','-b','-u',sys.argv[1],'_PID='+pid,'--no-pager','-o','cat'],text=True,errors='replace')
prior=journal(sys.argv[2])
for _ in range(10):
    current=journal(sys.argv[3])
    if 'COPIMINE_AUTH_READY' in current and 'COPIMINE_BREW_LAB_READY' in current and 'COPIMINE_SITE_BRIDGE_READY port=25845' in current:
        break
    time.sleep(2)
else: raise SystemExit('Missing R102 startup markers')
if re.search(r'VerifyError|MixinApplyError|InvalidMixinException|NoSuchMethodError|NoClassDefFoundError|ClassNotFoundException|BackendException|SQLite JDBC driver missing|grim-datastore.*(?:storage disabled|failed|error)',current,re.I):
    raise SystemExit('JVM or storage startup error')
assert "copimine_sqlite_jdbc" in current and "grimac" in current.lower()
assert re.search(r'grim-datastore.*storage initialized: [1-9]\d* backend',current,re.I)
assert re.search(r'grim-datastore.*SQLite engine 3\.50\.3',current,re.I)
print("GRIM_DRIVER_LOADED")
PY
echo JOURNAL_OK
require_checkpoint
echo "$driverhash  $driver" | sha256sum -c -
echo "$cataloghash  $catalog" | sha256sum -c -
python3 check.py live
echo "$new  $mod" | sha256sum -c -
guard_mods > "$backup/other-mods-after"
cmp "$backup/other-mods" "$backup/other-mods-after"
echo OTHER_MODS_UNCHANGED
python3 check.py idle
activating=1
"$pub" publish.py activate
for file in /var/lib/copimine-site/launcher/releases/mod/*R102* /var/lib/copimine-site/launcher/releases/mod/*r102*; do
  if [[ -f "$file" && ! -L "$file" ]]; then chown copimine-site:copimine "$file"; chmod 0644 "$file"; fi
done
ok=0
for i in {1..10}; do
  if python3 check.py post 2>/dev/null; then ok=1; break; fi
  sleep 3
done
[[ "$ok" == 1 ]]
systemctl is-active "$service"
trap - EXIT INT TERM
echo R102_DEPLOY_COMPLETE
