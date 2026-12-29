#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")"
umask 077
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
assert d['old']=='359d25b8013037c60cb347a60d4df26737fa2040c7618b174c50700630860aa8'
assert d['priorId']=='882a053915c346c0' and d['version']=='0.15.2-rift-R109'
assert re.fullmatch('[a-f0-9]{64}',d['sha']) and d['filename']=='CopiMine-R109-26.4.jar'
print(d['old'],d['sha'],d['filename'])
PY
)
backup="/opt/copimine-backups/rift-R109-${new:0:12}"
function guard_mods {
  (cd "$server/mods" && find . -maxdepth 1 -type f -name '*.jar' ! -name CopiMine.jar -print0 | sort -z | xargs -0 -r sha256sum)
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
assert data['phase']=='RECOVERY_REQUIRED' and data['official']=='false' and data['wave']=='1' and data['generation']=='1798376326507'
assert data['bossPhase']=='0' and float(data['bossHealth'])==1024
print('PRIOR_CHECKPOINT_OK')
PY
}
require_checkpoint
echo "$old  $mod" | sha256sum -c -
echo "$new  $filename" | sha256sum -c -
"$pub" publish.py preflight
python3 check.py pre
python3 check.py idle
if [[ "${1:-}" == preflight ]]; then exit 0; fi
[[ "${1:-}" == apply ]]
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
"$pub" publish.py stage
id=$(python3 -c 'import json;print(json.load(open("stage.json"))["deploy"])')
cp stage.json release.json "$backup/"
bash ./apply_staged_mod.sh "$id" --dry-run
echo DRY_RUN_OK
python3 check.py idle
activating=0
function rollback {
  local rc=$?
  trap - EXIT INT TERM
  set +e
  echo "Deployment interrupted. Restoring R107.2." >&2
  if [[ "$activating" == 1 ]]; then "$pub" publish.py rollback || echo LAUNCHER_ROLLBACK_FAILED >&2; fi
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
python3 check.py idle
require_checkpoint
"$pub" publish.py preflight
echo "$old  $mod" | sha256sum -c -
guard_mods | cmp "$backup/other-mods" -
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
else: raise SystemExit('Missing R109 startup markers')
if re.search(r'VerifyError|MixinApplyError|InvalidMixinException|NoSuchMethodError|NoClassDefFoundError|ClassNotFoundException|BackendException|SQLite JDBC driver missing|grim-datastore.*(?:storage disabled|failed|error)',current,re.I):
    raise SystemExit('JVM or storage startup error')
assert "COPIMINE_PLAY_READY" in current and "COPIMINE_PLAY_UNAVAILABLE" not in current
assert "copimine_sqlite_jdbc" in current and "grimac" in current.lower()
assert re.search(r'grim-datastore.*storage initialized: [1-9]\d* backend',current,re.I)
assert re.search(r'grim-datastore.*SQLite engine 3\.50\.3',current,re.I)
print("GRIM_DRIVER_LOADED")
PY
echo JOURNAL_OK
require_checkpoint
python3 check.py live
echo "$new  $mod" | sha256sum -c -
guard_mods > "$backup/other-mods-after"
cmp "$backup/other-mods" "$backup/other-mods-after"
echo OTHER_MODS_UNCHANGED
python3 check.py idle
activating=1
"$pub" publish.py activate
ok=0
for i in {1..10}; do
  if python3 check.py post 2>/dev/null; then ok=1; break; fi
  sleep 3
done
[[ "$ok" == 1 ]]
systemctl is-active "$service"
trap - EXIT INT TERM
echo R109_DEPLOY_COMPLETE
