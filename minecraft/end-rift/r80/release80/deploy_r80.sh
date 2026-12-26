#!/usr/bin/env bash
set -Eeuo pipefail
cd /tmp/cm_r80
umask 022
exec 8>/run/lock/copimine-r80.lock
flock -n 8
service=copimine-fabric-test.service
server=/var/lib/copimine-fabric-test/server
mod="$server/mods/CopiMine.jar"
pub=/opt/copimine-site/.venv/bin/python
read -r old new filename < <(python3 - <<'PY'
import json,re
d=json.load(open('release.json'))
assert d['old']=='d2b0e5fc99f83f495b4bede150c854c343720fc8f7c8ef87f1589d439f1188f7'
assert d['priorId']=='64b3ce466c1546dc' and d['version']=='0.15.2-rift-r80'
assert re.fullmatch('[a-f0-9]{64}',d['sha']) and d['filename']=='CopiMine-0.15.2-rift-R80-26.4.jar'
print(d['old'],d['sha'],d['filename'])
PY
)
backup="/opt/copimine-backups/rift-r80-${new:0:12}"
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
python3 check.py idle
start=$(date '+%Y-%m-%d %H:%M:%S')
activating=0
function rollback {
  local rc=$?
  trap - EXIT INT TERM
  set +e
  echo "Deployment interrupted. Restoring R79." >&2
  if [[ "$activating" == 1 ]]; then "$pub" publish.py rollback || echo LAUNCHER_ROLLBACK_FAILED >&2; fi
  if ! echo "$old  $mod" | sha256sum -c --status -; then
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
journalctl -u "$service" --since "$start" --no-pager | grep -F 'COPIMINE_BREW_LAB_READY' >/dev/null
journalctl -u "$service" --since "$start" --no-pager | grep -F 'COPIMINE_SITE_BRIDGE_READY port=25845' >/dev/null
if journalctl -u "$service" --since "$start" --no-pager | grep -E 'VerifyError|MixinApplyError|InvalidMixinException|NoSuchMethodError|ClassNotFoundException' >/dev/null; then exit 1; fi
echo JOURNAL_OK
python3 check.py live
echo "$new  $mod" | sha256sum -c -
guard_mods > "$backup/other-mods-after"
cmp "$backup/other-mods" "$backup/other-mods-after"
echo OTHER_MODS_UNCHANGED
activating=1
"$pub" publish.py activate
for file in /var/lib/copimine-site/launcher/releases/mod/*R80* /var/lib/copimine-site/launcher/releases/mod/*r80*; do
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
echo R80_DEPLOY_COMPLETE
