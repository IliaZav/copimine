#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")"
umask 022
unset PYTHONOPTIMIZE
exec 8>/run/lock/copimine-mod-release.lock
flock -n 8
service=copimine-fabric-test.service
server=/var/lib/copimine-fabric-test/server
mod="$server/mods/CopiMine.jar"
pub=/opt/copimine-site/.venv/bin/python

read -r old new filename < <(python3 - <<'PY'
import json, re
d = json.load(open('release.json'))
assert d['old'] == 'c7dbbcc6f2dacd1a7e509e206c4251f9c20c6bfc0401e862668ee51711a7f2e7'
assert d['priorId'] == '7885d89fca4b4eb3' and d['version'] == '0.15.2-rift-r106'
assert re.fullmatch('[a-f0-9]{64}', d['sha']) and d['filename'] == 'CopiMine-0.15.2-rift-R106-26.4.jar'
print(d['old'], d['sha'], d['filename'])
PY
)

backup="/opt/copimine-backups/rift-r106-${new:0:12}"

function guard_mods {
  (cd "$server/mods" && find . -maxdepth 1 -type f -name '*.jar' ! -name CopiMine.jar -print0 | sort -z | xargs -0 -r sha256sum)
}

function await_ready {
  for i in {1..55}; do
    if systemctl is-active --quiet "$service" && python3 check106.py ready 2>/dev/null; then return 0; fi
    sleep 3
  done
  return 1
}

echo "$old  $mod" | sha256sum -c -
echo "$new  $filename" | sha256sum -c -
"$pub" publish106.py preflight
python3 check106.py pre
"$pub" website106.py pre "$backup"
launcher_sha=$(python3 -c 'import json;print(json.load(open("release.json"))["launcherNew"])')
echo "$launcher_sha  CopimineLauncher.exe" | sha256sum -c -
python3 check106.py idle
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

"$pub" publish106.py stage
id=$(python3 -c 'import json;print(json.load(open("stage.json"))["deploy"])')
cp stage.json release.json "$backup/"
bash ./apply_staged_mod.sh "$id" --dry-run
python3 check106.py idle

activating=0
function rollback {
  local rc=$?
  trap - EXIT INT TERM
  set +e
  echo "Deployment interrupted. Restoring R105." >&2
  if [[ "$activating" == 1 ]]; then "$pub" publish106.py rollback || echo LAUNCHER_ROLLBACK_FAILED >&2; fi
  if [[ -f "$backup/changed" ]]; then
    "$pub" publish106.py restore-launcher || echo LAUNCHER_ROLLBACK_FAILED
    "$pub" website106.py undo "$backup" || echo SITE_ROLLBACK_FAILED
    systemctl restart copimine-site.service
  fi
  if echo "$new  $mod" | sha256sum -c --status -; then
    echo "$old  $backup/prior.jar" | sha256sum -c --status - &&
      cp -a "$backup/prior.jar" "$mod.restore.$$" &&
      mv -f "$mod.restore.$$" "$mod"
  fi
  if [[ $(systemctl show -p MainPID --value "$service") != "$prior_pid" ]] || ! systemctl is-active --quiet "$service"; then systemctl restart "$service"; fi
  echo "$old  $mod" | sha256sum -c -
  await_ready || echo ROLLBACK_READY_FAILED >&2
  "$pub" publish106.py preflight
  exit "$rc"
}
trap rollback EXIT
trap 'exit 130' INT TERM

# 1. Deploy website updates (zero seasonal themes, 2.0.15 play check, supreme admin protection, opt-in appeals)
python3 check106.py idle
"$pub" website106.py install "$backup"
systemctl restart copimine-site.service
ok=0
for i in {1..35}; do
  code=$(curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' --max-time 4 -d '{}' http://127.0.0.1:8001/api/v1/launcher/play || true)
  if [[ "$code" == 401 ]]; then ok=1; break; fi
  sleep 1
done
[[ "$ok" == 1 ]]
echo PLAY_AUTH_OK

# 2. Deploy R106 mod atomically and restart Fabric server at 0 online
python3 check106.py idle
bash ./apply_staged_mod.sh "$id" | tee "$backup/apply.txt"
await_ready
current_pid=$(systemctl show -p MainPID --value "$service")
[[ "$current_pid" -gt 1 && "$current_pid" != "$prior_pid" ]]

python3 - "$service" "$current_pid" <<'PY'
import re, subprocess, sys, time
def journal(pid):
    return subprocess.check_output(['journalctl', '-b', '-u', sys.argv[1], '_PID=' + pid, '--no-pager', '-o', 'cat'], text=True, errors='replace')
for _ in range(15):
    current = journal(sys.argv[2])
    if 'COPIMINE_AUTH_READY' in current and 'COPIMINE_BREW_LAB_READY' in current and 'COPIMINE_SITE_BRIDGE_READY port=25845' in current:
        break
    time.sleep(2)
else:
    raise SystemExit('Missing R106 startup markers')
if re.search(r'VerifyError|MixinApplyError|InvalidMixinException|NoSuchMethodError|NoClassDefFoundError|ClassNotFoundException|BackendException|SQLite JDBC driver missing|grim-datastore.*(?:storage disabled|failed|error)', current, re.I):
    raise SystemExit('JVM or storage startup error')
assert "COPIMINE_PLAY_READY" in current and "COPIMINE_PLAY_UNAVAILABLE" not in current
assert "COPIMINE_AC_APPEAL_BRIDGE_READY host=127.0.0.1 port=25849" in current
assert "copimine_sqlite_jdbc" in current and "grimac" in current.lower()
assert re.search(r'grim-datastore.*storage initialized: [1-9]\d* backend', current, re.I)
print("R106_JOURNAL_AND_GRIM_OK")
PY

python3 check106.py live
echo "$new  $mod" | sha256sum -c -
guard_mods > "$backup/other-mods-after"
cmp "$backup/other-mods" "$backup/other-mods-after"
echo OTHER_MODS_UNCHANGED

# 3. Activate R106 mod & publish Launcher 2.0.15
python3 check106.py idle
activating=1
"$pub" publish106.py activate
note=$(printf '%s' 'R106: музыка композитора на всех фазах босса, обновлённый TAB, точная раскладка на экране входа, защита высших админов, апелляции автобана с согласием, убраны сезонные темы.' | base64 -w0)
"$pub" /usr/local/bin/copimine-publish-launcher --file "$PWD/CopimineLauncher.exe" --version 2.0.15 --changelog-b64 "$note" --mc-version 26.4 --loader-version 0.20.1 > "$backup/launcher-result.json"
for f in /var/lib/copimine-site/launcher/releases/launcher/{CopimineSetup-x64.exe,CopimineLauncher-2.0.15-*.exe}; do
  [[ -f "$f" && ! -L "$f" ]]
  echo "$launcher_sha  $f" | sha256sum -c -
  chown copimine-site:copimine "$f"
  chmod 0644 "$f"
done
for file in /var/lib/copimine-site/launcher/releases/mod/*R106* /var/lib/copimine-site/launcher/releases/mod/*r106*; do
  if [[ -f "$file" && ! -L "$file" ]]; then chown copimine-site:copimine "$file"; chmod 0644 "$file"; fi
done

ok=0
for i in {1..10}; do
  if python3 check106.py post 2>/dev/null; then ok=1; break; fi
  sleep 3
done
[[ "$ok" == 1 ]]
systemctl is-active "$service"
trap - EXIT INT TERM
echo R106_DEPLOY_COMPLETE
