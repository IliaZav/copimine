#!/bin/bash
set -euo pipefail
[ "$(id -u)" = 0 ]
cd "$(realpath "$1")"
module=/opt/copimine-site/backend/mail_keepalive.py
timer=/etc/systemd/system/copimine-mail-keepalive-evening.timer
printf '%s  %s\n' '50bab3b6448b44b1dad5a178b281d6355345ae82ef1a05020bee79bd169c7714' "$module" | sha256sum -c
printf '%s  %s\n' '3c9ba379e57fad055c6932dc75fa12a6905af84a3e633dbefa4e4eceb6f22e85' mail_keepalive.py | sha256sum -c
[ ! -e "$timer" ]
systemd-analyze calendar '*-*-* 19:00:00 Europe/Moscow' >/dev/null
bk=/opt/copimine-backups/mail-keepalive-slot-$(date -u +%Y%m%dT%H%M%SZ)
install -d -m0700 "$bk"; cp -a "$module" "$bk/mail_keepalive.py"
rollback(){ trap - ERR; systemctl disable --now copimine-mail-keepalive-evening.timer || true; rm -f -- "$timer"; cp -a "$bk/mail_keepalive.py" "$module"; systemctl daemon-reload || true; }
trap rollback ERR
install -o root -g copimine -m0640 mail_keepalive.py "$module.next"; mv -f "$module.next" "$module"
install -o root -g root -m0644 copimine-mail-keepalive-evening.timer "$timer"
systemd-analyze verify "$timer";systemctl daemon-reload; systemctl enable --now copimine-mail-keepalive-evening.timer
systemctl is-active --quiet copimine-mail-keepalive-evening.timer;systemctl is-active --quiet copimine-mail-keepalive.timer
trap - ERR
systemctl list-timers --all copimine-mail-keepalive.timer copimine-mail-keepalive-evening.timer --no-pager
printf 'Scheduled evening slot. Backup: %s\n' "$bk"
