#!/usr/bin/env bash
# Explicit operator tool for the verified main Fabric host. Never run from CI.
# The default actions are no-ops; prepare is read-only. apply requires an operator
# to close public admission and pause site mutations independently, and does NOT
# re-open either. PostgreSQL restore is never automatic.
set -Eeuo pipefail
umask 077
host=server-rpgrp
unit=copimine-fabric-test.service
root=/var/lib/copimine-fabric-test/server
world="$root/CopiMine"
jar="$root/mods/CopiMine.jar"
backup_parent=/var/backups/copimine-fabric-test
expected_old=c851a6f489ffa591baf0ba5ec4c3481d8aa37acbac182d968a999dfb931481c7
expected_sql=20bb517dd75b4a3d3ffb2b726e705e9811abc0bfdff69b564e360088ff27e3f8
src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
scan="$src/legacy_ar_audit.py"
admission="$src/main-admission-guard.sh"
witness="$src/main-save-witness.py"
usage() {
  printf '%s\n' 'Usage: main-cutover.sh check|apply CANDIDATE.jar EXPECTED_SHA MIGRATION_019.sql' \
   'Required for apply (explicit out-of-band confirmations): COPIMINE_APPROVE_CUTOVER=server-rpgrp/25565' \
   'COPIMINE_SITE_READY=014ff6 COPIMINE_ADMISSION_GUARD_TOKEN=<token> COPIMINE_SITE_PAUSE_APPROVED=yes' \
   'The script performs no action without arguments. Never point it at a different server.' \
   'Check is read-only. Apply is not for unattended invocation; it does not publish the site or open access.'
}
die(){ printf 'CUTOVER_STOP: %s\n' "$*" >&2; exit 1; }
sha(){ sha256sum -- "$1" | cut -d' ' -f1; }
sql_read() {
  runuser -u postgres -- env -i HOME=/var/lib/postgresql PATH=/usr/bin:/bin \
    PGOPTIONS='-c default_transaction_read_only=on -c statement_timeout=3000 -c lock_timeout=1500' \
    psql -X -w -A -t --set ON_ERROR_STOP=1 -h /var/run/postgresql -p 5432 -d copimine "$@"
}
slcount(){
  python3 - <<'PY'
import json,socket,struct
def vi(n):
    n &= 0xffffffff;b=bytearray()
    while n>127:b.append((n&127)|128);n>>=7
    return bytes(b)+bytes((n,))
def recv(r):
    n=0
    for i in range(5):
        d=r.read(1)
        if not d:raise RuntimeError('status EOF')
        v=d[0]; n|=(v&127)<<(7*i)
        if v<128:return n
    raise RuntimeError('status oversized')
def pkt(data):return vi(len(data))+data
with socket.create_connection(('127.0.0.1',25565),timeout=3) as s:
    addr=b'localhost'
    s.sendall(pkt(vi(0)+vi(-1)+vi(len(addr))+addr+struct.pack('!H',25565)+vi(1))+pkt(vi(0)))
    with s.makefile('rb') as r:
        if recv(r)>262144 or recv(r)!=0:raise RuntimeError('status packet')
        num=json.loads(r.read(recv(r)))['players']['online']
        if type(num) is not int or num<0:raise RuntimeError('no trusted count')
        print(num)
PY
}
external_sessions(){
  ss -Htn state established 'sport = :25565' | awk '$NF !~ /^(127[.]|\[::1\]:|\[::ffff:127[.])/ {n++} END {print n+0}'
}
validate_current(){
  test "$(hostname -s)" = "$host" || die 'host differs'
  test "$(realpath -- "$root")" = "$root" || die 'non-canonical root'
  test "$(systemctl show "$unit" -p WorkingDirectory --value)" = "$root" || die 'unit root differs'
  systemctl is-active --quiet "$unit" || die 'expected active baseline'
  test "$(sha "$jar")" = "$expected_old" || die 'current JAR changed; redo preflight'
  grep -qx 'white-list=true' "$root/server.properties" || die 'whitelist is not enabled'
  grep -qx 'enforce-whitelist=true' "$root/server.properties" || die 'enforced whitelist is missing'
  grep -qx 'enabled=true' "$root/config/copimine/auth.properties" || die 'Auth is not enabled'
  grep -qx 'server-port=25565' "$root/server.properties" || die 'unexpected configured port'
  test "$(slcount)" = 0 || die 'zero player count could not be verified'
  test "$(external_sessions)" = 0 || die 'some external TCP sessions remain'
  test ! -e "$root/config/copimine/arena.journal" || die 'arena journal requires review'
  if test -f "$root/config/copimine/event.properties"; then
    local phase
    phase=$(awk -F= '$1=="phase"{print $2}' "$root/config/copimine/event.properties")
    test "$phase" = IDLE || die 'event properties exist and are not confirmed idle'
  fi
}
[[ $# -gt 0 ]] || { usage; exit 0; }
[[ $# = 4 ]] || { usage; exit 1; }
mode=$1
[[ "$mode" = check || "$mode" = apply ]] || die 'unknown action'
[[ $EUID = 0 ]] || die 'requires approved operator privileges'
candidate=$(realpath -- "$2")
want=$3
migration=$(realpath -- "$4")
[[ "$want" =~ ^[0-9a-f]{64}$ ]] || die 'invalid candidate checksum'
[[ "$candidate" != "$root/"* && "$migration" != "$root/"* ]] || die 'input must be staged outside live root'
test -f "$candidate" -a -f "$migration" -a -f "$scan" -a -f "$witness" || die 'missing staged input'
test "$(sha "$candidate")" = "$want" || die 'candidate checksum differs'
test "$(sha "$migration")" = "$expected_sql" || die '019 checksum differs'
python3 - "$candidate" <<'PY'
import json,sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    d=json.loads(z.read('fabric.mod.json'))
    assert d['id']=='copimine_rift' and d['depends']['minecraft']=='26.4'
    assert 'me/copimine/fabric/economy/ArNote.class' in z.namelist()
    assert 'me/copimine/fabric/economy/ArItem.class' not in z.namelist()
PY
validate_current
test "$(df -Pk -- "$backup_parent" | awk 'END{print $4}')" -ge 2097152 || die 'less than 2 GiB backup space'
test "$(sql_read -c "SELECT count(*) FROM copimine.cmv4_schema_migrations WHERE version='20261217_018_platform_bank_safety'")" = 1 || die '018 absent or unverified'
test "$(sql_read -c "SELECT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='copimine_fabric_bank')")" = t || die 'Fabric role not confirmed'
test "$(sql_read -c "SELECT count(*) FROM copimine.artifact_pending_deliveries WHERE status IN ('PENDING','DELIVERING','DELIVERY_REVIEW')")" = 0 || die 'outstanding deliveries'
printf '%s\n' 'CHECK_OK main baseline matches; no write performed'
[[ "$mode" == apply ]] || exit 0
test "${COPIMINE_APPROVE_CUTOVER:-}" = 'server-rpgrp/25565' || die 'missing explicit cutover approval'
test "${COPIMINE_SITE_READY:-}" = 014ff6 || die 'site readiness not confirmed'
guard_token=${COPIMINE_ADMISSION_GUARD_TOKEN:-}
[[ "$guard_token" =~ ^[a-f0-9]{16}$ ]] || die 'active external admission guard token required'
guard_remaining(){
  local status n
  status=$(bash "$admission" status "$guard_token") || return 1
  n=${status##*remaining=}
  [[ "$n" =~ ^[0-9]+$ ]] || return 1
  ((n >= $1))
}
guard_remaining 1200 || die 'verified scoped TCP guard needs at least 20 minutes remaining'
test "${COPIMINE_SITE_PAUSE_APPROVED:-}" = yes || die 'site/worker pause was not approved'
exec 9>/run/lock/copimine-main-cutover.lock
flock -n 9 || die 'another cutover is in progress'
validate_current
site_units=(copimine-site.service copimine-site-worker.service)
for service in "${site_units[@]}"; do systemctl is-active --quiet "$service" || die 'site baseline is not active'; done
out=$(mktemp -d "$backup_parent/main-cutover.XXXXXX")
stage="$root/mods/.CopiMine.cutover.$$"
cp --preserve=mode,ownership,timestamps -- "$jar" "$out/previous.jar"
chmod 0600 "$out/previous.jar"
test "$(sha "$out/previous.jar")" = "$expected_old" || die 'rollback JAR mismatch'
atomic_install(){
  test ! -e "$stage" || die 'staging path occupied'
  install -m 0644 -o copimine-fabric-test -g copimine-fabric-test -- "$1" "$stage" &&
    mv -fT -- "$stage" "$jar"
}
stopped=0
installed=0
db_applied=0
site_paused=0
new_started=0
witness_pid=
clear_witness(){
  if [[ -n "$witness_pid" ]]; then
    # Only the child witness created by this script; never signals the game.
    kill -TERM "$witness_pid" 2>/dev/null || true
    wait "$witness_pid" 2>/dev/null || true
    witness_pid=
  fi
}
restore_cold_runtime(){
  guard_remaining 300 || return 1
  test "$(stat -c %d "$root/..")" = "$(stat -c %d "$out")" || return 1
  test "$(sha "$out/runtime.tar")" = "$(cat "$out/runtime.tar.sha256")" || return 1
  local recovered preserved
  recovered=$(mktemp -d "$(dirname "$root")/.restore-cutover.XXXXXX") || return 1
  preserved="$out/new-runtime-preserved"
  test ! -e "$preserved" || return 1
  tar --acls --xattrs --numeric-owner --same-owner --same-permissions -C "$recovered" -xf "$out/runtime.tar" || return 1
  test "$(sha "$recovered/mods/CopiMine.jar")" = "$expected_old" || return 1
  test -f "$recovered/CopiMine/level.dat" || return 1
  guard_remaining 180 || return 1
  mv -T -- "$root" "$preserved" || return 1
  if ! mv -T -- "$recovered" "$root"; then
    mv -T -- "$preserved" "$root" || true
    return 1
  fi
  printf 'COLD_GAME_ROOT_RESTORED failed_runtime_preserved=%s\n' "$preserved"
}
rollback_game(){
  if (( installed )); then
    if (( new_started )); then
      local count sockets service
      count=$(slcount 2>/dev/null || echo unknown)
      sockets=$(ss -Htn state established 'sport = :25565' | awk 'NF{n++} END{print n+0}') || return 1
      if ! guard_remaining 330 || test "$(external_sessions)" != 0 ||
         { test "$count" != 0 && test "$sockets" != 0; }; then
        printf '%s\n' 'NO_AUTO_RESTORE: isolation or zero connections could not be verified' >&2
        return 1
      fi
      if (( site_paused )); then
        systemctl stop "${site_units[@]}" || return 1
        for service in "${site_units[@]}"; do
          test "$(systemctl show "$service" -p MainPID --value)" = 0 || return 1
        done
      fi
    fi
    systemctl stop "$unit" || return 1
    if ! test "$(systemctl show "$unit" -p MainPID --value)" = 0 ||
       test -n "$(ss -H -ltn 'sport = :25565')"; then
      printf '%s\n' 'NO_AUTO_RESTORE: game JVM or listener still running' >&2
      return 1
    fi
    if (( new_started )); then
      restore_cold_runtime || { printf '%s\n' 'COLD_GAME_RESTORE_NEEDS_OPERATOR; live root not wiped' >&2; return 1; }
    elif test "$(sha "$out/previous.jar")" = "$expected_old"; then
      atomic_install "$out/previous.jar" || return 1
    else
      printf '%s\n' 'OLD_JAR_NOT_RESTORED; verify manually while admission remains paused' >&2
      return 1
    fi
  fi
  if (( stopped )); then systemctl start "$unit" || return 1; fi
}
rollback(){
  local rc=$? service
  (( rc )) || return 0
  set +e
  clear_witness
  printf 'CUTOVER_FAILED rc=%s backup=%s sql019_committed=%s\n' "$rc" "$out" "$db_applied" >&2
  rollback_game || printf 'BASELINE_GAME_RESTART_REQUIRES_OPERATOR\n' >&2
  # Old site remains compatible with additive 019, so it may be resumed even if
  # restoring the game needs an operator. Never restore PostgreSQL automatically.
  if (( site_paused )); then
    systemctl start "${site_units[@]}" || printf 'SITE_BASELINE_RESTART_REQUIRES_OPERATOR\n' >&2
    for service in "${site_units[@]}"; do
      systemctl is-active --quiet "$service" || printf 'SITE_BASELINE_NOT_ACTIVE: %s\n' "$service" >&2
    done
  fi
  printf 'GAME_ADMISSION_MUST_STAY_PAUSED. No automatic DB restore.\n' >&2
  return "$rc"
}
trap rollback EXIT
site_paused=1
systemctl stop "${site_units[@]}"
for service in "${site_units[@]}"; do
  test "$(systemctl show "$service" -p MainPID --value)" = 0 || die 'site writer still running'
done
# A last check after stopping site writes, even if a close/request was in flight.
test "$(sql_read -c "SELECT count(*) FROM copimine.artifact_pending_deliveries WHERE status IN ('PENDING','DELIVERING','DELIVERY_REVIEW')")" = 0 || die 'outstanding deliveries after site pause'
test "$(slcount)" = 0 || die 'a player appeared before stop'
test "$(external_sessions)" = 0 || die 'some external TCP sessions remain before stop'
guard_remaining 1100 || die 'admission guard no longer verified before stop'
# Empty pause alone calls save with flush=false. A textual "Saving worlds"
# line is emitted BEFORE disk flushes, and Java's concurrent logger shutdown
# can suppress it altogether. Witness the owned lock's explicit final release
# and close from the actual original Server thread after vanilla's save path,
# plus preservation/rotation of the original level.dat, before the next boot.
old_pid=$(systemctl show "$unit" -p MainPID --value)
old_inv=$(systemctl show "$unit" -p InvocationID --value)
[[ "$old_pid" =~ ^[1-9][0-9]+$ && "$old_inv" =~ ^[a-f0-9]{32}$ ]] || die 'no original process identity'
pause_seen(){
  journalctl -q "_SYSTEMD_INVOCATION_ID=$old_inv" --no-pager -o cat | awk '
    /Server empty for [0-9]+ seconds, pausing/ {paused=1}
    /joined the game|logged in with entity id|[Rr]esuming|[Uu]npausing/ {paused=0}
    END{exit !paused}'
}
pause_seen || die 'original empty-server pause not positively observed'
python3 -I "$witness" --pid "$old_pid" --world "$world" --unit "$unit" --invocation "$old_inv" \
  --timeout 120 --ready-file "$out/save-witness.armed" --proof-file "$out/save-witness.proof" \
  >"$out/save-witness.log" 2>&1 &
witness_pid=$!
for i in {1..100}; do
  [[ ! -s "$out/save-witness.armed" ]] || break
  kill -0 "$witness_pid" 2>/dev/null || die 'native save witness could not be armed'
  sleep .1
done
grep -Eq "^WITNESS_ARMED pid=${old_pid} tid=[0-9]+ fd=[0-9]+ invocation=${old_inv}$" "$out/save-witness.armed" || die 'native save witness not armed'
test "$(systemctl show "$unit" -p MainPID --value)" = "$old_pid" || die 'original pid changed'
test "$(systemctl show "$unit" -p InvocationID --value)" = "$old_inv" || die 'original invocation changed'
test "$(slcount)" = 0 && test "$(external_sessions)" = 0 && pause_seen || die 'idle admission changed before stop'
stopped=1
systemctl stop "$unit"
test "$(systemctl show "$unit" -p MainPID --value)" = 0 || die 'Java still running'
test -z "$(ss -H -ltn 'sport = :25565')" || die 'game port still listening'
if wait "$witness_pid"; then witness_pid=; else witness_pid=; die 'terminal native save/close not positively witnessed'; fi
grep -Fqx "WITNESS_PASS pid=$old_pid invocation=$old_inv flush_lock_and_level_rotation=verified" \
  "$out/save-witness.proof" || die 'no complete proof from this exact process'
printf 'VERIFIED_NATIVE_SAVE_AND_CLOSE invocation=%s\n' "$old_inv"
# Require one filesystem for an atomic directory restore. Avoid skipping a
# silently nested mount. Save the whole stopped tree rather than overwriting
# selected directories after a new mod has modified world data.
if findmnt -rn -o TARGET | awk -v p="$root/" 'index($0,p)==1{f=1} END{exit !f}'; then
  die 'nested mount in game root: separate backup required'
fi
tar --acls --xattrs --numeric-owner --one-file-system -C "$root" -cf "$out/runtime.tar" -- .
tar -tf "$out/runtime.tar" >/dev/null
sha "$out/runtime.tar" > "$out/runtime.tar.sha256"
# Full restore rehearsal on the same filesystem, before altering either source.
# The unique TemporaryDirectory contains the extracted copy, never the active root.
python3 -I - "$out" "$root" "$expected_old" <<'PY_VERIFY_COLD'
import hashlib, os, shutil, subprocess, sys, tempfile
from pathlib import Path
out, root = map(Path, sys.argv[1:3])
archive = out / "runtime.tar"
def run(args): subprocess.run(args, check=True, stdout=subprocess.DEVNULL)
def compare(folder): run(["tar","--compare","--acls","--xattrs","--numeric-owner",
                           "--directory",str(folder),"--file",str(archive)])
compare(root)
# Keep room for the post-start backup and a separate real rollback extraction.
if shutil.disk_usage(out).free < archive.stat().st_size + 512 * 1024**2:
    raise SystemExit("insufficient free space for independent restore verification")
with tempfile.TemporaryDirectory(prefix="restored-check.", dir=out) as name:
    restored = Path(name)
    run(["tar","--extract","--acls","--xattrs","--numeric-owner","--same-owner",
         "--same-permissions","--directory",str(restored),"--file",str(archive)])
    with (restored/"mods"/"CopiMine.jar").open("rb") as f:
        if hashlib.file_digest(f, "sha256").hexdigest() != sys.argv[3]:
            raise SystemExit("restored original JAR differs")
    if not (restored/"CopiMine"/"level.dat").is_file():
        raise SystemExit("restored world metadata missing")
    compare(restored)
print("COLD_ARCHIVE_MATCHES_SOURCE_AND_RESTORED_TREE")
PY_VERIFY_COLD
# Save the unit and external configuration as opaque private files. Do not source,
# print or template them. No site directory or environment files are modified.
install -m 0600 -- /etc/systemd/system/copimine-fabric-test.service "$out/unit.service"
for entry in copimine-fabric-alchemy.env copimine-fabric-economy.env; do
  [[ -f /etc/$entry ]] || die 'missing service configuration backing file'
  install -m 0600 -- "/etc/$entry" "$out/$entry"
done
# This is a gate, not a conversion. Both FOUND and INCOMPLETE stop before 019.
python3 -B "$scan" --world "$world" | tee "$out/legacy-ar-aggregate.txt"
# pg_dump is a read-only transaction on the known source, after application writes pause.
# It runs as postgres but writes via root to the private backup directory.
runuser -u postgres -- env -i HOME=/var/lib/postgresql PATH=/usr/bin:/bin \
   PGOPTIONS='-c default_transaction_read_only=on -c statement_timeout=15000 -c lock_timeout=2000' \
   timeout 120 pg_dump -w -h /var/run/postgresql -p 5432 -U postgres -d copimine \
   -Fc --no-owner --no-acl --lock-wait-timeout=2000 >"$out/copimine.dump"
pg_restore -l "$out/copimine.dump" >/dev/null
(cd "$out" && sha256sum previous.jar runtime.tar copimine.dump unit.service copimine-fabric-{alchemy,economy}.env > SHA256SUMS && sha256sum -c SHA256SUMS >/dev/null)
# Re-verify staged code immediately before either irreversible action.
test "$(sha "$migration")" = "$expected_sql" -a "$(sha "$candidate")" = "$want" || die 'staged release changed'
guard_remaining 900 || die 'admission guard no longer verified before migration'
runuser -u postgres -- env -i HOME=/var/lib/postgresql PATH=/usr/bin:/bin \
  PGOPTIONS='-c statement_timeout=30000 -c lock_timeout=2000' \
  psql -X -w -v ON_ERROR_STOP=1 -h /var/run/postgresql -p 5432 -d copimine \
  --single-transaction -f - <"$migration" >"$out/migrate.log" 2>&1
db_applied=1
test "$(sql_read -c "SELECT count(*) FROM copimine.cmv4_schema_migrations WHERE version='20261218_019_fabric_pickup'")" = 1 || die '019 not confirmed'
marker=$(date -u '+%F %T UTC')
installed=1
atomic_install "$candidate"
test "$(sha "$jar")" = "$want" || die 'installed JAR checksum mismatch'
guard_remaining 780 || die 'admission guard no longer verified before game start'
new_started=1
systemctl start "$unit"
for i in {1..120}; do
  if journalctl -u "$unit" --since "$marker" --no-pager -o cat | awk '
    /Done \(/ {boot=1} /COPIMINE_RIFT_READY 26.4/ {rift=1} /COPIMINE_AUTH_READY/ {auth=1}
    /COPIMINE_ECONOMY_READY/ {bank=1} /COPIMINE_ALCHEMY_READY/ {lab=1}
    END {exit !(boot && rift && auth && bank && lab)}'; then
    systemctl is-active --quiet "$unit" || die 'service stopped'
    test "$(slcount)" = 0 || die 'unexpected player during paused admittance'
    test -f "$root/config/copimine/ar.key" -a ! -L "$root/config/copimine/ar.key" || die 'signing key missing'
    test "$(stat -c '%a:%s' "$root/config/copimine/ar.key")" = 600:32 || die 'unsafe signing key metadata'
    install -m 0600 -- "$root/config/copimine/ar.key" "$out/post-start-ar.key"
    guard_remaining 480 || die 'admission guard no longer verified before site resume'
    systemctl start "${site_units[@]}"
    for service in "${site_units[@]}"; do systemctl is-active --quiet "$service" || die 'site baseline did not resume'; done
    trap - EXIT
    printf 'CUTOVER_READY backup=%s jar=%s; website baseline active, maintain paused game admission until owner acceptance\n' "$out" "$want"
    exit 0
  fi
  sleep 1
done
die 'startup markers timed out'
