#!/bin/bash
set -euo pipefail
[ "$(id -u)" = 0 ]
stage=$(realpath "$1");cd "$stage"
module=/opt/copimine-site/backend/mail_keepalive.py
svc=/etc/systemd/system/copimine-mail-keepalive-evening.service
env=/etc/copimine-mail-keepalive-evening.env
printf '%s  %s\n' '897477c2be8f745234e5736da8a11886b79a954e85f732a56f980ba97daf37cb' "$module" | sha256sum -c
printf '%s  %s\n' '50bab3b6448b44b1dad5a178b281d6355345ae82ef1a05020bee79bd169c7714' mail_keepalive.py | sha256sum -c
[ ! -e "$svc" ] && [ ! -e "$env" ]
IFS= read -r recipient; recipient=${recipient%$'\r'}
[[ "$recipient" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]
bk=/opt/copimine-backups/mail-keepalive-evening-$(date -u +%Y%m%dT%H%M%SZ)
install -d -m0700 "$bk"; cp -a "$module" "$bk/mail_keepalive.py"
rollback(){ trap - ERR; cp -a "$bk/mail_keepalive.py" "$module"; rm -f -- "$svc" "$env"; systemctl daemon-reload || true; echo "Evening installation rolled back"; }
trap rollback ERR
install -o root -g copimine -m0640 mail_keepalive.py "$module.next"; mv -f "$module.next" "$module"
install -o root -g root -m0644 copimine-mail-keepalive-evening.service "$svc"; install -o root -g root -m0600 /dev/null "$env"
printf 'COPIMINE_MAIL_KEEPALIVE_RECIPIENT=%s\n' "$recipient" > "$env"; unset recipient
systemd-analyze verify "$svc"; systemctl daemon-reload; systemctl start copimine-mail-keepalive-evening.service
systemctl is-active --quiet copimine-mail-keepalive.timer
trap - ERR
printf 'Evening test queued. Backup: %s\n' "$bk"
