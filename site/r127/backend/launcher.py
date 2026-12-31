"""CopiMine Launcher API: 2-click Device Flow, Release Manifest/Files, Bans, Telemetry & Admin Release Manager.

All opaque secrets (device_code, access_token, refresh_token) are stored ONLY as SHA-256 hashes.
"""
from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import shutil
import time
import uuid
import zipfile
from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse, JSONResponse

from .security import current_user, digest, fail, throttle
from .launcher_security import normalize_report, serialize_report, report_event_id

router = APIRouter(prefix="/api/v1/launcher")
admin_router = APIRouter(prefix="/api/v6/admin/launcher")

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  # omits ambiguous 0/O/1/I
USER_CODE_RE = re.compile(r"^[A-Z2-9]{4}-[A-Z2-9]{4}$")
DEVICE_TTL_S = 600
POLL_INTERVAL_S = 3
ACCESS_TTL_S = 3600 * 6
REFRESH_TTL_S = 86400 * 30

DISCORD_INVITE = "https://discord.gg/Z3yB5QGsQ"
DISCORD_GUILD = "1499360677725343744"
DISCORD_ICON = "https://cdn.discordapp.com/icons/1499360677725343744/9ac8de39020aa75d5005f6fb0f3861b0.webp?size=1024"

VALID_KINDS = ("launcher", "mod", "voicechat")
ALLOWED_EXTS = {
    "launcher": {".exe", ".zip"},
    "mod": {".jar", ".zip"},
    "voicechat": {".jar"},
}
VALID_EVENTS = {
    "heartbeat",
    "launch_start",
    "launch_blocked",
    "launch_exit",
    "anticheat_violation",
    "update_applied",
}
SAFE_FILENAME_RE = re.compile(r"^[A-Za-z0-9._+-]{1,160}$")
VERSION_RE = re.compile(r"^[A-Za-z0-9._+-]{1,48}$")
MC_VERSION_RE = re.compile(r"^[0-9]{1,4}(?:\.[0-9]{1,4}){1,3}$")
LOADER_VERSION_RE = re.compile(r"^[0-9A-Za-z._+-]{1,32}$")
MAX_UPLOAD_BYTES = 150 * 1024 * 1024


def _releases_root() -> Path:
    return Path(os.environ.get("COPIMINE_LAUNCHER_RELEASES_DIR", "/var/lib/copimine-site/launcher/releases"))


SCHEMA_SQL = (
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_oauth_tickets (
        ticket_hash TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        code_challenge TEXT NOT NULL,
        state TEXT NOT NULL,
        device_name TEXT NOT NULL DEFAULT '',
        os_name TEXT NOT NULL DEFAULT '',
        created_s BIGINT NOT NULL DEFAULT 0,
        expires_s BIGINT NOT NULL DEFAULT 0,
        consumed_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_device_codes (
        device_hash TEXT PRIMARY KEY,
        user_code TEXT NOT NULL UNIQUE,
        status TEXT NOT NULL DEFAULT 'pending',
        user_id TEXT NOT NULL DEFAULT '',
        device_name TEXT NOT NULL DEFAULT '',
        os_name TEXT NOT NULL DEFAULT '',
        client_ip_mask TEXT NOT NULL DEFAULT '',
        created_s BIGINT NOT NULL DEFAULT 0,
        expires_s BIGINT NOT NULL DEFAULT 0,
        last_poll_s BIGINT NOT NULL DEFAULT 0,
        consumed_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_sessions (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        device_name TEXT NOT NULL DEFAULT '',
        os_name TEXT NOT NULL DEFAULT '',
        access_hash TEXT NOT NULL UNIQUE,
        refresh_hash TEXT NOT NULL UNIQUE,
        access_expires_s BIGINT NOT NULL DEFAULT 0,
        refresh_expires_s BIGINT NOT NULL DEFAULT 0,
        created_s BIGINT NOT NULL DEFAULT 0,
        last_used_s BIGINT NOT NULL DEFAULT 0,
        revoked_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_sessions_user ON cm_launcher_sessions(user_id, revoked_s)",
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_releases (
        id TEXT PRIMARY KEY,
        kind TEXT NOT NULL,
        version TEXT NOT NULL,
        mc_version TEXT NOT NULL DEFAULT '26.4',
        loader_version TEXT NOT NULL DEFAULT '0.20.1',
        filename TEXT NOT NULL,
        storage_path TEXT NOT NULL,
        sha256 TEXT NOT NULL,
        size_bytes BIGINT NOT NULL DEFAULT 0,
        changelog TEXT NOT NULL DEFAULT '',
        is_active INTEGER NOT NULL DEFAULT 0,
        uploaded_by TEXT NOT NULL DEFAULT '',
        created_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_releases_kind ON cm_launcher_releases(kind, is_active, created_s DESC)",
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_events (
        id TEXT PRIMARY KEY,
        event_type TEXT NOT NULL,
        user_id TEXT NOT NULL DEFAULT '',
        session_id TEXT NOT NULL DEFAULT '',
        mc_uuid TEXT NOT NULL DEFAULT '',
        mc_name TEXT NOT NULL DEFAULT '',
        launcher_version TEXT NOT NULL DEFAULT '',
        mod_version TEXT NOT NULL DEFAULT '',
        voicechat_version TEXT NOT NULL DEFAULT '',
        os_info TEXT NOT NULL DEFAULT '',
        details_json TEXT NOT NULL DEFAULT '{}',
        ip_mask TEXT NOT NULL DEFAULT '',
        created_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_events_created ON cm_launcher_events(created_s DESC)",
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_events_type ON cm_launcher_events(event_type, created_s DESC)",
    """
    CREATE TABLE IF NOT EXISTS cm_launcher_bans (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL DEFAULT '',
        mc_uuid TEXT NOT NULL DEFAULT '',
        mc_name TEXT NOT NULL DEFAULT '',
        source TEXT NOT NULL DEFAULT 'anticheat',
        reason TEXT NOT NULL DEFAULT '',
        actor TEXT NOT NULL DEFAULT 'system',
        active INTEGER NOT NULL DEFAULT 1,
        created_s BIGINT NOT NULL DEFAULT 0,
        expires_s BIGINT NOT NULL DEFAULT 0
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_bans_user ON cm_launcher_bans(user_id, active)",
    "CREATE INDEX IF NOT EXISTS idx_cm_launcher_bans_mc ON cm_launcher_bans(mc_uuid, active)",
)


def _sha256_file(path: Path) -> tuple[str, int]:
    h = hashlib.sha256()
    size = 0
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(1024 * 1024)
            if not chunk:
                break
            h.update(chunk)
            size += len(chunk)
    return h.hexdigest(), size


def _ensure_mod_zip(release_row: dict, voicechat_row: dict | None = None) -> dict | None:
    """Create/return a cached Fabric modpack ZIP in writable releases/mod/ (includes active voicechat JAR)."""
    try:
        src = Path(release_row["storage_path"])
        if not src.is_file():
            return None
        vc_src = None
        vc_sha = ""
        if voicechat_row and voicechat_row.get("storage_path") and voicechat_row.get("filename"):
            cand = Path(voicechat_row["storage_path"])
            if cand.is_file():
                vc_src = cand
                vc_sha = str(voicechat_row.get("sha256") or "")
        root = _releases_root() / "mod"
        root.mkdir(parents=True, exist_ok=True)
        mc_ver = str(release_row.get("mc_version") or "26.4")
        ver = str(release_row.get("version") or "0.15.2")
        sha = str(release_row["sha256"])
        vc_tag = f"-vc{vc_sha[:8]}" if vc_src and vc_sha else ""
        zip_name = f"copimine-fabric-{ver}-mc{mc_ver}-{sha[:12]}{vc_tag}.zip"
        zip_path = root / zip_name
        if not zip_path.is_file():
            tmp_path = root / f".{zip_name}.{uuid.uuid4().hex[:8]}.tmp"
            mods_note = (
                f"Содержимое: {release_row['filename']} и {voicechat_row['filename']}\n"
                if vc_src else
                f"Содержимое: {release_row['filename']}\n"
            )
            readme = (
                f"CopiMine Fabric {ver} (Minecraft {mc_ver}, Fabric Loader {release_row.get('loader_version') or '0.20.1'})\n"
                f"{mods_note}"
                "Скопируйте JAR-файлы из папки mods/ в папку mods/ вашего профиля Fabric.\n"
            )
            with zipfile.ZipFile(tmp_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
                zi_readme = zipfile.ZipInfo("README.txt", date_time=(1980, 1, 1, 0, 0, 0))
                zf.writestr(zi_readme, readme.encode("utf-8"))
                zi_mod = zipfile.ZipInfo(f"mods/{release_row['filename']}", date_time=(1980, 1, 1, 0, 0, 0))
                zf.writestr(zi_mod, src.read_bytes())
                if vc_src is not None:
                    zi_vc = zipfile.ZipInfo(f"mods/{voicechat_row['filename']}", date_time=(1980, 1, 1, 0, 0, 0))
                    zf.writestr(zi_vc, vc_src.read_bytes())
            os.chmod(tmp_path, 0o644)
            tmp_path.replace(zip_path)
        zip_sha, zip_size = _sha256_file(zip_path)
        return {"file": zip_name, "path": zip_path, "sha256": zip_sha, "bytes": zip_size}
    except OSError:
        return None


def _seed_initial_releases(database) -> None:
    root = _releases_root()
    try:
        for sub in (*VALID_KINDS, ".tmp"):
            (root / sub).mkdir(parents=True, exist_ok=True)
    except OSError:
        return
    now_s = int(time.time())
    with database.transaction() as db:
        has_mod = db.execute("SELECT id FROM cm_launcher_releases WHERE kind='mod' LIMIT 1").fetchone()
        if not has_mod:
            mod_dir = root / "mod"
            mod_jar = mod_dir / "CopiMine-0.15.2+26.4.jar"
            downloads_dir = Path("/opt/copimine-site/frontend/assets/downloads")
            if not mod_jar.is_file():
                zip_src = downloads_dir / "copimine-fabric-0.15.2-mc26.4-539acc3dabd4.zip"
                if zip_src.is_file():
                    try:
                        with zipfile.ZipFile(zip_src) as zf:
                            mod_jar.write_bytes(zf.read("mods/CopiMine-0.15.2+26.4.jar"))
                    except (OSError, KeyError, zipfile.BadZipFile):
                        pass
            if mod_jar.is_file():
                sha, sz = _sha256_file(mod_jar)
                db.execute(
                    "INSERT INTO cm_launcher_releases(id,kind,version,mc_version,loader_version,filename,storage_path,sha256,size_bytes,changelog,is_active,uploaded_by,created_s) "
                    "VALUES(%s,'mod','0.15.2','26.4','0.20.1',%s,%s,%s,%s,%s,1,'system',%s)",
                    (uuid.uuid4().hex, mod_jar.name, str(mod_jar), sha, sz, "CopiMine 0.15.2 для Minecraft 26.4 (Fabric)", now_s),
                )
        has_vc = db.execute("SELECT id FROM cm_launcher_releases WHERE kind='voicechat' LIMIT 1").fetchone()
        if not has_vc:
            vc_dir = root / "voicechat"
            vc_jar = vc_dir / "voicechat-fabric-2.6.28+26.4.jar"
            if not vc_jar.is_file():
                cands = sorted(vc_dir.glob("voicechat-fabric-*.jar"))
                if cands:
                    vc_jar = cands[0]
            if vc_jar.is_file():
                sha, sz = _sha256_file(vc_jar)
                ver = "2.6.28"
                m = re.search(r"voicechat-fabric-([0-9.]+)", vc_jar.name)
                if m:
                    ver = m.group(1)
                db.execute(
                    "INSERT INTO cm_launcher_releases(id,kind,version,mc_version,loader_version,filename,storage_path,sha256,size_bytes,changelog,is_active,uploaded_by,created_s) "
                    "VALUES(%s,'voicechat',%s,'26.4','0.20.1',%s,%s,%s,%s,%s,1,'system',%s)",
                    (uuid.uuid4().hex, ver, vc_jar.name, str(vc_jar), sha, sz, "Simple Voice Chat для Minecraft 26.4 (Fabric)", now_s),
                )


def init_launcher(database) -> None:
    with database.transaction() as db:
        for stmt in SCHEMA_SQL:
            db.execute(stmt)
    if not database.sqlite:
        _seed_initial_releases(database)


def _mask_ip(ip: str) -> str:
    if not ip:
        return ""
    if ":" in ip:
        parts = ip.split(":")
        return ":".join(parts[:3]) + ":…"
    parts = ip.split(".")
    if len(parts) == 4:
        return f"{parts[0]}.{parts[1]}.*.*"
    return "hidden"


def _make_user_code() -> str:
    raw = "".join(secrets.choice(ALPHABET) for _ in range(8))
    return raw[:4] + "-" + raw[4:]


def _norm_user_code(raw: str) -> str:
    cleaned = re.sub(r"[^A-Za-z2-9]", "", str(raw or "").upper())
    if len(cleaned) != 8:
        fail(400, "invalid_code", "Код привязки должен содержать 8 символов (формат XXXX-XXXX).")
    code = cleaned[:4] + "-" + cleaned[4:]
    if not USER_CODE_RE.fullmatch(code):
        fail(400, "invalid_code", "Неверный формат кода привязки.")
    return code


from .owner_policy_107 import protected_site_row, protected_game_target, site_principal

def _collect_user_bans(db, user_row, now_s: int | None = None) -> list[dict]:
    """Reconcile authoritative PostgreSQL-only ban records for a user."""
    now_s = int(time.time()) if now_s is None else now_s
    uid = str(user_row["id"] or "")
    mc_uuid = str(user_row["minecraft_uuid"] or "")
    mc_name = str(user_row["minecraft_name"] or "")
    uname = str(user_row["name"] or "")
    if protected_site_row(user_row):
        return []
    bans: list[dict] = []

    blocked_until = int(user_row["blocked_until_s"] or 0)
    if not user_row["enabled"] or (blocked_until and blocked_until > now_s):
        bans.append({
            "id": f"site:{uid}",
            "source": "site",
            "reason": str(user_row["blocked_reason"] or "Аккаунт сайта заблокирован администрацией."),
            "actor": "administration",
            "active": True,
            "permanent": blocked_until == 0,
            "createdAt": int(user_row["updated_s"] or user_row["created_s"] or now_s) * 1000,
            "expiresAt": blocked_until * 1000 if blocked_until else 0,
        })

    clauses = ["user_id=%s"]
    params: list = [uid]
    if mc_uuid:
        clauses.append("(mc_uuid<>'' AND mc_uuid=%s)")
        params.append(mc_uuid)
    if mc_name:
        clauses.append("(mc_name<>'' AND LOWER(mc_name)=%s)")
        params.append(mc_name.lower())
    rows = db.execute(
        f"SELECT * FROM cm_launcher_bans WHERE {' OR '.join(clauses)} ORDER BY created_s DESC LIMIT 50",
        tuple(params),
    ).fetchall()
    for r in rows:
        exp = int(r["expires_s"] or 0)
        is_active = bool(r["active"]) and (exp == 0 or exp > now_s)
        bans.append({
            "id": r["id"],
            "source": r["source"] or "anticheat",
            "reason": r["reason"] or "Нарушение правил проекта.",
            "actor": r["actor"] or "system",
            "active": is_active,
            "permanent": exp == 0,
            "createdAt": int(r["created_s"] or 0) * 1000,
            "expiresAt": exp * 1000 if exp else 0,
        })

    targets = {t.lower() for t in (mc_name, mc_uuid, uname) if t}
    if targets:
        placeholders = ",".join(["%s"] * len(targets))
        audit_rows = db.execute(
            f"SELECT id, actor_name, action, target, reason, created_s FROM cm_site_audit "
            f"WHERE action IN ('game.ban','game.ban.ip','game.unban') AND LOWER(target) IN ({placeholders}) "
            f"ORDER BY created_s DESC LIMIT 20",
            tuple(targets),
        ).fetchall()
        latest_ban = None
        latest_unban_s = 0
        for ar in audit_rows:
            if ar["action"] == "game.unban" and int(ar["created_s"]) > latest_unban_s:
                latest_unban_s = int(ar["created_s"])
            elif ar["action"] in ("game.ban", "game.ban.ip") and latest_ban is None:
                latest_ban = ar
        if latest_ban and int(latest_ban["created_s"]) > latest_unban_s:
            already_game = any(b["source"] == "game" and b["active"] for b in bans)
            if not already_game:
                bans.append({
                    "id": f"audit:{latest_ban['id']}",
                    "source": "game",
                    "reason": latest_ban["reason"] or "Блокировка на игровом сервере.",
                    "actor": latest_ban["actor_name"] or "admin",
                    "active": True,
                    "permanent": True,
                    "createdAt": int(latest_ban["created_s"]) * 1000,
                    "expiresAt": 0,
                })

    if mc_uuid or mc_name:
        try:
            chk_rows = db.execute(
                "SELECT id, time, admin_name, action, active, details FROM cmv7_player_checks "
                "WHERE active=1 AND (player_uuid=%s OR LOWER(player_name)=%s) ORDER BY time DESC LIMIT 20",
                (mc_uuid, mc_name.lower()),
            ).fetchall()
        except Exception:
            chk_rows = []
        for cr in chk_rows:
            action_l = str(cr["action"] or "").lower()
            if "ban" in action_l:
                ts = int(cr["time"] or 0)
                ts_ms = ts if ts > 1_000_000_000_000 else ts * 1000
                bans.append({
                    "id": f"check:{cr['id']}",
                    "source": "game",
                    "reason": str(cr["details"] or cr["action"] or "Ограничение доступа"),
                    "actor": str(cr["admin_name"] or "admin"),
                    "active": True,
                    "permanent": True,
                    "createdAt": ts_ms,
                    "expiresAt": 0,
                })

    return bans


def _safe_profile(row, bans: list[dict] | None = None, pending=None) -> dict:
    now_s = int(time.time())
    mc_uuid = str(row["minecraft_uuid"] or "")
    mc_name = str(row["minecraft_name"] or "")
    blocked_until_s = int(row["blocked_until_s"] or 0)
    site_blocked = bool(not row["enabled"] or (blocked_until_s and blocked_until_s > now_s))
    active_bans = [b for b in (bans or []) if b.get("active")]
    is_blocked = site_blocked or bool(active_bans)
    blocked_reason = str(row["blocked_reason"] or "") if site_blocked else ""
    blocked_until_ms = blocked_until_s * 1000 if (site_blocked and blocked_until_s) else 0
    if not blocked_reason and active_bans:
        blocked_reason = str(active_bans[0].get("reason") or "")
        if not blocked_until_ms and active_bans[0].get("expiresAt"):
            blocked_until_ms = int(active_bans[0]["expiresAt"])
    return {
        "userId": row["id"],
        "login": row["name"],
        "displayName": row["display_name"],
        "role": row["role"],
        "linked": bool(mc_uuid),
        "mcUuid": mc_uuid or (pending["mc_uuid"] if pending else ""),
        "mcName": mc_name or (pending["mc_name"] if pending else ""),
        "pendingGameLink": bool(pending and not mc_uuid),
        "skinUrl": f"/api/v6/skin/{mc_uuid}/avatar" if mc_uuid else "",
        "skinHeadUrl": f"/api/v6/skin/{mc_uuid}/avatar" if mc_uuid else "/assets/px-20261222/head-player.png",
        "skinTextureUrl": f"/api/v6/skin/{mc_uuid}/texture" if mc_uuid else "",
        "blocked": is_blocked,
        "blockedReason": blocked_reason,
        "blockedUntil": blocked_until_ms,
    }


def _bearer(request: Request) -> str:
    auth = request.headers.get("authorization", "")
    if auth.lower().startswith("bearer "):
        return auth[7:].strip()
    return ""


def _auth_launcher_session(request: Request, db, now_s: int):
    token = _bearer(request)
    if not token:
        fail(401, "unauthorized", "Требуется Bearer accessToken.")
    sess = db.execute(
        "SELECT * FROM cm_launcher_sessions WHERE access_hash=%s AND revoked_s=0 AND access_expires_s>%s",
        (digest(token), now_s),
    ).fetchone()
    if not sess:
        fail(401, "token_invalid", "Токен лаунчера недействителен или истёк.")
    user = db.execute("SELECT * FROM cm_site_users WHERE id=%s", (sess["user_id"],)).fetchone()
    if not user:
        fail(401, "account_unavailable", "Аккаунт не найден.")
    db.execute("UPDATE cm_launcher_sessions SET last_used_s=%s WHERE id=%s", (now_s, sess["id"]))
    return sess, user


def _issue_launcher_session(db, user_id: str, device_name: str, os_name: str, now_s: int) -> dict:
    sid = uuid.uuid4().hex
    access_token = "cml_" + secrets.token_urlsafe(32)
    refresh_token = "cmr_" + secrets.token_urlsafe(32)
    db.execute(
        "INSERT INTO cm_launcher_sessions(id,user_id,device_name,os_name,access_hash,refresh_hash,access_expires_s,refresh_expires_s,created_s,last_used_s,revoked_s) "
        "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,0)",
        (sid, user_id, device_name[:64], os_name[:40], digest(access_token), digest(refresh_token),
         now_s + ACCESS_TTL_S, now_s + REFRESH_TTL_S, now_s, now_s),
    )
    return {
        "sessionId": sid,
        "tokenType": "Bearer",
        "accessToken": access_token,
        "refreshToken": refresh_token,
        "expiresIn": ACCESS_TTL_S,
        "refreshExpiresIn": REFRESH_TTL_S,
    }


def _release_public_dict(row) -> dict | None:
    if not row:
        return None
    kind = row["kind"]
    filename = row["filename"]
    public_origin = (os.getenv("COPIMINE_PUBLIC_URL") or "https://copimine.ru").rstrip("/")
    out = {
        "id": row["id"],
        "version": row["version"],
        "file": filename,
        "sha256": row["sha256"],
        "bytes": int(row["size_bytes"] or 0),
        "url": f"{public_origin}/api/v1/launcher/files/{kind}/{filename}",
        "changelog": row["changelog"] or "",
        "publishedAt": int(row["created_s"] or 0) * 1000,
    }
    if kind in ("mod", "voicechat"):
        out["mcVersion"] = row["mc_version"] or "26.4"
        out["loaderVersion"] = row["loader_version"] or "0.20.1"
    rk = row.keys() if hasattr(row, "keys") else ()
    bsz = int(row["block_size"] or 0) if "block_size" in rk else 0
    if bsz > 0 and "block_hashes_json" in rk:
        try:
            blks = json.loads(row["block_hashes_json"] or "[]")
            if isinstance(blks, list) and blks:
                out["blockSize"] = bsz
                out["blocks"] = blks
        except Exception:
            pass
    if "pack_version" in rk and row["pack_version"]:
        out["packVersion"] = row["pack_version"]
    if "java_min" in rk and row["java_min"]:
        out["javaMin"] = int(row["java_min"])
    if "min_launcher_version" in rk and row["min_launcher_version"]:
        out["minLauncherVersion"] = row["min_launcher_version"]
    if "meta_json" in rk and row["meta_json"] and row["meta_json"] != "{}":
        try:
            out["meta"] = json.loads(row["meta_json"])
        except Exception:
            pass
    try:
        from . import torrent
        torrent.enrich_manifest_release(dict(row), out)
    except Exception:
        pass
    return out


def _release_admin_dict(row) -> dict:
    return {
        "id": row["id"],
        "kind": row["kind"],
        "version": row["version"],
        "mcVersion": row["mc_version"] or "26.4",
        "loaderVersion": row["loader_version"] or "0.20.1",
        "file": row["filename"],
        "sha256": row["sha256"],
        "bytes": int(row["size_bytes"] or 0),
        "url": f"/api/v1/launcher/files/{row['kind']}/{row['filename']}",
        "changelog": row["changelog"] or "",
        "isActive": bool(row["is_active"]),
        "uploadedBy": row["uploaded_by"] or "",
        "createdAt": int(row["created_s"] or 0) * 1000,
    }


def get_active_releases(database) -> dict[str, dict | None]:
    result: dict[str, dict | None] = {"launcher": None, "mod": None, "voicechat": None}
    with database.transaction() as db:
        rows = db.execute(
            "SELECT * FROM cm_launcher_releases WHERE is_active=1 ORDER BY created_s DESC"
        ).fetchall()
        for r in rows:
            if r["kind"] in result and result[r["kind"]] is None:
                result[r["kind"]] = dict(r)
    return result


def rebuild_active_mod_zip(database) -> dict | None:
    """Eagerly rebuild copimine-mods.zip whenever active mod or voicechat changes."""
    active = get_active_releases(database)
    mod_row = active.get("mod")
    if not mod_row:
        return None
    return _ensure_mod_zip(mod_row, active.get("voicechat"))


def build_client_pack(database, frontend_dir: Path) -> dict | None:
    """Return active mod pack descriptor for /downloads/copimine-mods.*, preferring cm_launcher_releases."""
    active = get_active_releases(database)
    mod_row = active.get("mod")
    vc_row = active.get("voicechat")
    if mod_row:
        zinfo = _ensure_mod_zip(mod_row, vc_row)
        if zinfo and zinfo["path"].is_file():
            loader_ver = str(mod_row.get("loader_version") or "0.20.1")
            pack = {
                "schema": 1,
                "minecraft": str(mod_row.get("mc_version") or "26.4"),
                "loader": {"id": "fabric", "min": loader_ver, "verified": loader_ver},
                "javaMin": int((mod_row.get("java_min") if mod_row else 0) or 25),
                "packVersion": (mod_row.get("pack_version") if mod_row else "") or "",
                "minLauncherVersion": (mod_row.get("min_launcher_version") if mod_row else "") or "",
                "mod": {
                    "file": mod_row["filename"],
                    "sha256": mod_row["sha256"],
                    "bytes": int(mod_row["size_bytes"]),
                },
                "archive": {
                    "file": zinfo["file"],
                    "sha256": zinfo["sha256"],
                    "bytes": zinfo["bytes"],
                },
                "_local_zip_path": str(zinfo["path"]),
            }
            if vc_row and Path(str(vc_row.get("storage_path") or "")).is_file():
                pack["voicechat"] = {
                    "file": vc_row["filename"],
                    "sha256": vc_row["sha256"],
                    "bytes": int(vc_row["size_bytes"]),
                }
            return pack
    root = frontend_dir / "assets" / "downloads"
    manifest = root / "copimine-fabric-manifest.json"
    try:
        if not manifest.is_file() or manifest.is_symlink():
            return None
        data = json.loads(manifest.read_text(encoding="utf-8"))
        archive = root / data["archive"]["file"]
        if archive.is_symlink() or not archive.is_file() or archive.stat().st_size != data["archive"]["bytes"]:
            return None
        return data
    except (OSError, ValueError, KeyError, TypeError):
        return None


def record_game_ban(database, *, target_uuid: str = "", target_name: str = "", reason: str = "", actor: str = "admin", expires_s: int = 0) -> None:
    if protected_game_target(database, target_uuid):
        return
    now_s = int(time.time())
    uid = ""
    with database.transaction() as db:
        if target_uuid:
            u = db.execute("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s LIMIT 1", (target_uuid,)).fetchone()
            if u:
                uid = u["id"]
        elif target_name:
            u = db.execute("SELECT id FROM cm_site_users WHERE LOWER(minecraft_name)=%s LIMIT 1", (target_name.lower(),)).fetchone()
            if u:
                uid = u["id"]
        db.execute(
            "INSERT INTO cm_launcher_bans(id,user_id,mc_uuid,mc_name,source,reason,actor,active,created_s,expires_s) "
            "VALUES(%s,%s,%s,%s,'game',%s,%s,1,%s,%s)",
            (uuid.uuid4().hex, uid, target_uuid or "", target_name or "", reason or "Блокировка на сервере.", actor or "admin", now_s, int(expires_s or 0)),
        )


def clear_game_ban(database, *, target_uuid: str = "", target_name: str = "") -> None:
    clauses = []
    params: list = []
    if target_uuid:
        clauses.append("mc_uuid=%s")
        params.append(target_uuid)
    if target_name:
        clauses.append("LOWER(mc_name)=%s")
        params.append(target_name.lower())
    if not clauses:
        return
    with database.transaction() as db:
        db.execute(
            f"UPDATE cm_launcher_bans SET active=0 WHERE active=1 AND source='game' AND ({' OR '.join(clauses)})",
            tuple(params),
        )



OAUTH_TICKET_TTL_S = 180
OAUTH_STATE_RE = re.compile(r"^[A-Za-z0-9_-]{12,128}$")
OAUTH_CHALLENGE_RE = re.compile(r"^[A-Za-z0-9_-]{43,128}$")
OAUTH_VERIFIER_RE = re.compile(r"^[A-Za-z0-9._~-]{43,128}$")


def _b64url_sha256(verifier: str) -> str:
    return base64.urlsafe_b64encode(hashlib.sha256(verifier.encode("ascii")).digest()).rstrip(b"=").decode("ascii")


def _ensure_oauth_table(db) -> None:
    db.execute(
        """
        CREATE TABLE IF NOT EXISTS cm_launcher_oauth_tickets (
            ticket_hash TEXT PRIMARY KEY,
            user_id TEXT NOT NULL,
            code_challenge TEXT NOT NULL,
            state TEXT NOT NULL,
            device_name TEXT NOT NULL DEFAULT '',
            os_name TEXT NOT NULL DEFAULT '',
            created_s BIGINT NOT NULL DEFAULT 0,
            expires_s BIGINT NOT NULL DEFAULT 0,
            consumed_s BIGINT NOT NULL DEFAULT 0
        )
        """
    )


def _version_tuple(raw: str | None) -> tuple[int, ...]:
    parts = re.findall(r"\d+", str(raw or ""))
    return tuple(int(p) for p in parts[:4]) if parts else (0,)


def _activation_table(db):
    db.execute("""CREATE TABLE IF NOT EXISTS cm_launcher_download_intents(token_hash TEXT PRIMARY KEY,user_id TEXT NOT NULL,session_hash TEXT NOT NULL,created_s BIGINT NOT NULL,expires_s BIGINT NOT NULL,consumed_s BIGINT NOT NULL DEFAULT 0)""")


@router.post("/download-intent")
def download_intent(request:Request):
    user=current_user(request);database=request.app.state.database
    if not user["email_verified"]:fail(403,"email_unverified","Подтвердите почту перед автоматической привязкой лаунчера.")
    active=get_active_releases(database).get("launcher") or {}
    if _version_tuple(active.get("version")) < (2, 0, 19):fail(409,"activation_unavailable","Автоматическая привязка будет доступна после обновления лаунчера.")
    throttle(database,"launcher-download-intent:"+user["id"],5,600)
    token=secrets.token_hex(16);now=int(time.time())
    with database.transaction() as db:
        _activation_table(db);db.execute("DELETE FROM cm_launcher_download_intents WHERE expires_s<%s",(now,))
        db.execute("INSERT INTO cm_launcher_download_intents(token_hash,user_id,session_hash,created_s,expires_s) VALUES(%s,%s,%s,%s,%s)",(digest(token),user["id"],request.state.session["token_hash"],now,now+1800))
    return JSONResponse({"ok":True,"url":"/api/v1/launcher/download-activation/"+token,"filename":"CopimineSetup-activate-"+token+".exe"},headers={"Cache-Control":"no-store, private"})


@router.get("/download-activation/{token}")
def activated_download(token:str,request:Request):
    if not re.fullmatch(r"[0-9a-f]{32}",token):fail(404,"not_found","Ссылка недоступна.")
    user=current_user(request);now=int(time.time());database=request.app.state.database
    with database.transaction() as db:
        _activation_table(db)
        intent=db.execute("SELECT user_id,session_hash,expires_s,consumed_s FROM cm_launcher_download_intents WHERE token_hash=%s",(digest(token),)).fetchone()
        if not intent or intent["user_id"]!=user["id"] or not hmac.compare_digest(intent["session_hash"],request.state.session["token_hash"]) or intent["consumed_s"] or intent["expires_s"]<=now:fail(403,"activation_expired","Ссылка доступна только в исходном сеансе сайта.")
        row=db.execute("SELECT kind,filename,sha256,storage_path,version FROM cm_launcher_releases WHERE kind='launcher' AND is_active=1 ORDER BY created_s DESC LIMIT 1").fetchone()
    if not row or _version_tuple(row["version"]) < (2, 0, 19):fail(409,"activation_unavailable","Обновление лаунчера недоступно.")
    from .release_file_108 import resolve_release
    try:target,actual=resolve_release(_releases_root(),"launcher",row["filename"],row)
    except (OSError,ValueError,TypeError,KeyError):fail(404,"not_found","Файл релиза не найден.")
    return FileResponse(target,filename="CopimineSetup-activate-"+token+".exe",media_type="application/octet-stream",headers={"Cache-Control":"no-store, private","Referrer-Policy":"no-referrer","X-Content-Type-Options":"nosniff"})


@router.post("/oauth/authorize")
async def oauth_authorize(request: Request):
    """1-click passwordless/codeless launcher login using RFC 8252 loopback + PKCE S256."""
    user = current_user(request)
    database = request.app.state.database
    throttle(database, "lnch-oauth-auth:" + user["id"], 30, 600)
    try:
        data = await request.json()
    except Exception:
        fail(400, "invalid_json", "Ожидался JSON-объект.")
    try:
        port = int(data.get("port") or 0)
    except (TypeError, ValueError):
        port = 0
    if port < 1024 or port > 65535:
        fail(400, "invalid_port", "Некорректный локальный порт лаунчера.")
    state = str(data.get("state") or "").strip()
    cc = str(data.get("codeChallenge") or data.get("cc") or "").strip()
    if not OAUTH_STATE_RE.fullmatch(state):
        fail(400, "invalid_state", "Некорректный параметр state.")
    if not OAUTH_CHALLENGE_RE.fullmatch(cc):
        fail(400, "invalid_challenge", "Некорректный PKCE code_challenge.")
    device_name = str(data.get("deviceName") or "CopiMine Launcher").strip()[:64] or "CopiMine Launcher"
    os_name = str(data.get("osName") or "Windows").strip()[:40] or "Windows"

    ticket = "cmt_" + secrets.token_urlsafe(32)
    now_s = int(time.time())
    expires_s = now_s + OAUTH_TICKET_TTL_S

    with database.transaction() as db:
        activation=str(data.get("activation") or "")
        if activation:
            if not re.fullmatch(r"[0-9a-f]{32}",activation):fail(409,"activation_expired","Подтвердите вход в лаунчер вручную.")
            _activation_table(db)
            intent=db.execute("SELECT * FROM cm_launcher_download_intents WHERE token_hash=%s FOR UPDATE",(digest(activation),)).fetchone()
            if not intent or intent["user_id"]!=user["id"] or not hmac.compare_digest(intent["session_hash"],request.state.session["token_hash"]) or intent["consumed_s"] or intent["expires_s"]<=now_s:fail(409,"activation_expired","Исходный сеанс скачивания изменился. Подтвердите вход вручную.")
            db.execute("UPDATE cm_launcher_download_intents SET consumed_s=%s WHERE token_hash=%s",(now_s,digest(activation)))
        _ensure_oauth_table(db)
        db.execute("DELETE FROM cm_launcher_oauth_tickets WHERE expires_s < %s", (now_s - 3600,))
        db.execute(
            "INSERT INTO cm_launcher_oauth_tickets(ticket_hash,user_id,code_challenge,state,device_name,os_name,created_s,expires_s,consumed_s) "
            "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,0)",
            (digest(ticket), user["id"], cc, state, device_name, os_name, now_s, expires_s),
        )
    database.audit(user, "launcher.oauth_authorized", device_name, details={"os": os_name, "port": port})
    # Strictly loopback http://127.0.0.1:<port>/cb — impossible to redirect ticket to external hosts!
    redirect_url = f"http://127.0.0.1:{port}/cb?ticket={ticket}&state={state}"
    return {
        "ok": True,
        "redirectUrl": redirect_url,
        "expiresIn": OAUTH_TICKET_TTL_S,
        "account": _safe_profile(user),
    }


@router.post("/oauth/exchange")
async def oauth_exchange(request: Request):
    """Stateless single-use PKCE S256 ticket exchange called directly by the local launcher."""
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "lnch-oauth-ex:" + ip, 40, 600)
    try:
        data = await request.json()
    except Exception:
        fail(400, "invalid_json", "Ожидался JSON-объект.")
    ticket = str(data.get("ticket") or "").strip()
    verifier = str(data.get("codeVerifier") or "").strip()
    if len(ticket) < 20 or len(ticket) > 128:
        fail(400, "invalid_ticket", "Некорректный одноразовый билет входа.")
    if not OAUTH_VERIFIER_RE.fullmatch(verifier):
        fail(400, "invalid_verifier", "Некорректный PKCE code_verifier.")
    expected_cc = _b64url_sha256(verifier)
    now_s = int(time.time())
    with database.transaction() as db:
        _ensure_oauth_table(db)
        row = db.execute(
            "SELECT * FROM cm_launcher_oauth_tickets WHERE ticket_hash=%s FOR UPDATE",
            (digest(ticket),),
        ).fetchone()
        if not row or int(row["expires_s"]) <= now_s:
            fail(401, "ticket_expired", "Ссылка входа истекла. Нажми «Войти через сайт» в лаунчере ещё раз.")
        if int(row["consumed_s"]):
            fail(401, "ticket_used", "Эта ссылка входа уже использована.")
        if not hmac.compare_digest(expected_cc, str(row["code_challenge"] or "")):
            fail(401, "pkce_mismatch", "Не удалось подтвердить подлинность лаунчера (PKCE).")
        user = db.execute("SELECT * FROM cm_site_users WHERE id=%s", (row["user_id"],)).fetchone()
        if not user:
            fail(401, "account_unavailable", "Аккаунт недоступен.")
        db.execute("UPDATE cm_launcher_oauth_tickets SET consumed_s=%s WHERE ticket_hash=%s", (now_s, row["ticket_hash"]))
        tokens = _issue_launcher_session(db, user["id"], row["device_name"], row["os_name"], now_s)
        bans = _collect_user_bans(db, user, now_s)
        from .game_identity import pending_profile
        profile = _safe_profile(user, bans, pending_profile(db,user))
    return {"ok": True, "status": "approved", **tokens, "account": profile, "bans": {"ok": True, "banned": bool(profile.get("blocked")), "bans": bans}}


@router.post("/device/start")
async def device_start(request: Request):
    """Called by the desktop launcher to begin 2-click browser linking."""
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "lnch-start:" + ip, 30, 600)
    try:
        data = await request.json()
    except Exception:
        data = {}
    device_name = str(data.get("deviceName") or "CopiMine Launcher").strip()[:64] or "CopiMine Launcher"
    os_name = str(data.get("osName") or "Desktop").strip()[:40] or "Desktop"
    device_code = "cmd_" + secrets.token_urlsafe(32)
    now_s = int(time.time())
    expires_s = now_s + DEVICE_TTL_S
    base = request.app.state.settings.public_url.rstrip("/")

    user_code = ""
    with database.transaction() as db:
        db.execute("DELETE FROM cm_launcher_device_codes WHERE expires_s < %s", (now_s - 3600,))
        for _ in range(10):
            candidate = _make_user_code()
            if not db.execute("SELECT user_code FROM cm_launcher_device_codes WHERE user_code=%s", (candidate,)).fetchone():
                user_code = candidate
                break
        if not user_code:
            fail(503, "code_generation_failed", "Попробуйте ещё раз через секунду.")
        db.execute(
            "INSERT INTO cm_launcher_device_codes(device_hash,user_code,status,user_id,device_name,os_name,client_ip_mask,created_s,expires_s,last_poll_s,consumed_s) "
            "VALUES(%s,%s,'pending','',%s,%s,%s,%s,%s,0,0)",
            (digest(device_code), user_code, device_name, os_name, _mask_ip(ip), now_s, expires_s),
        )
    return {
        "ok": True,
        "deviceCode": device_code,
        "userCode": user_code,
        "verificationUri": f"{base}/launcher/link",
        "verificationUriComplete": f"{base}/launcher/link?code={user_code}",
        "expiresIn": DEVICE_TTL_S,
        "interval": POLL_INTERVAL_S,
    }


@router.post("/device/poll")
async def device_poll(request: Request):
    """Polled by the desktop launcher until user clicks Confirm/Deny in browser."""
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "lnch-poll:" + ip, 180, 600)
    data = await request.json()
    device_code = str(data.get("deviceCode") or "").strip()
    if len(device_code) < 20 or len(device_code) > 128:
        fail(400, "invalid_device_code", "Некорректный deviceCode.")
    now_s = int(time.time())
    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_launcher_device_codes WHERE device_hash=%s FOR UPDATE",
            (digest(device_code),),
        ).fetchone()
        if not row:
            return {"ok": False, "status": "expired_token", "message": "Код не найден или истёк."}
        if row["expires_s"] <= now_s:
            return {"ok": False, "status": "expired_token", "message": "Время ожидания истекло. Запросите новый код."}
        if row["consumed_s"]:
            return {"ok": False, "status": "already_consumed", "message": "Этот код уже был использован."}
        if row["status"] == "denied":
            db.execute("UPDATE cm_launcher_device_codes SET consumed_s=%s WHERE device_hash=%s", (now_s, row["device_hash"]))
            return {"ok": False, "status": "access_denied", "message": "Вход отклонён пользователем в браузере."}
        if row["status"] != "approved" or not row["user_id"]:
            db.execute("UPDATE cm_launcher_device_codes SET last_poll_s=%s WHERE device_hash=%s", (now_s, row["device_hash"]))
            return {"ok": True, "status": "authorization_pending", "interval": POLL_INTERVAL_S}
        user = db.execute("SELECT * FROM cm_site_users WHERE id=%s", (row["user_id"],)).fetchone()
        if not user:
            return {"ok": False, "status": "access_denied", "message": "Аккаунт недоступен."}
        db.execute("UPDATE cm_launcher_device_codes SET consumed_s=%s WHERE device_hash=%s", (now_s, row["device_hash"]))
        tokens = _issue_launcher_session(db, user["id"], row["device_name"], row["os_name"], now_s)
        bans = _collect_user_bans(db, user, now_s)
        from .game_identity import pending_profile
        profile = _safe_profile(user, bans, pending_profile(db,user))
    return {"ok": True, "status": "approved", **tokens, "account": profile}


@router.get("/device/info")
def device_info(request: Request, code: str = ""):
    """Browser confirmation screen metadata (requires site session)."""
    user = current_user(request)
    user_code = _norm_user_code(code)
    now_s = int(time.time())
    with request.app.state.database.transaction() as db:
        row = db.execute(
            "SELECT user_code, status, device_name, os_name, client_ip_mask, created_s, expires_s "
            "FROM cm_launcher_device_codes WHERE user_code=%s",
            (user_code,),
        ).fetchone()
    if not row or row["expires_s"] <= now_s:
        fail(404, "code_expired", "Код привязки не найден или уже истёк. Запроси новый в лаунчере.")
    return {
        "ok": True,
        "code": row["user_code"],
        "status": row["status"],
        "deviceName": row["device_name"],
        "osName": row["os_name"],
        "clientIpMask": row["client_ip_mask"],
        "expiresAt": int(row["expires_s"]) * 1000,
        "account": _safe_profile(user),
    }


@router.post("/device/approve")
async def device_approve(request: Request):
    user = current_user(request)
    database = request.app.state.database
    throttle(database, "lnch-act:" + user["id"], 20, 600)
    data = await request.json()
    user_code = _norm_user_code(data.get("code", ""))
    now_s = int(time.time())
    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_launcher_device_codes WHERE user_code=%s FOR UPDATE",
            (user_code,),
        ).fetchone()
        if not row or row["expires_s"] <= now_s or row["consumed_s"]:
            fail(404, "code_expired", "Код привязки недействителен или уже истёк.")
        if row["status"] != "pending":
            fail(409, "code_used", "По этому коду решение уже принято.")
        db.execute(
            "UPDATE cm_launcher_device_codes SET status='approved', user_id=%s WHERE device_hash=%s",
            (user["id"], row["device_hash"]),
        )
    database.audit(user, "launcher.device_approved", user_code, details={"device": row["device_name"]})
    return {"ok": True, "status": "approved", "deviceName": row["device_name"]}


@router.post("/device/deny")
async def device_deny(request: Request):
    user = current_user(request)
    database = request.app.state.database
    data = await request.json()
    user_code = _norm_user_code(data.get("code", ""))
    now_s = int(time.time())
    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_launcher_device_codes WHERE user_code=%s FOR UPDATE",
            (user_code,),
        ).fetchone()
        if not row or row["expires_s"] <= now_s or row["consumed_s"]:
            fail(404, "code_expired", "Код привязки недействителен или уже истёк.")
        db.execute(
            "UPDATE cm_launcher_device_codes SET status='denied', user_id=%s WHERE device_hash=%s",
            (user["id"], row["device_hash"]),
        )
    database.audit(user, "launcher.device_denied", user_code)
    return {"ok": True, "status": "denied"}


@router.post("/play")
def launcher_play(request: Request, body: dict):
    import hmac as play_mac
    import secrets as play_random
    import re as play_re
    database = request.app.state.database
    issued = int(time.time())
    with database.transaction() as db:
        session, user = _auth_launcher_session(request, db, issued)
        from .game_identity import pending_profile
        account = _safe_profile(user, _collect_user_bans(db, user, issued), pending_profile(db,user))
        expired_link=db.execute("SELECT 1 FROM cm_site_game_reservations WHERE user_id=%s AND status='LINKED_TEMP' AND expires_s<=%s",(user["id"],issued)).fetchone()
        if expired_link:fail(403,"password_expired","Временный игровой пароль истёк. Задайте постоянный пароль в кабинете.")
    if account["blocked"]:
        fail(403, "play_denied", "Вход ограничен.")
    throttle(database, "lnch-play:" + str(session["id"]), 24, 600)
    active = get_active_releases(database)
    sha = (active.get("mod") or {}).get("sha256", "")
    version = (active.get("launcher") or {}).get("version", "")
    if not account["linked"] and not account["pendingGameLink"]:
        fail(403,"profile_required","Сначала получите временный игровой пароль в личном кабинете.")
    name = account["mcName"]
    if not name or name != body.get("name") or not play_re.fullmatch("[a-zA-Z0-9_]{1,16}", name):
        fail(403, "profile_mismatch", "Проверьте игровой ник в профиле.")
    if body.get("sha") != sha or not play_re.fullmatch("[a-f0-9]{64}", sha) or version != body.get("version") or not play_re.fullmatch(r"\d+\.\d+\.\d+", version) or _version_tuple(version) < (2, 0, 18):
        fail(409, "update_required", "Обновите лаунчер и игровую сборку.")
    master = Path("/etc/copimine-play/site.key").read_bytes()
    if len(master) != 32:
        fail(503, "play_unavailable", "Повторите вход позже.")
    ticket = str(issued) + "." + play_random.token_hex(16)
    owner = protected_site_row(user) and str(user["minecraft_name"] or "") == name
    uid = str(user["minecraft_uuid"] or "").lower()
    principal = site_principal(user["id"])
    context = f"play2|{name}|{uid}|{principal}|{version}|{sha}|{ticket}" if owner else f"play1|{name}|{version}|{sha}|{ticket}"
    msg = context.encode("utf-8")
    launch = ticket + "." + play_mac.digest(master, msg, "sha256").hex()
    if not account["linked"] and account["pendingGameLink"]:
        from .native_game_setup import issue
        issue(database,user,session,name,ticket,issued)
    return JSONResponse({"ok": True, "launch": launch, "ownerUtilityGranted": False}, headers={"Cache-Control": "no-store, private"})

@router.get("/me")
def launcher_me(request: Request):
    now_s = int(time.time())
    with request.app.state.database.transaction() as db:
        sess, user = _auth_launcher_session(request, db, now_s)
        bans = _collect_user_bans(db, user, now_s)
        from .game_identity import pending_profile
        profile = _safe_profile(user,bans,pending_profile(db,user))
    return {
        "ok": True,
        "account": profile,
        "sessionId": sess["id"],
        "expiresAt": int(sess["access_expires_s"]) * 1000,
    }


@router.post("/token/refresh")
async def launcher_refresh(request: Request):
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "lnch-ref:" + ip, 60, 600)
    data = await request.json()
    refresh = str(data.get("refreshToken") or "").strip()
    if len(refresh) < 20:
        fail(400, "invalid_refresh", "Некорректный refreshToken.")
    now_s = int(time.time())
    with database.transaction() as db:
        sess = db.execute(
            "SELECT * FROM cm_launcher_sessions WHERE refresh_hash=%s AND revoked_s=0 AND refresh_expires_s>%s FOR UPDATE",
            (digest(refresh), now_s),
        ).fetchone()
        if not sess:
            fail(401, "refresh_invalid", "Сессия лаунчера истекла или была отозвана.")
        user = db.execute("SELECT * FROM cm_site_users WHERE id=%s", (sess["user_id"],)).fetchone()
        if not user:
            fail(401, "account_unavailable", "Аккаунт не найден.")
        new_access = "cml_" + secrets.token_urlsafe(32)
        new_refresh = "cmr_" + secrets.token_urlsafe(32)
        db.execute(
            "UPDATE cm_launcher_sessions SET access_hash=%s, refresh_hash=%s, access_expires_s=%s, refresh_expires_s=%s, last_used_s=%s WHERE id=%s",
            (digest(new_access), digest(new_refresh), now_s + ACCESS_TTL_S, now_s + REFRESH_TTL_S, now_s, sess["id"]),
        )
        bans = _collect_user_bans(db, user, now_s)
        from .game_identity import pending_profile
        profile = _safe_profile(user, bans, pending_profile(db,user))
    return {
        "ok": True,
        "tokenType": "Bearer",
        "accessToken": new_access,
        "refreshToken": new_refresh,
        "expiresIn": ACCESS_TTL_S,
        "refreshExpiresIn": REFRESH_TTL_S,
        "account": profile,
    }


@router.post("/logout")
def launcher_logout(request: Request):
    token = _bearer(request)
    if not token:
        fail(401, "unauthorized", "Требуется Bearer accessToken.")
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_launcher_sessions SET revoked_s=%s WHERE access_hash=%s", (int(time.time()), digest(token)))
    return {"ok": True}


@router.get("/sessions")
def list_launcher_sessions(request: Request):
    user = current_user(request)
    now_s = int(time.time())
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT id, device_name, os_name, created_s, last_used_s, refresh_expires_s "
            "FROM cm_launcher_sessions WHERE user_id=%s AND revoked_s=0 AND refresh_expires_s>%s "
            "ORDER BY last_used_s DESC LIMIT 30",
            (user["id"], now_s),
        ).fetchall()
    return {
        "ok": True,
        "sessions": [
            {
                "id": r["id"],
                "deviceName": r["device_name"],
                "osName": r["os_name"],
                "createdAt": int(r["created_s"]) * 1000,
                "lastUsedAt": int(r["last_used_s"]) * 1000,
            }
            for r in rows
        ],
    }


@router.delete("/sessions/{session_id}")
def revoke_launcher_session(session_id: str, request: Request):
    user = current_user(request)
    database = request.app.state.database
    with database.transaction() as db:
        row = db.execute(
            "UPDATE cm_launcher_sessions SET revoked_s=%s WHERE id=%s AND user_id=%s AND revoked_s=0 RETURNING id",
            (int(time.time()), session_id, user["id"]),
        ).fetchone()
        if not row:
            fail(404, "not_found", "Сессия лаунчера не найдена.")
    database.audit(user, "launcher.session_revoked", session_id)
    return {"ok": True}


@router.get("/manifest")
def launcher_manifest(request: Request):
    from .domain import read_styling

    database = request.app.state.database
    active = get_active_releases(database)
    mod_row = active.get("mod")
    vc_row = active.get("voicechat")
    ln_row = active.get("launcher")

    mod_obj = _release_public_dict(mod_row)
    vc_obj = _release_public_dict(vc_row)
    ln_obj = _release_public_dict(ln_row)

    required_mods = []
    if mod_obj:
        required_mods.append({"kind": "mod", "file": mod_obj["file"], "sha256": mod_obj["sha256"], "bytes": mod_obj["bytes"]})
    if vc_obj:
        required_mods.append({"kind": "voicechat", "file": vc_obj["file"], "sha256": vc_obj["sha256"], "bytes": vc_obj["bytes"]})

    payload = {
        "ok": True,
        "schema": 2,
        "minecraft": (mod_row["mc_version"] if mod_row else "26.4") or "26.4",
        "fabricLoader": (mod_row["loader_version"] if mod_row else "0.20.1") or "0.20.1",
        "javaMin": 25,
        "serverAddress": "copimine.ru",
        "discord": {
            "invite": DISCORD_INVITE,
            "guildId": DISCORD_GUILD,
            "iconUrl": DISCORD_ICON,
        },
        "styling": read_styling(database),
        "launcher": ln_obj,
        "mod": mod_obj,
        "voicechat": vc_obj,
        "extras": __import__("backend.agent_api", fromlist=["list_public_catalog_extras"]).list_public_catalog_extras(database),
        "anticheat": {
            "strictModWhitelist": True,
            "requiredMods": required_mods,
            "allowedOptionalMods": [],
        },
    }
    return JSONResponse(payload, headers={"Cache-Control": "no-store"})


@router.api_route("/files/{kind}/{filename}", methods=["GET", "HEAD"])
def launcher_file_download(kind: str, filename: str, request: Request):
    if kind not in VALID_KINDS or not SAFE_FILENAME_RE.fullmatch(filename):
        fail(404, "not_found", "Файл релиза не найден.")
    from .release_file_108 import resolve_release
    with request.app.state.database.transaction() as db:
        row=db.execute("SELECT kind,filename,sha256,storage_path FROM cm_launcher_releases WHERE kind=%s AND filename=%s ORDER BY is_active DESC,created_s DESC,id DESC LIMIT 1",(kind,filename)).fetchone()
    try:
        target, actual_sha=resolve_release(_releases_root(),kind,filename,row)
    except (OSError,ValueError,TypeError,KeyError):
        fail(404, "not_found", "Файл релиза не найден.")
    headers={"Cache-Control":"no-cache", "X-Content-Type-Options":"nosniff", "ETag":'"'+actual_sha+'"'}
    return FileResponse(target,filename=filename,media_type="application/octet-stream",headers=headers)


@router.get("/bans")
def launcher_bans(request: Request):
    now_s = int(time.time())
    with request.app.state.database.transaction() as db:
        _, user = _auth_launcher_session(request, db, now_s)
        bans = _collect_user_bans(db, user, now_s)
    return {
        "ok": True,
        "banned": any(b["active"] for b in bans),
        "bans": bans,
    }


@router.post("/telemetry")
async def launcher_telemetry(request: Request):
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "lnch-tel:" + ip, 120, 300)
    try:
        data = await request.json()
    except Exception:
        data = {}
    if not isinstance(data, dict):
        fail(400, "invalid_payload", "Ожидался JSON-объект.")
    event_type = str(data.get("eventType") or "").strip()
    if event_type not in VALID_EVENTS:
        fail(400, "invalid_event_type", "Неподдерживаемый тип события лаунчера.")

    now_s = int(time.time())
    launcher_ver = str(data.get("launcherVersion") or "").strip()[:32]
    mod_ver = str(data.get("modVersion") or "").strip()[:32]
    vc_ver = str(data.get("voicechatVersion") or "").strip()[:32]
    os_info = str(data.get("osInfo") or "").strip()[:80]
    details = data.get("details")
    if not isinstance(details, dict):
        details = {}
    security_report = normalize_report(data) if event_type == "anticheat_violation" else None
    details_raw = serialize_report(security_report) if security_report is not None else json.dumps(details, ensure_ascii=False, separators=(",", ":"))[:4000]
    ip_mask = _mask_ip(ip)

    with database.transaction() as db:
        sess, user = _auth_launcher_session(request, db, now_s)
        bans = _collect_user_bans(db, user, now_s)
        active_ban = any(b["active"] for b in bans)
        recorded_type = "launch_blocked" if (event_type == "launch_start" and active_ban) else event_type
        # A modern report is bound to the identity that originally triggered the scan.
        # Never use the supplied account as attribution; reject mismatch against authenticated session.
        if security_report is not None:
            claimed = data.get("reportAccountId")
            if claimed is not None and (not isinstance(claimed,str) or claimed != user["id"]):
                fail(403, "report_account_mismatch", "Событие античита принадлежит другой сессии.")
            if _version_tuple(launcher_ver) >= (2, 0, 18) and (claimed != user["id"] or not security_report.get("attemptId")):
                fail(400, "invalid_security_report", "Не указана исходная сессия или идентификатор события.")
        event_id = report_event_id(user["id"], security_report) if security_report is not None else uuid.uuid4().hex
        added = db.execute(
            "INSERT INTO cm_launcher_events(id,event_type,user_id,session_id,mc_uuid,mc_name,launcher_version,mod_version,voicechat_version,os_info,details_json,ip_mask,created_s) "
            "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(id) DO NOTHING",
            (
                event_id,
                recorded_type,
                user["id"],
                sess["id"],
                user["minecraft_uuid"] or "",
                user["minecraft_name"] or user["name"],
                launcher_ver,
                mod_ver,
                vc_ver,
                os_info,
                details_raw,
                ip_mask,
                now_s,
            ),
        )
        if recorded_type == "anticheat_violation" and added.rowcount == 1:
            actor_name = user["minecraft_name"] or user["name"]
            try:
                db.execute("SAVEPOINT cm_sec_ev_sp")
                db.execute(
                    "INSERT INTO security_events(time,actor,action,details,source) VALUES(%s,%s,'LAUNCHER_ANTICHEAT_VIOLATION',%s,'launcher')",
                    (now_s, actor_name, details_raw),
                )
                db.execute("RELEASE SAVEPOINT cm_sec_ev_sp")
            except Exception:
                try:
                    db.execute("ROLLBACK TO SAVEPOINT cm_sec_ev_sp")
                    db.execute("RELEASE SAVEPOINT cm_sec_ev_sp")
                except Exception:
                    pass
            db.execute(
                "INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",
                (uuid.uuid4().hex, user["id"], user["name"], "launcher.anticheat_violation", actor_name, "Отчёт лаунчера о блокировке (не серверное доказательство)", details_raw, now_s),
            )
    live_enforcement = None
    if recorded_type == "anticheat_violation" and security_report is not None and added.rowcount == 1:
        from .launcher_security import pick_live_enforcement_finding, format_violation_reason_ru
        enf_finding = pick_live_enforcement_finding(security_report)
        if enf_finding is not None:
            mc_uuid_raw = str(user.get("minecraft_uuid") or "").strip()
            mc_name_raw = str(user.get("minecraft_name") or user.get("name") or "").strip()
            try:
                p_uuid = str(uuid.UUID(mc_uuid_raw))
            except (ValueError, TypeError):
                p_uuid = ""
            if p_uuid:
                reason_ru = format_violation_reason_ru(enf_finding)
                is_owner = protected_site_row(user)
                try:
                    from .anticheat_appeals import _bridge_call
                    st_code, enf_resp = _bridge_call(
                        "/internal/admin/anticheat-live-enforce",
                        {
                            "playerUuid": p_uuid,
                            "playerName": mc_name_raw,
                            "code": str(enf_finding.get("code") or "runtime_cheat"),
                            "reason": reason_ru,
                            "detail": str(enf_finding.get("artifact") or ""),
                            "launcherVersion": launcher_ver,
                        },
                        method="POST",
                    )
                    if st_code == 200 and isinstance(enf_resp, dict) and enf_resp.get("ok"):
                        act = str(enf_resp.get("action") or "")
                        acode = str(enf_resp.get("appealCode") or "").strip().upper()
                        # Supreme Admins / protected owners are NEVER banned under any circumstance
                        if act == "banned" and not is_owner and re.fullmatch(r"CM-AC-[A-Z0-9]{6}", acode):
                            dur_days = max(1, min(365, int(enf_resp.get("banDurationDays") or 30)))
                            ban_reason_tagged = f"{reason_ru} [Код апелляции: {acode}]"
                            with database.transaction() as db:
                                existing = db.execute(
                                    "SELECT id FROM cm_launcher_bans WHERE active=1 AND mc_uuid=%s AND reason LIKE %s LIMIT 1",
                                    (p_uuid, f"%[Код апелляции: {acode}]"),
                                ).fetchone()
                                if not existing:
                                    db.execute(
                                        "INSERT INTO cm_launcher_bans(id,user_id,mc_uuid,mc_name,source,reason,actor,active,created_s,expires_s) "
                                        "VALUES(%s,%s,%s,%s,'anticheat',%s,'CopiMine AntiCheat (Трей)',1,%s,%s)",
                                        (
                                            uuid.uuid4().hex,
                                            user["id"],
                                            p_uuid,
                                            mc_name_raw,
                                            ban_reason_tagged,
                                            now_s,
                                            now_s + dur_days * 86400,
                                        ),
                                    )
                            live_enforcement = {
                                "action": "banned",
                                "appealCode": acode,
                                "reason": reason_ru,
                            }
                        elif act == "supreme_kick" or is_owner:
                            live_enforcement = {
                                "action": "supreme_kick",
                                "appealCode": "",
                                "reason": reason_ru,
                            }
                except Exception:
                    pass
    reward_promo = None
    if event_type == "launch_start" and active_ban:
        fail(403, "account_blocked", "Запуск игры заблокирован: на аккаунте есть активная блокировка.")
    if event_type == "launch_start" and not active_ban:
        from . import promo as _promo
        with database.transaction() as db:
            reward_promo = _promo.issue_launcher_reward_promo(db, user, now_s)
    resp = {"ok": True, "eventId": event_id}
    if reward_promo:
        resp["launcherRewardPromo"] = reward_promo
    if live_enforcement:
        resp["liveEnforcement"] = live_enforcement
    return resp


# =========================================================================
# Admin Release Management & Telemetry Dashboard (/api/v6/admin/launcher/*)
# =========================================================================

async def _stream_multipart_upload(request: Request) -> tuple[dict[str, str], Path | None, str, str, int]:
    """Stream multipart/form-data up to MAX_UPLOAD_BYTES without loading the file into RAM."""
    ctype = request.headers.get("content-type", "")
    m = re.search(r'boundary=(?:"([^"]+)"|([^;\s]+))', ctype, re.I)
    if not m:
        fail(400, "invalid_multipart", "Ожидался запрос multipart/form-data с файлом.")
    boundary = (m.group(1) or m.group(2)).encode("latin-1")
    first_sep = b"--" + boundary
    part_sep = b"\r\n--" + boundary
    keep = len(part_sep) + 2

    tmp_dir = (_releases_root() / ".tmp").resolve()
    tmp_dir.mkdir(parents=True, exist_ok=True)

    fields: dict[str, str] = {}
    tmp_file: Path | None = None
    tmp_fh = None
    orig_filename = ""
    sha = hashlib.sha256()
    file_size = 0
    total_bytes = 0

    buf = b""
    state = "PREAMBLE"
    cur_name = ""
    cur_is_file = False
    cur_text_buf = bytearray()
    stream_done = False

    stream = request.stream()

    async def fill_until(min_len: int) -> bool:
        nonlocal buf, total_bytes, stream_done
        while len(buf) < min_len and not stream_done:
            try:
                chunk = await stream.__anext__()
            except StopAsyncIteration:
                stream_done = True
                return False
            if not chunk:
                continue
            total_bytes += len(chunk)
            if total_bytes > MAX_UPLOAD_BYTES:
                fail(413, "request_too_large", "Размер загрузки превышает 150 МБ.")
            buf += chunk
        return len(buf) >= min_len

    try:
        while True:
            if state == "PREAMBLE":
                if not await fill_until(len(first_sep) + 2):
                    fail(400, "invalid_multipart", "Повреждённый поток multipart.")
                idx = buf.find(first_sep)
                if idx == -1:
                    buf = buf[-len(first_sep):]
                    continue
                after = idx + len(first_sep)
                if not await fill_until(after + 2):
                    fail(400, "invalid_multipart", "Неполная граница multipart.")
                if buf[after:after + 2] == b"--":
                    break
                if buf[after:after + 2] != b"\r\n":
                    fail(400, "invalid_multipart", "Неверный формат multipart.")
                buf = buf[after + 2:]
                state = "HEADERS"

            elif state == "HEADERS":
                while True:
                    h_idx = buf.find(b"\r\n\r\n")
                    if h_idx != -1:
                        break
                    if len(buf) > 16384:
                        fail(400, "invalid_multipart", "Слишком длинные заголовки части.")
                    if not await fill_until(len(buf) + 1):
                        fail(400, "invalid_multipart", "Обрыв заголовков multipart.")
                raw_hdrs = buf[:h_idx].decode("utf-8", errors="replace")
                buf = buf[h_idx + 4:]
                cur_name = ""
                cur_is_file = False
                for line in raw_hdrs.split("\r\n"):
                    if line.lower().startswith("content-disposition:"):
                        nm = re.search(r'name="([^"]+)"', line)
                        if nm:
                            cur_name = nm.group(1)
                        fm = re.search(r'filename="([^"]*)"', line)
                        if fm and fm.group(1):
                            cur_is_file = True
                            orig_filename = Path(fm.group(1).replace("\\", "/")).name
                if cur_is_file:
                    if tmp_file is not None:
                        fail(400, "multiple_files", "За один запрос можно загрузить только один файл.")
                    tmp_file = tmp_dir / f"up-{uuid.uuid4().hex}.part"
                    tmp_fh = tmp_file.open("wb")
                    file_size = 0
                    sha = hashlib.sha256()
                    state = "BODY_FILE"
                else:
                    cur_text_buf = bytearray()
                    state = "BODY_TEXT"

            elif state in ("BODY_TEXT", "BODY_FILE"):
                idx = buf.find(part_sep)
                if idx != -1:
                    data_part = buf[:idx]
                    if state == "BODY_FILE":
                        if data_part:
                            tmp_fh.write(data_part)
                            sha.update(data_part)
                            file_size += len(data_part)
                        tmp_fh.close()
                        tmp_fh = None
                    else:
                        if len(cur_text_buf) + len(data_part) > 16384:
                            fail(400, "field_too_large", "Текстовое поле слишком длинное.")
                        cur_text_buf.extend(data_part)
                        fields[cur_name] = cur_text_buf.decode("utf-8", errors="replace")
                    need = idx + len(part_sep) + 2
                    if not await fill_until(need):
                        fail(400, "invalid_multipart", "Неожиданный конец потока multipart.")
                    tail = buf[idx + len(part_sep):need]
                    buf = buf[need:]
                    if tail == b"--":
                        break
                    if tail != b"\r\n":
                        fail(400, "invalid_multipart", "Неверная закрывающая граница multipart.")
                    state = "HEADERS"
                else:
                    if len(buf) > keep:
                        flush = buf[:-keep]
                        buf = buf[-keep:]
                        if state == "BODY_FILE":
                            tmp_fh.write(flush)
                            sha.update(flush)
                            file_size += len(flush)
                        else:
                            if len(cur_text_buf) + len(flush) > 16384:
                                fail(400, "field_too_large", "Текстовое поле слишком длинное.")
                            cur_text_buf.extend(flush)
                    else:
                        if not await fill_until(len(buf) + 1):
                            fail(400, "invalid_multipart", "Поток загрузки оборвался до завершения.")
        return fields, tmp_file, orig_filename, sha.hexdigest(), file_size
    except Exception:
        if tmp_fh is not None:
            try:
                tmp_fh.close()
            except OSError:
                pass
        if tmp_file is not None and tmp_file.exists():
            try:
                tmp_file.unlink()
            except OSError:
                pass
        raise


@admin_router.get("/overview")
def admin_launcher_overview(request: Request):
    current_user(request, "launcher.manage")
    now_s = int(time.time())
    since_24h = now_s - 86400
    since_30d = now_s - 86400 * 30
    with request.app.state.database.transaction() as db:
        rel_rows = db.execute(
            "SELECT * FROM cm_launcher_releases ORDER BY is_active DESC, created_s DESC"
        ).fetchall()
        releases: dict[str, list[dict]] = {"launcher": [], "mod": [], "voicechat": []}
        for r in rel_rows:
            if r["kind"] in releases:
                releases[r["kind"]].append(_release_admin_dict(r))

        active_sessions = db.execute(
            "SELECT COUNT(*) AS n FROM cm_launcher_sessions WHERE revoked_s=0 AND refresh_expires_s>%s",
            (now_s,),
        ).fetchone()["n"]
        unique_24h = db.execute(
            "SELECT COUNT(DISTINCT user_id) AS n FROM cm_launcher_events WHERE created_s>=%s AND user_id<>''",
            (since_24h,),
        ).fetchone()["n"]
        total_launches = db.execute(
            "SELECT COUNT(*) AS n FROM cm_launcher_events WHERE event_type='launch_start'",
        ).fetchone()["n"]
        launches_24h = db.execute(
            "SELECT COUNT(*) AS n FROM cm_launcher_events WHERE event_type='launch_start' AND created_s>=%s",
            (since_24h,),
        ).fetchone()["n"]
        blocked_24h = db.execute(
            "SELECT COUNT(*) AS n FROM cm_launcher_events WHERE event_type='launch_blocked' AND created_s>=%s",
            (since_24h,),
        ).fetchone()["n"]
        ac_24h = db.execute(
            "SELECT COUNT(*) AS n FROM cm_launcher_events WHERE event_type='anticheat_violation' AND created_s>=%s",
            (since_24h,),
        ).fetchone()["n"]

        def dist_for(col: str) -> list[dict]:
            rows = db.execute(
                f"SELECT {col} AS ver, COUNT(*) AS cnt FROM cm_launcher_events "
                f"WHERE created_s>=%s AND {col}<>'' GROUP BY {col} ORDER BY cnt DESC LIMIT 12",
                (since_30d,),
            ).fetchall()
            return [{"version": r["ver"], "count": int(r["cnt"])} for r in rows]

        dist_launcher = dist_for("launcher_version")
        dist_mod = dist_for("mod_version")
        dist_vc = dist_for("voicechat_version")

        ev_rows = db.execute(
            "SELECT e.*, u.name AS login, u.display_name AS display_name "
            "FROM cm_launcher_events e LEFT JOIN cm_site_users u ON u.id=e.user_id "
            "ORDER BY e.created_s DESC LIMIT 50"
        ).fetchall()
        recent_events = []
        for r in ev_rows:
            try:
                details = json.loads(r["details_json"] or "{}")
            except ValueError:
                details = {}
            recent_events.append({
                "id": r["id"],
                "eventType": r["event_type"],
                "userId": r["user_id"],
                "login": r["login"] or "",
                "mcName": r["mc_name"] or r["login"] or "",
                "launcherVersion": r["launcher_version"],
                "modVersion": r["mod_version"],
                "voicechatVersion": r["voicechat_version"],
                "osInfo": r["os_info"],
                "ipMask": r["ip_mask"],
                "details": details,
                "createdAt": int(r["created_s"] or 0) * 1000,
            })

    return {
        "ok": True,
        "releases": releases,
        "stats": {
            "activeLauncherSessions": int(active_sessions),
            "uniqueUsers24h": int(unique_24h),
            "totalLaunches": int(total_launches),
            "launches24h": int(launches_24h),
            "blockedLaunches24h": int(blocked_24h),
            "anticheatViolations24h": int(ac_24h),
            "versionDistribution": {
                "launcher": dist_launcher,
                "mod": dist_mod,
                "voicechat": dist_vc,
            },
            "recentEvents": recent_events,
        },
    }


@admin_router.post("/upload")
async def admin_launcher_upload(request: Request):
    user = current_user(request, "launcher.manage")
    fields, tmp_file, orig_filename, sha_hex, file_size = await _stream_multipart_upload(request)
    try:
        kind = str(fields.get("kind") or "").strip().lower()
        version = str(fields.get("version") or "").strip()
        mc_version = str(fields.get("mcVersion") or "26.4").strip() or "26.4"
        loader_version = str(fields.get("loaderVersion") or "0.20.1").strip() or "0.20.1"
        changelog = str(fields.get("changelog") or "").strip()[:500]
        activate = str(fields.get("activate") or "1").strip().lower() in ("1", "true", "yes", "on")

        if kind not in VALID_KINDS:
            fail(400, "invalid_kind", "Тип релиза должен быть launcher, mod или voicechat.")
        if not VERSION_RE.fullmatch(version):
            fail(400, "invalid_version", "Укажите корректную версию (например, 1.0.0 или 0.15.2).")
        if not MC_VERSION_RE.fullmatch(mc_version):
            fail(400, "invalid_mc_version", "Некорректная версия Minecraft.")
        if not LOADER_VERSION_RE.fullmatch(loader_version):
            fail(400, "invalid_loader_version", "Некорректная версия Fabric Loader.")
        if tmp_file is None or file_size < 1:
            fail(400, "file_required", "Выберите непустой файл релиза.")

        clean_name = re.sub(r"[^A-Za-z0-9._+-]+", "-", orig_filename).strip(".-")
        ext = Path(clean_name).suffix.lower()
        if ext not in ALLOWED_EXTS[kind]:
            fail(400, "invalid_extension", f"Для {kind} разрешены только файлы: {', '.join(sorted(ALLOWED_EXTS[kind]))}.")
        if not SAFE_FILENAME_RE.fullmatch(clean_name):
            clean_name = f"{kind}-{version}{ext}"

        kind_dir = (_releases_root() / kind).resolve()
        kind_dir.mkdir(parents=True, exist_ok=True)
        dest = (kind_dir / clean_name).resolve()
        if dest.exists():
            stem = dest.stem
            dest = (kind_dir / f"{stem}-{sha_hex[:8]}{ext}").resolve()
            clean_name = dest.name
        shutil.move(str(tmp_file), str(dest))
        tmp_file = None

        rel_id = uuid.uuid4().hex
        now_s = int(time.time())
        database = request.app.state.database
        with database.transaction() as db:
            if activate:
                db.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind=%s", (kind,))
            db.execute(
                "INSERT INTO cm_launcher_releases(id,kind,version,mc_version,loader_version,filename,storage_path,sha256,size_bytes,changelog,is_active,uploaded_by,created_s) "
                "VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
                (
                    rel_id,
                    kind,
                    version,
                    mc_version,
                    loader_version,
                    clean_name,
                    str(dest),
                    sha_hex,
                    file_size,
                    changelog,
                    1 if activate else 0,
                    user["name"],
                    now_s,
                ),
            )
            row = dict(db.execute("SELECT * FROM cm_launcher_releases WHERE id=%s", (rel_id,)).fetchone())
        if kind in ("mod", "voicechat") and activate:
            rebuild_active_mod_zip(database)
        database.audit(user, "launcher.release_uploaded", f"{kind}:{version}", details={"id": rel_id, "file": clean_name, "sha256": sha_hex, "active": activate})
        return {"ok": True, "release": _release_admin_dict(row)}
    finally:
        if tmp_file is not None and tmp_file.exists():
            try:
                tmp_file.unlink()
            except OSError:
                pass


@admin_router.post("/activate")
async def admin_launcher_activate(request: Request):
    user = current_user(request, "launcher.manage")
    data = await request.json()
    rel_id = str(data.get("id") or "").strip()
    if not rel_id:
        fail(400, "id_required", "Укажите id релиза.")
    database = request.app.state.database
    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_launcher_releases WHERE id=%s FOR UPDATE", (rel_id,)).fetchone()
        if not row:
            fail(404, "not_found", "Релиз не найден.")
        if not Path(row["storage_path"]).is_file():
            fail(409, "file_missing", "Файл релиза отсутствует на диске.")
        db.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind=%s", (row["kind"],))
        db.execute("UPDATE cm_launcher_releases SET is_active=1 WHERE id=%s", (rel_id,))
        updated = dict(db.execute("SELECT * FROM cm_launcher_releases WHERE id=%s", (rel_id,)).fetchone())
    if updated["kind"] in ("mod", "voicechat"):
        rebuild_active_mod_zip(database)
    database.audit(user, "launcher.release_activated", f"{updated['kind']}:{updated['version']}", details={"id": rel_id})
    return {"ok": True, "release": _release_admin_dict(updated)}


@admin_router.delete("/releases/{release_id}")
def admin_launcher_delete(release_id: str, request: Request):
    user = current_user(request, "launcher.manage")
    database = request.app.state.database
    storage_path = ""
    kind = ""
    version = ""
    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_launcher_releases WHERE id=%s FOR UPDATE", (release_id,)).fetchone()
        if not row:
            fail(404, "not_found", "Релиз не найден.")
        if row["is_active"]:
            fail(409, "cannot_delete_active", "Нельзя удалить активный релиз. Сначала активируйте другую версию.")
        storage_path = row["storage_path"]
        kind = row["kind"]
        version = row["version"]
        db.execute("DELETE FROM cm_launcher_releases WHERE id=%s", (release_id,))
        still_used = db.execute("SELECT id FROM cm_launcher_releases WHERE storage_path=%s LIMIT 1", (storage_path,)).fetchone()
    if not still_used and storage_path:
        p = Path(storage_path).resolve()
        root = _releases_root().resolve()
        if root in p.parents and p.is_file():
            try:
                p.unlink()
            except OSError:
                pass
    database.audit(user, "launcher.release_deleted", f"{kind}:{version}", details={"id": release_id})
    return {"ok": True}
