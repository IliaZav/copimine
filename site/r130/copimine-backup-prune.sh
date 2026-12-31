#!/usr/bin/env bash
set -euo pipefail

# CopiMine R130 Backup Rotation & Disk Hygiene Script
# Keeps disk healthy during +-20,000 world pregen while ALWAYS preserving:
#  - The 6 most recent r*-deploy-* release backups
#  - Any backup modified within the last 48 hours
#  - The 6 most recent entries inside /opt/copimine-backups/mod-deploys

ROOT="/opt/copimine-backups"
DRY_RUN=0
ARG1="${1:-}"
ARG1="${ARG1%$'\r'}"
if [[ "$ARG1" == "--dry-run" ]]; then
  DRY_RUN=1
fi

if [[ ! -d "$ROOT" ]]; then
  echo "BACKUP_ROOT_MISSING $ROOT"
  exit 0
fi

NOW_EPOCH=$(date +%s)
SAFE_AGE_SEC=$((48 * 3600))
OLD_EXP_AGE_SEC=$((14 * 86400))

reclaim_dir() {
  local target="$1"
  local reason="$2"
  # Strict path guard: must live directly inside $ROOT or $ROOT/mod-deploys
  if [[ "$target" != "$ROOT/"* ]] || [[ "$target" == "$ROOT" ]] || [[ "$target" == "$ROOT/mod-deploys" ]]; then
    return
  fi
  local sz
  sz=$(du -sh "$target" 2>/dev/null | awk '{print $1}')
  if [[ "$DRY_RUN" -eq 1 ]]; then
    echo "DRY_PRUNE [$reason] $sz $target"
  else
    rm -rf -- "$target"
    echo "PRUNED [$reason] $sz $target"
  fi
}

# 1. Keep latest 6 release deploy backups (r*-deploy-*)
mapfile -t REL_DIRS < <(find "$ROOT" -mindepth 1 -maxdepth 1 -type d -name 'r*-deploy-*' -printf '%T@ %p\n' | sort -rn | awk '{print $2}')
idx=0
for d in "${REL_DIRS[@]}"; do
  idx=$((idx + 1))
  if [[ "$idx" -le 6 ]]; then
    continue
  fi
  mt=$(stat -c %Y "$d" 2>/dev/null || echo "$NOW_EPOCH")
  if (( NOW_EPOCH - mt < SAFE_AGE_SEC )); then
    continue
  fi
  reclaim_dir "$d" "release_keep_6"
done

# 2. Keep latest 6 entries inside mod-deploys/
if [[ -d "$ROOT/mod-deploys" ]]; then
  mapfile -t MOD_DIRS < <(find "$ROOT/mod-deploys" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %p\n' | sort -rn | awk '{print $2}')
  idx=0
  for d in "${MOD_DIRS[@]}"; do
    idx=$((idx + 1))
    if [[ "$idx" -le 6 ]]; then
      continue
    fi
    mt=$(stat -c %Y "$d" 2>/dev/null || echo "$NOW_EPOCH")
    if (( NOW_EPOCH - mt < SAFE_AGE_SEC )); then
      continue
    fi
    reclaim_dir "$d" "mod_deploys_keep_6"
  done
fi

# 3. Prune legacy pre-release experiment snapshots older than 14 days
LEGACY_PATTERNS=(
  'boss-final-*'
  'rift-wave7-*'
  'rift-code-*'
  'end-rift-*'
  'guardian-*'
  'native-bridge-*'
  'context-bind-*'
  'copimine-endrift-*'
  'stage105.*'
  'stage109.*'
  'wrapped-r6-*'
)
for pat in "${LEGACY_PATTERNS[@]}"; do
  while IFS= read -r d; do
    [[ -z "$d" ]] && continue
    mt=$(stat -c %Y "$d" 2>/dev/null || echo "$NOW_EPOCH")
    if (( NOW_EPOCH - mt < OLD_EXP_AGE_SEC )); then
      continue
    fi
    reclaim_dir "$d" "legacy_exp_14d"
  done < <(find "$ROOT" -mindepth 1 -maxdepth 1 -type d -name "$pat")
done

echo "BACKUP_DIR_TOTAL=$(du -sh "$ROOT" 2>/dev/null | awk '{print $1}')"
