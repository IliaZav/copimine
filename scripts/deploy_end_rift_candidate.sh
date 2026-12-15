#!/usr/bin/env bash
# CopiMine End Rift V7 deploy: install two own plugins from a verified /tmp
# candidate, back up the live files first, restart, check the boot, roll back
# on failure. Run with sudo. No unrelated plugin, auth, firewall or world file
# is touched.
set -u

PLUGINS=/opt/copimine-game/minecraft/server/plugins
BACKUPS=/opt/copimine-game/backups
SERVICE=copimine-game
STAGE=/tmp/end-rift-deploy
TS=$(date -u +%Y%m%dT%H%M%SZ)
BACKUP_DIR="$BACKUPS/end-rift-v7-merge-$TS"

SRC_END="$STAGE/CopiMineEndEvent-26.3.jar"
SRC_DUN="$STAGE/CopiMineDungeon-26.3.jar"
EXPECT_END="$1"
EXPECT_DUN="$2"

fail() { echo "DEPLOY_FAILED: $*"; exit 1; }

[ -f "$SRC_END" ] || fail "missing $SRC_END"
[ -f "$SRC_DUN" ] || fail "missing $SRC_DUN"
ACT_END=$(sha256sum "$SRC_END" | cut -d' ' -f1)
ACT_DUN=$(sha256sum "$SRC_DUN" | cut -d' ' -f1)
echo "staged_end=$ACT_END"
echo "staged_dun=$ACT_DUN"
[ "$ACT_END" = "$EXPECT_END" ] || fail "end-event candidate hash mismatch"
[ "$ACT_DUN" = "$EXPECT_DUN" ] || fail "dungeon candidate hash mismatch"

mkdir -p "$BACKUP_DIR"
cp -a "$PLUGINS/CopiMineEndEvent.jar" "$BACKUP_DIR/" || fail "cannot back up end-event jar"
cp -a "$PLUGINS/CopiMineDungeon.jar" "$BACKUP_DIR/" || fail "cannot back up dungeon jar"
if [ -d "$PLUGINS/CopiMineEndEvent" ]; then cp -a "$PLUGINS/CopiMineEndEvent" "$BACKUP_DIR/"; fi
if [ -d "$PLUGINS/CopiMineDungeon" ]; then cp -a "$PLUGINS/CopiMineDungeon" "$BACKUP_DIR/"; fi
OLD_END=$(sha256sum "$BACKUP_DIR/CopiMineEndEvent.jar" | cut -d' ' -f1)
OLD_DUN=$(sha256sum "$BACKUP_DIR/CopiMineDungeon.jar" | cut -d' ' -f1)
echo "backup_dir=$BACKUP_DIR"
echo "previous_end=$OLD_END"
echo "previous_dun=$OLD_DUN"

install_jar() {
    local src="$1" dst="$2"
    install -o copimine-game -g copimine -m 640 "$src" "$dst" || return 1
}

install_jar "$SRC_END" "$PLUGINS/CopiMineEndEvent.jar" || fail "install end-event failed"
install_jar "$SRC_DUN" "$PLUGINS/CopiMineDungeon.jar" || fail "install dungeon failed"
LIVE_END=$(sha256sum "$PLUGINS/CopiMineEndEvent.jar" | cut -d' ' -f1)
LIVE_DUN=$(sha256sum "$PLUGINS/CopiMineDungeon.jar" | cut -d' ' -f1)
echo "installed_end=$LIVE_END"
echo "installed_dun=$LIVE_DUN"
[ "$LIVE_END" = "$EXPECT_END" ] || fail "installed end-event hash mismatch"
[ "$LIVE_DUN" = "$EXPECT_DUN" ] || fail "installed dungeon hash mismatch"

systemctl restart "$SERVICE"
# The health window must start AFTER the new boot begins. Setting the epoch
# before `systemctl restart` let old-process shutdown logs (an RCON async
# error from the previous MainPID during teardown, observed 2026-12-15) count
# as post-boot failures and forced a false rollback even though the new boot
# was clean. Restarting is synchronous for Type=simple: when it returns, the
# old process is gone and the new one is forked, so the epoch below covers
# exactly the new boot.
START_EPOCH=$(date +%s)

boot_ok() {
    local waited=0
    while [ "$waited" -lt 180 ]; do
        if journalctl -u "$SERVICE" --since "@$START_EPOCH" --no-pager 2>/dev/null \
            | grep -qE "Done \([0-9.]+s\)!"; then
            return 0
        fi
        sleep 5
        waited=$((waited + 5))
    done
    return 1
}

rollback() {
    echo "ROLLBACK: restoring $OLD_END / $OLD_DUN"
    install_jar "$BACKUP_DIR/CopiMineEndEvent.jar" "$PLUGINS/CopiMineEndEvent.jar" || echo "rollback end-event install failed"
    install_jar "$BACKUP_DIR/CopiMineDungeon.jar" "$PLUGINS/CopiMineDungeon.jar" || echo "rollback dungeon install failed"
    systemctl restart "$SERVICE"
    sleep 20
    echo "rollback_active=$(systemctl is-active "$SERVICE")"
    sha256sum "$PLUGINS/CopiMineEndEvent.jar" "$PLUGINS/CopiMineDungeon.jar" || true
}

if ! boot_ok; then
    echo "boot_marker_missing_after=180s"
    journalctl -u "$SERVICE" --since "@$START_EPOCH" --no-pager 2>/dev/null | tail -40
    rollback
    fail "new boot did not reach Done within 180s"
fi

sleep 5
ACTIVE=$(systemctl is-active "$SERVICE")
SEV_COUNT=$(journalctl -u "$SERVICE" --since "@$START_EPOCH" --no-pager 2>/dev/null | grep -cE "SEVERE|ERROR")
DONE_LINE=$(journalctl -u "$SERVICE" --since "@$START_EPOCH" --no-pager 2>/dev/null | grep -E "Done \([0-9.]+s\)!" | tail -1)
PLUGIN_LINES=$(journalctl -u "$SERVICE" --since "@$START_EPOCH" --no-pager 2>/dev/null | grep -E "Enabling CopiMineEndEvent|Enabling CopiMineDungeon" | tail -2)
echo "service_active=$ACTIVE"
echo "severe_or_error_count=$SEV_COUNT"
echo "done_line=$DONE_LINE"
echo "$PLUGIN_LINES"

if [ "$ACTIVE" != "active" ] || [ "$SEV_COUNT" -ne 0 ]; then
    echo "post_boot_unhealthy active=$ACTIVE severe=$SEV_COUNT"
    rollback
    fail "post-boot health check failed"
fi

echo "DEPLOY_OK backup=$BACKUP_DIR installed_end=$LIVE_END installed_dun=$LIVE_DUN"
