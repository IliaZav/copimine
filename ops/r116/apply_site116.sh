#!/bin/bash
set -euo pipefail
stage=$(realpath "$1");cd "$stage"
root=/opt/copimine-site
printf '%s  %s\n' \
 '4b01598d0b2790feaa4427ebd8544c5fbf4e2e120c5dbe903052641878bb5fdc' "$root/backend/player_dossier.py" \
 '44355ff80efa451f47cbadbee01f1aac00935066ea9b74d8a26167dc062fd4bb' "$root/frontend/assets/js/admin-dossier-20261222.js" \
 '50a10c47bf43b29dc22b6532fc59341166ac5ee870a8411e8910cec1f45a6c40' "$root/frontend/index.html" | sha256sum -c
sha256sum -c new.sha256
/opt/copimine-site/.venv/bin/python -m py_compile player_dossier.py
bk=/opt/copimine-backups/site-r116-$(date -u +%Y%m%dT%H%M%SZ)
install -d -m0700 "$bk"
cp -a "$root/backend/player_dossier.py" "$bk/player_dossier.py"
cp -a "$root/frontend/assets/js/admin-dossier-20261222.js" "$bk/admin-dossier.js"
cp -a "$root/frontend/index.html" "$bk/index.html"
atomic(){ local s=$1 d=$2; install -m "$(stat -c %a "$d")" -o "$(stat -c %u "$d")" -g "$(stat -c %g "$d")" "$s" "$d.r116-next"; mv -f "$d.r116-next" "$d"; }
rollback(){ trap - ERR;atomic "$bk/player_dossier.py" "$root/backend/player_dossier.py";atomic "$bk/admin-dossier.js" "$root/frontend/assets/js/admin-dossier-20261222.js";atomic "$bk/index.html" "$root/frontend/index.html";systemctl restart copimine-site.service;echo "R116 website rollback ($bk)"; }
trap rollback ERR
atomic player_dossier.py "$root/backend/player_dossier.py"
atomic admin-dossier.js "$root/frontend/assets/js/admin-dossier-20261222.js"
atomic index.html "$root/frontend/index.html"
systemctl restart copimine-site.service
for i in {1..25};do
 if systemctl is-active --quiet copimine-site.service && curl --max-time 4 -fsS https://copimine.ru/api/v6/session -o session-check.json;then break;fi;sleep 1
done
systemctl is-active --quiet copimine-site.service
curl --max-time 10 -fsS https://copimine.ru/ > live-index.html;cmp live-index.html index.html
curl --max-time 15 -fsS 'https://copimine.ru/assets/js/admin-dossier-20261222.js?v=20261230-r116-watchlist' > live-js.js;cmp live-js.js admin-dossier.js
for endpoint in '/api/v6/admin/anticheat/watchlist' '/api/v6/admin/players/fixture-unauthed/watchlist' '/api/v6/admin/players/fixture-unauthed/anticheat-attempts';do
 status=$(curl --max-time 10 -sS "https://copimine.ru$endpoint" -o security-denied.json -w '%{http_code}')
 [ "$status" = 401 ] || [ "$status" = 403 ]
done
systemctl is-active --quiet copimine-registration-outbox.timer
trap - ERR
echo "R116_SITE_OK backup $bk; actual public JS/index and three authorization gates checked; game not restarted."
