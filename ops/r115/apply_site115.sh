#!/bin/bash
set -euo pipefail
stage=$(realpath "$1"); cd "$stage"
root=/opt/copimine-site
old_launcher=7143736916ddab20584e7e85de8f43a4fcb2bbcdc730321e2f8a72d17224aa61
old_dossier=28240c9bdb79524077b41c6feab90ddf516260553c2409ab8e61aa59dbb5962b
old_js=a3c8de6cbafee13e6503c2685f45b5590accd7475fef73e12d6e924b55a3404d
old_index=de97d07c07ae66c95a4e790dec9c78df42674793d2d1334d8a783d7c18790688
printf '%s  %s\n' "$old_launcher" "$root/backend/launcher.py" "$old_dossier" "$root/backend/player_dossier.py" "$old_js" "$root/frontend/assets/js/admin-dossier-20261222.js" "$old_index" "$root/frontend/index.html" | sha256sum -c
sha256sum -c new.sha256
[ ! -e "$root/backend/launcher_security.py" ]
for f in launcher.py player_dossier.py launcher_security.py; do /opt/copimine-site/.venv/bin/python -m py_compile "$f";done
bk=/opt/copimine-backups/site-r115-$(date -u +%Y%m%dT%H%M%SZ)
install -d -m0700 "$bk"
cp -a "$root/backend/launcher.py" "$bk/launcher.py"
cp -a "$root/backend/player_dossier.py" "$bk/player_dossier.py"
cp -a "$root/frontend/assets/js/admin-dossier-20261222.js" "$bk/admin-dossier.js"
cp -a "$root/frontend/index.html" "$bk/index.html"
atomic(){ local s=$1 d=$2 ref=$2; if [ ! -e "$ref" ]; then ref="$root/backend/launcher.py"; fi; install -m "$(stat -c %a "$ref")" -o "$(stat -c %u "$ref")" -g "$(stat -c %g "$ref")" "$s" "$d.r115-next"; mv -f "$d.r115-next" "$d"; }
rollback(){ trap - ERR; atomic "$bk/launcher.py" "$root/backend/launcher.py"; atomic "$bk/player_dossier.py" "$root/backend/player_dossier.py"; atomic "$bk/admin-dossier.js" "$root/frontend/assets/js/admin-dossier-20261222.js"; atomic "$bk/index.html" "$root/frontend/index.html"; rm -f -- "$root/backend/launcher_security.py"; systemctl restart copimine-site.service; echo "R115 website rollback ($bk)"; }
trap rollback ERR
atomic launcher_security.py "$root/backend/launcher_security.py"
atomic launcher.py "$root/backend/launcher.py"
atomic player_dossier.py "$root/backend/player_dossier.py"
atomic admin-dossier.js "$root/frontend/assets/js/admin-dossier-20261222.js"
atomic index.html "$root/frontend/index.html"
systemctl restart copimine-site.service
for i in {1..25}; do
 if systemctl is-active --quiet copimine-site.service && curl --max-time 4 -fsS https://copimine.ru/api/v6/session -o session-check.json; then break; fi; sleep 1
done
systemctl is-active --quiet copimine-site.service
curl --max-time 10 -fsS https://copimine.ru/ > live-index.html; cmp live-index.html index.html
curl --max-time 15 -fsS 'https://copimine.ru/assets/js/admin-dossier-20261222.js?v=r115-anticheat-a' > live-js.js; cmp live-js.js admin-dossier.js
status=$(curl --max-time 10 -sS 'https://copimine.ru/api/v6/admin/players/fixture-unauthed/anticheat-attempts' -o security-denied.json -w '%{http_code}')
[ "$status" = 401 ] || [ "$status" = 403 ]
python3 -c 'import json;data=json.load(open("security-denied.json")); print("Unauthorized security endpoint denied as JSON")'
status=$(curl --max-time 10 -sS -XPOST 'https://copimine.ru/api/v1/launcher/telemetry' -H 'Content-Type: application/json' -d '{"eventType":"anticheat_violation","launcherVersion":"2.0.18"}' -o telemetry-denied.json -w '%{http_code}')
[ "$status" = 401 ] || [ "$status" = 403 ]; python3 -c 'import json;json.load(open("telemetry-denied.json"));print("Unauthenticated launcher telemetry denied as JSON")'
systemctl is-active --quiet copimine-registration-outbox.timer
trap - ERR
echo "R115_SITE_OK backup $bk; actual public JS/index and authorization gates checked; game not restarted."
