#!/bin/bash
set -euo pipefail
[ "$(id -u)" = 0 ]
stage=$(realpath "$1"); cd "$stage"
sha256sum -c keepalive.sha256
root=/opt/copimine-site
svc=/etc/systemd/system/copimine-mail-keepalive.service
timer=/etc/systemd/system/copimine-mail-keepalive.timer
env=/etc/copimine-mail-keepalive.env
module=$root/backend/mail_keepalive.py
for path in "$svc" "$timer" "$env" "$module"; do [ ! -e "$path" ] || { echo "Already exists: $path, refusing to replace"; exit 1; };done
IFS= read -r recipient
recipient=${recipient%$'\r'}
[[ "$recipient" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]
systemd-analyze calendar '*-*-* 10:00:00 Europe/Moscow' >/dev/null
/opt/copimine-site/.venv/bin/python -m py_compile mail_keepalive.py
bk=/opt/copimine-backups/mail-keepalive-$(date -u +%Y%m%dT%H%M%SZ)
install -d -m0700 "$bk"
printf 'No existing keepalive module, env or units; rollback disables timer and removes these four newly installed paths.\n' > "$bk/README"
rollback(){ trap - ERR; systemctl disable --now copimine-mail-keepalive.timer >/dev/null 2>&1 || true; rm -f -- "$svc" "$timer" "$env" "$module"; systemctl daemon-reload || true; echo "Keepalive installation rolled back"; }
trap rollback ERR
install -o root -g copimine -m0640 mail_keepalive.py "$module"
install -o root -g root -m0644 copimine-mail-keepalive.service "$svc"
install -o root -g root -m0644 copimine-mail-keepalive.timer "$timer"
install -o root -g root -m0600 /dev/null "$env"
printf 'COPIMINE_MAIL_KEEPALIVE_RECIPIENT=%s\n' "$recipient" > "$env"
unset recipient
systemd-analyze verify "$svc" "$timer"
systemctl daemon-reload
systemctl start copimine-mail-keepalive.service
systemctl enable --now copimine-mail-keepalive.timer
systemctl is-active --quiet copimine-mail-keepalive.timer
systemctl is-active --quiet copimine-registration-outbox.timer
trap - ERR
systemctl list-timers --all copimine-mail-keepalive.timer --no-pager
printf 'Keepalive installed. Backup: %s\n' "$bk"
