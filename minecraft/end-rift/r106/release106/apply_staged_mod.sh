#!/usr/bin/env bash
# CopiMine Safe Atomic Mod Deployer v2.0 (for server-rpgrp)
# Matches mods STRICTLY by internal fabric.mod.json "id" (NO wildcards — never touches PhotoMaps or Defense Observe!).
#
# Usage:
#   sudo bash apply_staged_mod.sh <deploy_id> [--dry-run] [--mods-dir DIR] [--staging-dir DIR] [--service NAME]
#   sudo bash apply_staged_mod.sh --rollback <backup_dir> [--dry-run] [--mods-dir DIR] [--service NAME]
set -euo pipefail

STAGING_DIR="/var/lib/copimine-site/launcher/deploy-staging"
MODS_DIR="/var/lib/copimine-fabric-test/server/mods"
SERVICE="copimine-fabric-test.service"
BACKUP_ROOT="/opt/copimine-backups/mod-deploys"
DRY_RUN=0
MODE="deploy"
TARGET_ARG=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --rollback)
      MODE="rollback"
      TARGET_ARG="${2:?Provide backup dir after --rollback}"
      shift 2
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    --mods-dir)
      MODS_DIR="${2:?Provide path after --mods-dir}"
      shift 2
      ;;
    --staging-dir)
      STAGING_DIR="${2:?Provide path after --staging-dir}"
      shift 2
      ;;
    --service)
      SERVICE="${2:?Provide unit name after --service}"
      shift 2
      ;;
    --help|-h)
      sed -n '2,8p' "$0"
      exit 0
      ;;
    *)
      if [[ -z "$TARGET_ARG" ]]; then
        TARGET_ARG="$1"
        shift
      else
        echo "Unknown argument: $1" >&2
        exit 1
      fi
      ;;
  esac
done

[[ -n "$TARGET_ARG" ]] || { echo "Usage: apply_staged_mod.sh <deploy_id> [--dry-run]" >&2; exit 1; }
[[ -d "$MODS_DIR" ]] || { echo "Mods dir not found: $MODS_DIR" >&2; exit 1; }

# Detect owner:group from MODS_DIR so installed JARs match the game server user (e.g. copimine-fabric-test:copimine-fabric-test)
OWNER_GROUP="$(stat -c '%U:%G' "$MODS_DIR")"

if [[ "$MODE" == "rollback" ]]; then
  BK="$TARGET_ARG"
  [[ -d "$BK" ]] || { echo "Backup dir not found: $BK" >&2; exit 1; }
  MANIFEST="$BK/backup-manifest.json"
  [[ -f "$MANIFEST" ]] || { echo "Missing backup-manifest.json in $BK" >&2; exit 1; }

  python3 - "$MODS_DIR" "$BK" "$MANIFEST" "$DRY_RUN" <<'PY'
import json, shutil, sys, zipfile
from pathlib import Path

mods_dir = Path(sys.argv[1])
bk_dir = Path(sys.argv[2])
manifest = json.loads(Path(sys.argv[3]).read_text(encoding="utf-8"))
dry_run = sys.argv[4] == "1"

expected_id = manifest["expectedModId"]
PROTECTED = {
    "voicechat", "copimine_photomaps", "copimine_defense_observe", "bluemap", "luckperms",
    "grimac", "lithium", "ferritecore", "krypton", "antixray",
    "alternate-current", "servercore", "spark",
}
if expected_id in PROTECTED:
    raise SystemExit(f"REFUSED: protected mod id {expected_id}")

def mod_id(jar: Path):
    try:
        with zipfile.ZipFile(jar) as z:
            return json.loads(z.read("fabric.mod.json").decode("utf-8")).get("id")
    except Exception:
        return None

to_remove = [p for p in sorted(mods_dir.glob("*.jar")) if mod_id(p) == expected_id]
to_restore = [bk_dir / entry["filename"] for entry in manifest.get("files", [])]
for rf in to_restore:
    if not rf.is_file():
        raise SystemExit(f"Backup JAR missing: {rf}")

print(json.dumps({
    "mode": "rollback",
    "dryRun": dry_run,
    "expectedModId": expected_id,
    "remove": [p.name for p in to_remove],
    "restore": [p.name for p in to_restore],
}, ensure_ascii=False, indent=2))

if not dry_run:
    for p in to_remove:
        p.unlink()
    for rf in to_restore:
        shutil.copy2(rf, mods_dir / rf.name)
PY

  if [[ "$DRY_RUN" == "1" ]]; then
    echo "ROLLBACK_DRY_RUN_OK"
    exit 0
  fi

  for f in $(python3 -c 'import json,sys; print("\n".join(x["filename"] for x in json.load(open(sys.argv[1]))["files"]))' "$MANIFEST"); do
    chown "$OWNER_GROUP" "$MODS_DIR/$f" 2>/dev/null || true
    chmod 0644 "$MODS_DIR/$f"
  done

  if [[ "$SERVICE" != "none" ]]; then
    systemctl restart "$SERVICE"
    sleep 4
    systemctl is-active "$SERVICE"
  fi
  echo "ROLLBACK_OK backup=$BK"
  exit 0
fi

# ===== DEPLOY MODE =====
DEPLOY_ID="$TARGET_ARG"
META="$STAGING_DIR/${DEPLOY_ID}.json"
[[ -f "$META" ]] || { echo "Staged manifest not found: $META" >&2; exit 1; }

PLAN_JSON="$(python3 - "$META" "$MODS_DIR" <<'PY'
import hashlib, json, sys, zipfile
from pathlib import Path

meta = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
mods_dir = Path(sys.argv[2])

kind = str(meta.get("kind") or "").strip().lower()
src = Path(str(meta.get("sourcePath") or ""))
expected_sha = str(meta.get("sha256") or "").strip().lower()
incoming_name = str(meta.get("filename") or src.name).strip()

MOD_MAP = {
    "mod": ("copimine_rift", "CopiMine.jar"),
    "voicechat": ("voicechat", incoming_name),
}
if kind not in MOD_MAP:
    raise SystemExit(f"Unsupported kind for server deploy: {kind}")

expected_id, dest_name = MOD_MAP[kind]

PROTECTED = {
    "voicechat", "copimine_photomaps", "copimine_defense_observe", "bluemap", "luckperms",
    "grimac", "lithium", "ferritecore", "krypton", "antixray",
    "alternate-current", "servercore", "spark",
}
if expected_id in PROTECTED:
    raise SystemExit(f"REFUSED: target id is protected: {expected_id}")

if not src.is_file():
    raise SystemExit(f"Source JAR missing: {src}")

h = hashlib.sha256()
with src.open("rb") as f:
    for chunk in iter(lambda: f.read(1024 * 1024), b""):
        h.update(chunk)
actual_sha = h.hexdigest().lower()
if not expected_sha or actual_sha != expected_sha:
    raise SystemExit(f"SHA-256 mismatch! expected={expected_sha} actual={actual_sha}")

def read_meta(jar: Path):
    try:
        with zipfile.ZipFile(jar) as z:
            bad = z.testzip()
            if bad is not None:
                return {"error": f"corrupt zip member {bad}"}
            fm = json.loads(z.read("fabric.mod.json").decode("utf-8"))
            return {"id": fm.get("id"), "version": fm.get("version"), "name": fm.get("name")}
    except Exception as e:
        return {"error": str(e)}

in_fm = read_meta(src)
if in_fm.get("error"):
    raise SystemExit(f"Incoming JAR invalid: {in_fm['error']}")
if in_fm.get("id") != expected_id:
    raise SystemExit(f"Incoming JAR fabric.mod.json id mismatch! expected={expected_id} actual={in_fm.get('id')}")

matched = []
skipped = []
for p in sorted(mods_dir.glob("*.jar")):
    try:
        with zipfile.ZipFile(p) as z:
            fm = json.loads(z.read("fabric.mod.json").decode("utf-8"))
            mid = fm.get("id")
            mver = fm.get("version")
    except Exception:
        mid, mver = None, None
    if mid == expected_id:
        matched.append({"filename": p.name, "id": mid, "version": mver})
    elif mid in ("voicechat", "copimine_photomaps", "copimine_defense_observe") or "copimine" in p.name.lower() or "voicechat" in p.name.lower():
        skipped.append({"filename": p.name, "id": mid, "version": mver})

print(json.dumps({
    "kind": kind,
    "expectedModId": expected_id,
    "incomingVersion": in_fm.get("version"),
    "sourcePath": str(src),
    "destFilename": dest_name,
    "sha256": actual_sha,
    "replaceJars": matched,
    "untouchedProtectedJars": skipped,
}, ensure_ascii=False))
PY
)"

python3 - "$PLAN_JSON" <<'PY'
import json,sys
plan=json.loads(sys.argv[1])
assert plan['expectedModId']=='copimine_rift' and plan['destFilename']=='CopiMine.jar'
assert [x['filename'] for x in plan['replaceJars']]==['CopiMine.jar']
assert plan['sha256']==json.load(open('release.json'))['sha']
PY

if [[ "$DRY_RUN" == "1" ]]; then
  echo "DEPLOY_DRY_RUN_OK (no files touched, service not restarted)"
  exit 0
fi

read -r KIND EXPECTED_ID SRC_PATH DEST_NAME ACTUAL_SHA < <(python3 -c '
import json, sys
d = json.loads(sys.argv[1])
print(d["kind"], d["expectedModId"], d["sourcePath"], d["destFilename"], d["sha256"])
' "$PLAN_JSON")

TS="$(date +%Y%m%d-%H%M%S)"
BK_DIR="$BACKUP_ROOT/${KIND}-${TS}-${DEPLOY_ID}"
mkdir -p "$BK_DIR"

# Backup ONLY the exact JAR(s) matching expectedModId + save backup-manifest.json
python3 - "$MODS_DIR" "$BK_DIR" "$PLAN_JSON" <<'PY'
import hashlib, json, shutil, sys
from pathlib import Path

mods_dir = Path(sys.argv[1])
bk_dir = Path(sys.argv[2])
plan = json.loads(sys.argv[3])

backed = []
for entry in plan["replaceJars"]:
    src = mods_dir / entry["filename"]
    if src.is_file():
        dst = bk_dir / src.name
        shutil.copy2(src, dst)
        sha = hashlib.sha256(dst.read_bytes()).hexdigest()
        backed.append({"filename": src.name, "id": entry["id"], "version": entry["version"], "sha256": sha})

(bk_dir / "backup-manifest.json").write_text(
    json.dumps({"kind": plan["kind"], "expectedModId": plan["expectedModId"], "files": backed}, ensure_ascii=False, indent=2),
    encoding="utf-8",
)
PY

echo "Removing old ${EXPECTED_ID} JAR(s) and installing ${DEST_NAME} (owner=${OWNER_GROUP})..."
TMP_DEST="$MODS_DIR/.${DEST_NAME}.tmp.$$"
install -o "${OWNER_GROUP%%:*}" -g "${OWNER_GROUP#*:}" -m 0644 "$SRC_PATH" "$TMP_DEST" 2>/dev/null || install -m 0644 "$SRC_PATH" "$TMP_DEST"

# Replace the one verified target by atomic rename.
echo "$ACTUAL_SHA  $TMP_DEST" | sha256sum -c -
echo "$(python3 -c 'import json;print(json.load(open("release.json"))["old"])')  $MODS_DIR/$DEST_NAME" | sha256sum -c -
python3 check.py idle
mv -f "$TMP_DEST" "$MODS_DIR/$DEST_NAME"
chown "$OWNER_GROUP" "$MODS_DIR/$DEST_NAME" 2>/dev/null || true
chmod 0644 "$MODS_DIR/$DEST_NAME"

if [[ "$SERVICE" != "none" ]]; then
  systemctl restart "$SERVICE"
  echo "Waiting for $SERVICE on port 25565..."
  OK=0
  for i in $(seq 1 45); do
    if systemctl is-active --quiet "$SERVICE" && ss -ltn | grep -F ":25565 " >/dev/null; then
      OK=1
      break
    fi
    sleep 2
  done

  if [[ "$OK" != "1" ]]; then
    echo "ERROR: Server failed to start cleanly! Auto-rolling back from $BK_DIR..." >&2
    bash "$0" --rollback "$BK_DIR" --mods-dir "$MODS_DIR" --service "$SERVICE"
    exit 1
  fi
fi

echo "DEPLOY_OK backup=$BK_DIR modId=$EXPECTED_ID file=$DEST_NAME sha256=$ACTUAL_SHA"
