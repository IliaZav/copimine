#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
pg=${COPIMINE_TEST_PG_BIN:-$root/vendor/pg/bin}
work=$(mktemp -d "$root/pg-benign.XXXXXXXX")
trap '"$pg"/pg_ctl -D "$work/data" -m fast stop >/dev/null 2>&1 || :' EXIT
python3 -c 'import secrets; print(secrets.token_hex(24))' >"$work/password"
chmod 600 "$work/password"
"$pg"/initdb -D "$work/data" --no-locale -E UTF8 --auth=scram-sha-256 --pwfile="$work/password" >/dev/null
port=$(python3 - <<'SOCKET'
import socket
with socket.socket() as s:
    s.bind(('127.0.0.1',0))
    print(s.getsockname()[1])
SOCKET
)
"$pg"/pg_ctl -D "$work/data" -l "$work/db.log" -w -o "-h 127.0.0.1 -k '' -p $port" start >/dev/null
DEFENSE_TEST_DSN="host=127.0.0.1 port=$port dbname=postgres password=$(cat "$work/password")" PYTHONPATH="${COPIMINE_TEST_PSYCOPG:-$root/vendor/py}" \
  PYTHONDONTWRITEBYTECODE=1 python3 "$root/tests/quota_pg.py"
if [[ -n ${COPIMINE_TEST_BLACK:-} ]]; then
    DEFENSE_TEST_DSN="host=127.0.0.1 port=$port dbname=postgres password=$(cat "$work/password")" \
      PYTHONPATH="$COPIMINE_TEST_BLACK:${COPIMINE_TEST_WEBDEPS:-$root/vendor/webdeps}" PYTHONDONTWRITEBYTECODE=1 \
      python3 "$root/tests/quota_black_integration.py"
fi
