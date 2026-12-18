#!/usr/bin/env bash
# Runtime-only, inbound new external TCP/25565 guard. Does not read/write
# persistent firewall rules, stop services or change whitelist/auth/VPN.
set -Eeuo pipefail
umask 077
expected_host=server-rpgrp
nft=/usr/sbin/nft
die(){ printf 'ADMISSION_GUARD_STOP: %s\n' "$*" >&2; exit 1; }
usage(){
  printf '%s\n' 'Usage: main-admission-guard.sh start|status|stop 16_lowercase_hex_token' \
   'start requires COPIMINE_ADMISSION_GUARD_APPROVED=server-rpgrp/25565 (explicit approval)' \
   'Runtime-only auto-removal after 45 minutes; does not change saved firewall rules.' \
   'No action without arguments. Closing admission does not stop existing connections.'
}
[[ $# -gt 0 ]] || { usage; exit 0; }
[[ $# = 2 && $2 =~ ^[a-f0-9]{16}$ ]] || die 'invalid argument or token'
mode=$1
token=$2
table="copimine_25565_$token"
timer="copimine-admission-cleanup-$token"
state="/run/copimine-admission-$token"
ttl=2700
test "$EUID" = 0 || die 'approved root operator required'
test "$(hostname -s)" = "$expected_host" || die 'wrong host'
test -x "$nft" || die 'nft unavailable'
clock_up(){ cut -d' ' -f1 /proc/uptime | cut -d. -f1; }
table_digest(){ "$nft" --stateless list table inet "$table" | sha256sum | cut -d' ' -f1; }
healthy(){
  test "$(stat -c '%u:%a' -- "$state")" = 0:700 || return 1
  test -f "$state/sha" -a -f "$state/deadline" || return 1
  systemctl is-active --quiet "$timer.timer" || return 1
  systemctl show "$timer.timer" -p Triggers --value | grep -Fx "$timer.service" >/dev/null || return 1
  local actual end
  actual=$(table_digest) || return 1
  test "$actual" = "$(cat "$state/sha")" || return 1
  end=$(cat "$state/deadline")
  [[ "$end" =~ ^[0-9]+$ ]] || return 1
  (( end > $(clock_up) )) || return 1
  printf 'ADMISSION_GUARD_ACTIVE token=%s remaining=%s\n' "$token" "$((end-$(clock_up)))"
}
case "$mode" in
  status)
    healthy || die 'guard, nft fingerprint or timer not verified'
    ;;
  start)
    test "${COPIMINE_ADMISSION_GUARD_APPROVED:-}" = 'server-rpgrp/25565' || die 'approval absent'
    test ! -e "$state" || die 'token already used'
    if "$nft" list table inet "$table" >/dev/null 2>&1; then die 'nft table exists'; fi
    if systemctl is-active --quiet "$timer.timer"; then die 'timer exists'; fi
    if "$nft" list tables | grep -E '^table inet copimine_25565_[0-9a-f]{16}$' >/dev/null; then
      die 'another CopiMine guard exists'
    fi
    mkdir -m 0700 -- "$state"
    timed=0
    installed=0
    failed(){
      rc=$?
      if ((rc)); then
        if ((installed)); then "$nft" delete table inet "$table" || true; fi
        if ((timed)); then systemctl stop "$timer.timer" || true; fi
      fi
      return "$rc"
    }
    trap failed EXIT
    cat > "$state/rules.nft" <<RULES
add table inet $table
add chain inet $table input { type filter hook input priority -10; policy accept; }
add rule inet $table input iifname != "lo" tcp dport 25565 ct state new tcp flags & (syn | ack) == syn counter reject with tcp reset comment "copimine_cutover_$token"
RULES
    "$nft" --check -f "$state/rules.nft"
    # Arm first. The timer only deletes our one high-entropy table.
    printf '%s\n' "$(( $(clock_up)+ttl ))" >"$state/deadline"
    systemd-run --quiet --unit="$timer" --on-active="${ttl}s" --timer-property=AccuracySec=1s \
       "$nft" delete table inet "$table"
    timed=1
    systemctl is-active --quiet "$timer.timer" || die 'cleanup timer did not arm'
    "$nft" -f "$state/rules.nft"
    installed=1
    table_digest > "$state/sha"
    healthy || die 'new runtime-only rule did not verify'
    trap - EXIT
    ;;
  stop)
    test -d "$state" -a -f "$state/sha" || die 'token not owned by guarded workflow'
    test "$(stat -c '%u:%a' -- "$state")" = 0:700 || die 'untrusted state directory'
    if "$nft" list table inet "$table" >/dev/null 2>&1; then
      test "$(table_digest)" = "$(cat "$state/sha")" || die 'table was changed; inspect it with operator'
      "$nft" delete table inet "$table"
    fi
    if "$nft" list table inet "$table" >/dev/null 2>&1; then die 'guard removal not confirmed'; fi
    systemctl stop "$timer.timer" >/dev/null 2>&1 || true
    if systemctl is-active --quiet "$timer.timer"; then die 'cleanup timer still active'; fi
    printf 'ADMISSION_GUARD_REMOVED token=%s\n' "$token"
    ;;
  *) usage; exit 1;;
esac
