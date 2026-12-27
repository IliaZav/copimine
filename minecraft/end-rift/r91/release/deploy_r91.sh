#!/usr/bin/env bash
set -Eeuo pipefail
cd /tmp/cm_r91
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
assert d['old']=='4695d1e7f42e785a43e32d02c7dc0bd4c0bf3baa3214e0ffce749d150486e8ad'
assert d['priorId']=='b25a2c87317d4559' and d['version']=='0.15.2-rift-r91'
assert re.fullmatch('[a-f0-9]{64}',d['sha']) and d['filename']=='CopiMine-0.15.2-rift-R91-26.4.jar'
print(d['old'],d['sha'],d['filename'])
PY
)
backup="/opt/copimine-backups/rift-r91-${new:0:12}"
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
  echo "Deployment interrupted. Restoring R90." >&2
  if [[ "$activating" == 1 ]]; then "$pub" publish.py rollback || echo LAUNCHER_ROLLBACK_FAILED >&2; fi
  if echo "$new  $mod" | sha256sum -c --status -; then
    echo "$old  $backup/prior.jar" | sha256sum -c --status - &&
      cp -a "$backup/prior.jar" "$mod.restore.$$" &&
      mv -f "$mod.restore.$$" "$mod" &&
      systemctl restart "$service"
  fi
  echo "$old  $mod" | sha256sum -c -
  await_ready || echo ROLLBACK_READY_FAILED >&2
  "$pub" publish.py preflight
  exit "$rc"
}
trap rollback EXIT
trap 'exit 130' INT TERM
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
else: raise SystemExit('Missing R91 startup markers')
grim='ac.grim.grimac.api.storage.backend.BackendException: SQLite JDBC driver missing: org.sqlite.JDBC'
missing='Caused by: java.lang.ClassNotFoundException: org.sqlite.JDBC'
lines=current.splitlines()
for i,line in enumerate(lines):
    if re.search('VerifyError|MixinApplyError|InvalidMixinException|NoSuchMethodError|NoClassDefFoundError|ClassNotFoundException',line):
        if line.strip()==missing and grim in prior and missing in prior and grim in '\n'.join(lines[max(0,i-24):i]) and current.count(missing)<=prior.count(missing):
            print('KNOWN_GRIM_STORAGE_DRIVER_ERROR_PRESENT_ON_R90')
            continue
        raise SystemExit('Unexpected JVM error after restart: ' + line)
PY
echo JOURNAL_OK
python3 check.py live
echo "$new  $mod" | sha256sum -c -
guard_mods > "$backup/other-mods-after"
cmp "$backup/other-mods" "$backup/other-mods-after"
echo OTHER_MODS_UNCHANGED
python3 check.py idle
activating=1
"$pub" publish.py activate
for file in /var/lib/copimine-site/launcher/releases/mod/*R91* /var/lib/copimine-site/launcher/releases/mod/*r91*; do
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
echo R91_DEPLOY_COMPLETE
