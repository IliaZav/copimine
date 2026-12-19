#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd); w=$(cd "$here/.."&&pwd)
site=$(realpath "${1:?merged local Black candidate}")
py="${COPIMINE_TEST_PYTHON:-python3}"
pg="${COPIMINE_TEST_PG_BIN:?directory containing local PostgreSQL test executables}"
qa="$w/election-web/qa"
cm="$w/cm-manual/tests"
ar="$w/ar-web"
def="$w/defense/tests"
orig=$(realpath "${COPIMINE_TEST_BLACK_BASE_TESTS:?original Black fixture test directory}")
work=$(mktemp -d "$here/black-full-qa.XXXXXXXX"); printf 'SITE_QA_RECEIPT=%s\n' "$work"
trap '"$pg"/pg_ctl -D "$work/data" -m fast stop >/dev/null 2>&1 || :' EXIT
port=$("$py" - <<'PY'
from socket import socket
with socket() as s:
    s.bind(('127.0.0.1',0))
    print(s.getsockname()[1])
PY
)
umask 077
"$py" -c 'from secrets import token_hex;print(token_hex(24))' >"$work/password"
pw=$(cat "$work/password")
"$pg"/initdb -D "$work/data" --no-locale -E UTF8 --auth=scram-sha-256 --pwfile="$work/password" >"$work/init.log"
"$pg"/pg_ctl -D "$work/data" -l "$work/db.log" -w -o "-h 127.0.0.1 -k '' -p $port" start >/dev/null
cd "$site"
export PGPASSWORD="$pw" COPIMINE_CM_LOCAL_TEST_PORT="$port"
export COPIMINE_TEST_DSN="postgresql://$(id -un):$pw@127.0.0.1:$port/postgres"
export DEFENSE_TEST_DSN="$COPIMINE_TEST_DSN" PYTHONPATH="$site:$orig:$qa"
# Election's standalone fixture installs module-level doubles; this autouse
# guard restores the real account handler after each election test when suites
# share one Python process. It changes no app or feature logic.
mkdir "$work/election-qa"
cp "$qa/test_elections_web.py" "$work/election-qa/test_elections_web.py"
cat >"$work/election-qa/conftest.py" <<'PYFIX'
import pytest
from web import account,election_web
@pytest.fixture(autouse=True)
def keep_black_app_modules_isolated(monkeypatch):
    monkeypatch.setattr(account, 'current', account.current)
    monkeypatch.setattr(election_web, 'bounded', election_web.bounded)
PYFIX
"$py" -m pytest -q "$orig/test_bank.py" "$ar/test_ar_web.py" "$work/election-qa/test_elections_web.py" "$cm/test_cm_admin.py" "$cm/test_legacy_cm_isolation.py" | tee "$work/pytest.txt"
"$py" "$def/quota_pg.py" | tee "$work/quota-pg.txt"
"$py" "$def/quota_black_integration.py" | tee "$work/quota-site.txt"
