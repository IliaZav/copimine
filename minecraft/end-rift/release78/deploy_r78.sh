#!/usr/bin/env bash
set -euo pipefail

RDIR=/tmp/cm_r78
SERVER_DIR=/var/lib/copimine-fabric-test/server
MOD_JAR="$SERVER_DIR/mods/CopiMine.jar"
SERVICE=copimine-fabric-test.service
STATUS_URL=http://127.0.0.1:8001/api/v6/game/status
ELECTIONS_URL=http://127.0.0.1:8001/api/v6/elections
EXPECTED_OLD_SHA="0afd13456778cfa3dcb6d5f31b29bd436f453c630f59b3704d1ca9e2000963f6"

cd "$RDIR"
[[ -f "$RDIR/release.json" ]] || { echo "Missing $RDIR/release.json" >&2; exit 1; }
[[ -f "$RDIR/apply_staged_mod.sh" ]] || { echo "Missing $RDIR/apply_staged_mod.sh" >&2; exit 1; }

read -r OLD_SHA NEW_SHA FILENAME < <(python3 - "$RDIR/release.json" <<'PY'
import json, re, sys
info = json.loads(open(sys.argv[1], encoding='utf-8').read())
old, new, fn = info['old'].lower(), info['sha'].lower(), info['filename']
assert re.fullmatch(r'[0-9a-f]{64}', old), f"Bad old sha: {old}"
assert re.fullmatch(r'[0-9a-f]{64}', new), f"Unfilled/bad new sha: {new}"
print(old, new, fn)
PY
)

if [[ "$OLD_SHA" != "$EXPECTED_OLD_SHA" ]]; then
  echo "Unexpected prior SHA in release.json: $OLD_SHA (expected $EXPECTED_OLD_SHA)" >&2
  exit 1
fi

STATUS=$(curl -sf "$STATUS_URL")
echo "PRE_CHECK_STATUS=$STATUS"
python3 - "$STATUS" <<'PY'
import json, sys
s = json.loads(sys.argv[1])
assert s.get('online') is True and s.get('ready') is True, s
assert s.get('players', 99) == 0, f"Players online: {s}"
print("PLAYERS_ZERO_OK")
PY

echo "$NEW_SHA  $RDIR/$FILENAME" | sha256sum -c -
echo "$OLD_SHA  $MOD_JAR" | sha256sum -c -

BK="/opt/copimine-backups/rift-r78-${NEW_SHA:0:12}"
mkdir -p "$BK"
cp -a "$MOD_JAR" "$BK/prior.jar"
echo "$OLD_SHA  $BK/prior.jar" | sha256sum -c -
tar -cf "$BK/config.tar" -C "$SERVER_DIR" config
sha256sum "$BK/config.tar"

# Optional world backup only when sufficient free disk space is available (2x world + 1 GiB margin).
WORLD_KB=$(du -sk "$SERVER_DIR/CopiMine" 2>/dev/null | awk '{print $1}' || echo 0)
FREE_KB=$(df -Pk "$BK" | awk 'NR==2 {print $4}')
NEED_KB=$(( WORLD_KB * 2 + 1048576 ))
echo "BACKUP_SPACE free_kb=$FREE_KB world_kb=$WORLD_KB need_kb=$NEED_KB"
if [[ "$WORLD_KB" -gt 0 && "$FREE_KB" -ge "$NEED_KB" ]]; then
  tar -cf "$BK/world.tar" -C "$SERVER_DIR" CopiMine
  sha256sum "$BK/world.tar"
else
  echo "WARN: Skipping world.tar due to insufficient free space (free_kb=$FREE_KB < need_kb=$NEED_KB); prior.jar and config.tar are backed up." >&2
fi

STAGE_OUT=$(/opt/copimine-site/.venv/bin/python "$RDIR/publish.py" stage)
echo "STAGE_OUT=$STAGE_OUT"
DEPLOY_ID=$(python3 -c "import json,sys; print(json.loads(sys.argv[1])['deploy'])" "$STAGE_OUT")
chmod +x "$RDIR/apply_staged_mod.sh"

bash "$RDIR/apply_staged_mod.sh" "$DEPLOY_ID" --dry-run

DEPLOY_SINCE="$(date '+%Y-%m-%d %H:%M:%S')"
DEPLOY_OUT=$(bash "$RDIR/apply_staged_mod.sh" "$DEPLOY_ID")
echo "$DEPLOY_OUT"
BK_DIR=$(echo "$DEPLOY_OUT" | grep -oE 'backup=[^[:space:]]+' | tail -n1 | cut -d= -f2 || true)
[[ -n "$BK_DIR" && -d "$BK_DIR" ]] || { echo "ERROR: Could not determine apply_staged_mod backup dir from output!" >&2; exit 1; }
echo "DEPLOY_BACKUP_DIR=$BK_DIR"

rollback_and_fail() {
  local reason="$1"
  echo "ERROR: $reason — auto-rolling back via apply_staged_mod.sh --rollback $BK_DIR" >&2
  bash "$RDIR/apply_staged_mod.sh" --rollback "$BK_DIR" || true
  exit 1
}

echo "WAITING_FOR_FABRIC_READY (up to 120s)..."
READY_OK=0
ST=""
for i in $(seq 1 40); do
  sleep 3
  ST=$(curl -sf "$STATUS_URL" || true)
  if printf '%s' "$ST" | grep -F '"ready":true' >/dev/null; then
    echo "FABRIC_READY=$ST"
    READY_OK=1
    break
  fi
done
if [[ "$READY_OK" != "1" ]]; then
  rollback_and_fail "FABRIC_READY_TIMEOUT last_status=$ST"
fi

echo "CHECKING_SITE_BRIDGE_JOURNAL..."
BRIDGE_OK=0
for i in $(seq 1 5); do
  if journalctl -u "$SERVICE" --since "$DEPLOY_SINCE" --no-pager | grep -F 'COPIMINE_SITE_BRIDGE_READY port=25845' >/dev/null; then
    BRIDGE_OK=1
    break
  fi
  sleep 2
done
if [[ "$BRIDGE_OK" != "1" ]]; then
  rollback_and_fail "Missing COPIMINE_SITE_BRIDGE_READY port=25845 in journalctl since $DEPLOY_SINCE"
fi
echo "SITE_BRIDGE_JOURNAL_OK"

echo "CHECKING_ELECTIONS_BRIDGE_AND_FUNDS..."
CIVIC_OK=0
ELEC_OUT=""
for i in $(seq 1 8); do
  ELEC_OUT=$(curl -sf "$ELECTIONS_URL" || true)
  if python3 - "$ELEC_OUT" <<'PY'
import json, sys
try:
    d = json.loads(sys.argv[1])
except Exception:
    raise SystemExit(1)
funds = d.get("funds")
ok = (
    d.get("bridgeMode") == "civic_v2"
    and isinstance(funds, dict)
    and funds.get("connected") is True
)
raise SystemExit(0 if ok else 1)
PY
  then
    CIVIC_OK=1
    break
  fi
  sleep 2
done
if [[ "$CIVIC_OK" != "1" ]]; then
  rollback_and_fail "Expected bridgeMode=civic_v2 and funds.connected=true on $ELECTIONS_URL, got: $ELEC_OUT"
fi
echo "CIVIC_V2_AND_FUNDS_OK"

if ! echo "$NEW_SHA  $MOD_JAR" | sha256sum -c -; then
  rollback_and_fail "Installed SHA-256 mismatch on $MOD_JAR"
fi

/opt/copimine-site/.venv/bin/python "$RDIR/publish.py" activate
chown copimine-site:copimine /var/lib/copimine-site/launcher/releases/mod/*R78* /var/lib/copimine-site/launcher/releases/mod/*r78* 2>/dev/null || true
systemctl is-active "$SERVICE"
rm -rf "$RDIR"
echo "R78_DEPLOY_COMPLETE"
