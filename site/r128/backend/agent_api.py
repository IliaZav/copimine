"""Scoped Agent Release Automation API for CopiMine Launcher & Server Staging."""
from __future__ import annotations

import hashlib
import ipaddress
import json
import os
import re
import secrets
import socket
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse

from .security import current_user, digest, fail, throttle

router = APIRouter(prefix="/api/v1/agent")
admin_router = APIRouter(prefix="/api/v6/admin")
public_router = APIRouter(prefix="/api/v1/launcher")

VALID_SCOPES = frozenset({
    "status:read",
    "mod:publish",
    "packs:publish",
    "launcher:publish",
    "server:deploy",
})
RELEASE_KINDS = frozenset({"launcher", "mod", "voicechat"})
CATALOG_KINDS = frozenset({"client_mod", "shader", "resourcepack", "modpack"})
ALL_KINDS = RELEASE_KINDS | CATALOG_KINDS
ALLOWED_EXTS = {
    "launcher": {".exe", ".zip"},
    "mod": {".jar"},
    "voicechat": {".jar"},
    "client_mod": {".jar"},
    "shader": {".zip"},
    "resourcepack": {".zip"},
    "modpack": {".mrpack", ".zip"},
}
SAFE_FILENAME_RE = re.compile(r"^[A-Za-z0-9._+-]{1,160}$")
VERSION_RE = re.compile(r"^[A-Za-z0-9._+-]{1,48}$")
MC_VERSION_RE = re.compile(r"^[0-9]{1,4}(?:\.[0-9]{1,4}){1,3}$")
SLUG_RE = re.compile(r"^[a-z0-9][a-z0-9_-]{1,63}$")
MAX_BYTES = 150 * 1024 * 1024


def _releases_root() -> Path:
    return Path(os.environ.get("COPIMINE_LAUNCHER_RELEASES_DIR", "/var/lib/copimine-site/launcher/releases")).resolve()


def _staging_root() -> Path:
    return Path(os.environ.get("COPIMINE_DEPLOY_STAGING_DIR", "/var/lib/copimine-site/launcher/deploy-staging")).resolve()


def init_agent_api(database) -> None:
    if database.sqlite:
        return
    with database.transaction() as db:
        db.execute(
            """
            CREATE TABLE IF NOT EXISTS cm_agent_tokens (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                token_hash TEXT NOT NULL UNIQUE,
                token_prefix TEXT NOT NULL,
                scopes TEXT NOT NULL,
                created_by TEXT NOT NULL DEFAULT '',
                created_s BIGINT NOT NULL DEFAULT 0,
                last_used_s BIGINT NOT NULL DEFAULT 0,
                revoked_s BIGINT NOT NULL DEFAULT 0
            )
            """
        )
        db.execute(
            """
            CREATE TABLE IF NOT EXISTS cm_launcher_catalog_items (
                id TEXT PRIMARY KEY,
                kind TEXT NOT NULL,
                slug TEXT NOT NULL,
                title TEXT NOT NULL,
                version TEXT NOT NULL,
                mc_version TEXT NOT NULL DEFAULT '26.4',
                filename TEXT NOT NULL,
                storage_path TEXT NOT NULL,
                source_url TEXT NOT NULL DEFAULT '',
                sha256 TEXT NOT NULL,
                size_bytes BIGINT NOT NULL DEFAULT 0,
                required INTEGER NOT NULL DEFAULT 0,
                enabled INTEGER NOT NULL DEFAULT 1,
                note TEXT NOT NULL DEFAULT '',
                created_by TEXT NOT NULL DEFAULT '',
                created_s BIGINT NOT NULL DEFAULT 0
            )
            """
        )
        db.execute(
            """
            CREATE TABLE IF NOT EXISTS cm_server_deploy_queue (
                id TEXT PRIMARY KEY,
                kind TEXT NOT NULL,
                release_id TEXT NOT NULL,
                version TEXT NOT NULL,
                filename TEXT NOT NULL,
                sha256 TEXT NOT NULL,
                staging_path TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'staged',
                requested_by TEXT NOT NULL DEFAULT '',
                created_s BIGINT NOT NULL DEFAULT 0,
                applied_s BIGINT NOT NULL DEFAULT 0
            )
            """
        )
        db.execute("CREATE INDEX IF NOT EXISTS idx_cm_lnch_cat_kind ON cm_launcher_catalog_items (kind, enabled, created_s DESC)")
        db.execute("CREATE INDEX IF NOT EXISTS idx_cm_deploy_q_status ON cm_server_deploy_queue (status, created_s DESC)")


def _scope_for_kind(kind: str) -> str:
    if kind in {"mod", "voicechat"}:
        return "mod:publish"
    if kind == "launcher":
        return "launcher:publish"
    return "packs:publish"


def _auth_agent(request: Request, required_scope: str) -> dict[str, Any]:
    database = request.app.state.database
    hdr = request.headers.get("authorization", "")
    raw = hdr[7:].strip() if hdr.lower().startswith("bearer ") else ""
    if not raw.startswith("cmk_") or len(raw) < 24:
        fail(401, "agent_auth_required", "Требуется Bearer токен агента (cmk_...).")
    th = digest(raw)
    now_s = int(time.time())
    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_agent_tokens WHERE token_hash=%s AND revoked_s=0",
            (th,),
        ).fetchone()
        if not row:
            fail(401, "agent_token_invalid", "Токен агента недействителен или отозван.")
        scopes = {s.strip() for s in str(row["scopes"] or "").split(",") if s.strip()}
        if required_scope not in scopes and "*" not in scopes:
            fail(403, "agent_scope_denied", f"Нужно право токена: {required_scope}.")
        db.execute("UPDATE cm_agent_tokens SET last_used_s=%s WHERE id=%s", (now_s, row["id"]))
        return {**dict(row), "scope_set": sorted(scopes)}


def _safe_filename(name: str, kind: str) -> str:
    base = os.path.basename(str(name or "").strip().replace("\\", "/"))
    if not SAFE_FILENAME_RE.fullmatch(base) or ".." in base:
        fail(400, "invalid_filename", "Недопустимое имя файла.")
    ext = Path(base).suffix.lower()
    allowed = ALLOWED_EXTS.get(kind, set())
    if ext not in allowed:
        fail(400, "invalid_extension", f"Для {kind} допустимы только: {', '.join(sorted(allowed))}.")
    return base


def _is_safe_public_https(url: str) -> str:
    u = str(url or "").strip()
    parsed = urllib.parse.urlsplit(u)
    if parsed.scheme != "https" or not parsed.hostname:
        fail(400, "invalid_url", "Разрешены только HTTPS-ссылки.")
    host = parsed.hostname
    if host.lower() in {"localhost", "127.0.0.1", "::1"}:
        fail(400, "blocked_host", "Локальные адреса запрещены.")
    try:
        infos = socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)
    except socket.gaierror:
        fail(400, "dns_failed", "Не удалось разрешить домен ссылки.")
    for info in infos:
        ip_str = info[4][0]
        ip = ipaddress.ip_address(ip_str)
        if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped:
            ip = ip.ipv4_mapped
        if (
            ip.is_private
            or ip.is_loopback
            or ip.is_link_local
            or ip.is_multicast
            or ip.is_reserved
            or ip.is_unspecified
            or (isinstance(ip, ipaddress.IPv4Address) and ip in ipaddress.ip_network("100.64.0.0/10"))
        ):
            fail(400, "blocked_ip", "Ссылка указывает на приватный/внутренний адрес.")
    return u


class _SafeHttpsRedirectHandler(urllib.request.HTTPRedirectHandler):
    def __init__(self, max_hops: int = 4):
        self._hops = 0
        self._max_hops = max_hops

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        self._hops += 1
        if self._hops > self._max_hops:
            raise urllib.error.HTTPError(newurl, code, "too many redirects", headers, fp)
        _is_safe_public_https(newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _write_verified_bytes(kind: str, filename: str, data: bytes, expected_sha256: str = "") -> tuple[Path, str, int]:
    if not data:
        fail(400, "empty_file", "Пустой файл.")
    if len(data) > MAX_BYTES:
        fail(413, "file_too_large", "Файл превышает 150 МБ.")
    # Basic magic check for JAR/ZIP/MRPACK (PK header) and EXE (MZ header)
    ext = Path(filename).suffix.lower()
    if ext in {".jar", ".zip", ".mrpack"} and not data.startswith(b"PK"):
        fail(400, "bad_archive", "Файл не является корректным ZIP/JAR архивом.")
    if ext == ".exe" and not data.startswith(b"MZ"):
        fail(400, "bad_exe", "Файл не является корректным исполняемым файлом Windows.")
    sha = hashlib.sha256(data).hexdigest()
    exp = str(expected_sha256 or "").strip().lower()
    if exp and sha != exp:
        fail(400, "sha256_mismatch", f"SHA-256 не совпал (ожидался {exp[:12]}..., получен {sha[:12]}...).")

    dest_dir = (_releases_root() / kind).resolve()
    dest_dir.mkdir(parents=True, exist_ok=True)
    stamped = f"{sha[:12]}-{filename}"
    dest = (dest_dir / stamped).resolve()
    if not str(dest).startswith(str(dest_dir) + os.sep):
        fail(400, "invalid_path", "Недопустимый путь сохранения.")
    tmp = dest.with_suffix(dest.suffix + ".tmp")
    tmp.write_bytes(data)
    os.chmod(tmp, 0o644)
    os.replace(tmp, dest)
    return dest, sha, len(data)


async def _parse_multipart_simple(request: Request) -> tuple[dict[str, str], str, bytes]:
    ctype = request.headers.get("content-type", "")
    m = re.search(r'boundary=(?:"([^"]+)"|([^;\s]+))', ctype, re.I)
    if not m:
        fail(400, "invalid_multipart", "Ожидается multipart/form-data.")
    boundary = (m.group(1) or m.group(2)).encode("latin-1")
    buf = bytearray()
    async for chunk in request.stream():
        buf.extend(chunk)
        if len(buf) > MAX_BYTES + 2 * 1024 * 1024:
            fail(413, "request_too_large", "Превышен лимит загрузки 150 МБ.")
    raw = bytes(buf)
    parts = raw.split(b"--" + boundary)
    fields: dict[str, str] = {}
    filename = ""
    file_bytes = b""
    for part in parts[1:]:
        if part.startswith(b"--"):
            break
        if part.startswith(b"\r\n"):
            part = part[2:]
        if part.endswith(b"\r\n"):
            part = part[:-2]
        sep = part.find(b"\r\n\r\n")
        if sep == -1:
            continue
        hdr_raw = part[:sep].decode("utf-8", "replace")
        body = part[sep + 4:]
        nm = re.search(r'name="([^"]+)"', hdr_raw)
        if not nm:
            continue
        key = nm.group(1)
        fn = re.search(r'filename="([^"]+)"', hdr_raw)
        if fn:
            filename = fn.group(1)
            file_bytes = body
        else:
            fields[key] = body.decode("utf-8", "replace").strip()
    return fields, filename, file_bytes


def _record_release_or_catalog(
    database,
    actor_label: str,
    kind: str,
    version: str,
    mc_version: str,
    loader_version: str,
    filename: str,
    dest: Path,
    sha: str,
    size: int,
    changelog: str,
    activate: bool,
    slug: str = "",
    title: str = "",
    required: bool = False,
    source_url: str = "",
    pack_version: str = "",
    java_min: int = 25,
    min_launcher_version: str = "",
    meta_json: str = "{}",
) -> dict[str, Any]:
    now_s = int(time.time())
    rid = uuid.uuid4().hex[:16]
    with database.transaction() as db:
        if kind in RELEASE_KINDS:
            if activate:
                db.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind=%s", (kind,))
            bsz = 2 * 1024 * 1024
            blks = []
            with dest.open("rb") as _bf:
                while True:
                    _ch = _bf.read(bsz)
                    if not _ch:
                        break
                    blks.append(hashlib.sha256(_ch).hexdigest())
            clean_meta = "{}"
            if meta_json and meta_json != "{}":
                try:
                    parsed_m = json.loads(meta_json) if isinstance(meta_json, str) else meta_json
                    if isinstance(parsed_m, dict):
                        clean_meta = json.dumps(parsed_m, ensure_ascii=False)[:8000]
                except Exception:
                    clean_meta = "{}"
            jmin = max(17, min(30, int(java_min or 25)))
            db.execute(
                """
                INSERT INTO cm_launcher_releases(
                    id, kind, version, mc_version, loader_version, filename,
                    storage_path, sha256, size_bytes, changelog, is_active, uploaded_by, created_s,
                    pack_version, java_min, min_launcher_version, block_size, block_hashes_json, meta_json
                ) VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                """,
                (rid, kind, version, mc_version, loader_version, filename, str(dest), sha, size, changelog[:2000], 1 if activate else 0, actor_label, now_s,
                 (pack_version or "")[:48], jmin, (min_launcher_version or "")[:32], bsz, json.dumps(blks), clean_meta),
            )
            return {
                "table": "releases",
                "id": rid,
                "kind": kind,
                "version": version,
                "packVersion": (pack_version or "")[:48],
                "mcVersion": mc_version,
                "loaderVersion": loader_ver if "loader_ver" in locals() else loader_version,
                "javaMin": jmin,
                "minLauncherVersion": (min_launcher_version or "")[:32],
                "file": filename,
                "sha256": sha,
                "blockSize": bsz,
                "blockCount": len(blks),
                "bytes": size,
                "active": bool(activate),
            }

        clean_slug = slug if SLUG_RE.fullmatch(slug or "") else re.sub(r"[^a-z0-9_-]+", "-", Path(filename).stem.lower()).strip("-")[:48] or rid
        clean_title = (title or Path(filename).stem)[:80]
        db.execute(
            """
            INSERT INTO cm_launcher_catalog_items(
                id, kind, slug, title, version, mc_version, filename,
                storage_path, source_url, sha256, size_bytes, required, enabled, note, created_by, created_s
            ) VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,1,%s,%s,%s)
            """,
            (rid, kind, clean_slug, clean_title, version, mc_version, filename, str(dest), source_url[:500], sha, size, 1 if required else 0, changelog[:500], actor_label, now_s),
        )
        return {
            "table": "catalog",
            "id": rid,
            "kind": kind,
            "slug": clean_slug,
            "title": clean_title,
            "version": version,
            "mcVersion": mc_version,
            "file": filename,
            "sha256": sha,
            "bytes": size,
            "required": bool(required),
            "url": f"{os.getenv('SITE_PUBLIC_URL', 'https://copimine.ru').rstrip('/')}/api/v1/launcher/catalog-file/{rid}",
        }


def _stage_server_deploy(database, actor_label: str, kind: str, release_id: str) -> dict[str, Any]:
    if kind not in {"mod", "voicechat"}:
        fail(400, "invalid_deploy_kind", "На игровой сервер ставятся только mod или voicechat.")
    with database.transaction() as db:
        rel = db.execute("SELECT * FROM cm_launcher_releases WHERE id=%s AND kind=%s", (release_id, kind)).fetchone()
        if not rel:
            fail(404, "release_not_found", "Релиз не найден.")
        src = Path(rel["storage_path"])
        if not src.is_file():
            fail(404, "file_missing", "Файл релиза отсутствует на диске.")
        actual_sha = hashlib.sha256(src.read_bytes()).hexdigest()
        if actual_sha != str(rel["sha256"]).lower():
            fail(409, "sha256_mismatch", "Контрольная сумма файла на диске не совпала с БД.")
        did = uuid.uuid4().hex[:16]
        now_s = int(time.time())
        st_dir = _staging_root()
        st_dir.mkdir(parents=True, exist_ok=True)
        manifest_path = st_dir / f"{did}.json"
        payload = {
            "deployId": did,
            "kind": kind,
            "releaseId": release_id,
            "version": rel["version"],
            "filename": rel["filename"],
            "sourcePath": str(src),
            "sha256": actual_sha,
            "targetDir": "/var/lib/copimine-fabric-test/server/mods",
            "requestedBy": actor_label,
            "createdS": now_s,
        }
        manifest_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        db.execute(
            "INSERT INTO cm_server_deploy_queue(id,kind,release_id,version,filename,sha256,staging_path,status,requested_by,created_s) "
            "VALUES(%s,%s,%s,%s,%s,%s,%s,'staged',%s,%s)",
            (did, kind, release_id, rel["version"], rel["filename"], actual_sha, str(manifest_path), actor_label, now_s),
        )
    return {
        "deployId": did,
        "status": "staged",
        "kind": kind,
        "version": rel["version"],
        "filename": rel["filename"],
        "sha256": actual_sha,
        "stagingFile": str(manifest_path),
    }


def list_public_catalog_extras(database) -> dict[str, list[dict[str, Any]]]:
    out: dict[str, list[dict[str, Any]]] = {"mods": [], "shaders": [], "resourcepacks": [], "modpacks": []}
    if database.sqlite:
        return out
    try:
        with database.transaction() as db:
            rows = db.execute(
                "SELECT * FROM cm_launcher_catalog_items WHERE enabled=1 ORDER BY required DESC, created_s DESC LIMIT 200"
            ).fetchall()
    except Exception:
        return out
    bucket_map = {"client_mod": "mods", "shader": "shaders", "resourcepack": "resourcepacks", "modpack": "modpacks"}
    for r in rows:
        bucket = bucket_map.get(r["kind"])
        if not bucket:
            continue
        out[bucket].append({
            "id": r["id"],
            "slug": r["slug"],
            "title": r["title"],
            "version": r["version"],
            "mcVersion": r["mc_version"],
            "file": r["filename"],
            "sha256": r["sha256"],
            "bytes": int(r["size_bytes"] or 0),
            "required": bool(r["required"]),
            "note": r["note"] or "",
            "url": f"{os.getenv('SITE_PUBLIC_URL', 'https://copimine.ru').rstrip('/')}/api/v1/launcher/catalog-file/{r['id']}",
        })
    return out


# ===== Public download route for curated launcher extras =====
@public_router.get("/catalog-file/{item_id}")
def download_catalog_file(item_id: str, request: Request):
    if not re.fullmatch(r"[0-9a-f]{12,32}", item_id):
        fail(400, "invalid_id", "Некорректный ID файла.")
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT * FROM cm_launcher_catalog_items WHERE id=%s AND enabled=1", (item_id,)).fetchone()
    if not row:
        fail(404, "not_found", "Файл не найден.")
    path = Path(row["storage_path"])
    if not path.is_file():
        fail(404, "file_missing", "Файл отсутствует на сервере.")
    return FileResponse(
        path,
        filename=row["filename"],
        headers={"Cache-Control": "public, max-age=3600", "ETag": f'"{row["sha256"]}"'},
    )


# ===== Agent API (/api/v1/agent/*) =====
@router.get("/status")
def agent_status(request: Request):
    tok = _auth_agent(request, "status:read")
    database = request.app.state.database
    with database.transaction() as db:
        active = db.execute(
            "SELECT id, kind, version, mc_version, loader_version, filename, sha256, size_bytes, created_s "
            "FROM cm_launcher_releases WHERE is_active=1 ORDER BY kind"
        ).fetchall()
        deploys = db.execute(
            "SELECT id, kind, version, filename, sha256, status, requested_by, created_s "
            "FROM cm_server_deploy_queue ORDER BY created_s DESC LIMIT 15"
        ).fetchall()
    return {
        "ok": True,
        "tokenName": tok["name"],
        "scopes": tok["scope_set"],
        "activeReleases": {
            r["kind"]: {
                "id": r["id"],
                "version": r["version"],
                "mcVersion": r["mc_version"],
                "loaderVersion": r["loader_version"],
                "file": r["filename"],
                "sha256": r["sha256"],
                "bytes": int(r["size_bytes"] or 0),
                "createdS": int(r["created_s"] or 0),
            }
            for r in active
        },
        "catalog": list_public_catalog_extras(database),
        "deployQueue": [dict(d) for d in deploys],
    }


@router.get("/catalog")
def agent_list_catalog(request: Request):
    _auth_agent(request, "status:read")
    return {"ok": True, "catalog": list_public_catalog_extras(request.app.state.database)}


@router.delete("/catalog/{item_id}")
def agent_delete_catalog(item_id: str, request: Request):
    tok = _auth_agent(request, "packs:publish")
    database = request.app.state.database
    with database.transaction() as db:
        row = db.execute("DELETE FROM cm_launcher_catalog_items WHERE id=%s RETURNING filename, storage_path", (item_id,)).fetchone()
        if not row:
            fail(404, "not_found", "Запись не найдена.")
    database.audit({"id": "agent:" + tok["id"], "name": tok["name"]}, "agent.catalog.delete", item_id, details={"file": row["filename"]})
    return {"ok": True, "deleted": item_id}


@router.post("/release/upload")
async def agent_upload_release(request: Request):
    database = request.app.state.database
    hdr = request.headers.get("authorization", "")
    # Pre-authenticate before streaming large body!
    _auth_agent(request, "status:read") if not hdr else None
    fields, raw_name, file_bytes = await _parse_multipart_simple(request)
    kind = str(fields.get("kind") or "mod").strip().lower()
    if kind not in ALL_KINDS:
        fail(400, "invalid_kind", f"Допустимые типы: {', '.join(sorted(ALL_KINDS))}.")
    tok = _auth_agent(request, _scope_for_kind(kind))
    throttle(database, f"agent-up:{tok['id']}", 40, 300)

    version = str(fields.get("version") or "").strip()
    if not VERSION_RE.fullmatch(version):
        fail(400, "invalid_version", "Укажи корректную версию (например 0.15.3).")
    mc_ver = str(fields.get("mcVersion") or "26.4").strip()
    if not MC_VERSION_RE.fullmatch(mc_ver):
        mc_ver = "26.4"
    loader_ver = str(fields.get("loaderVersion") or "0.20.1").strip()[:32]
    changelog = str(fields.get("changelog") or fields.get("note") or "").strip()
    activate = str(fields.get("activate") or "true").lower() not in {"0", "false", "no"}
    required = str(fields.get("required") or "false").lower() in {"1", "true", "yes"}
    target = str(fields.get("target") or "launcher").strip().lower()
    filename = _safe_filename(fields.get("filename") or raw_name, kind)

    dest, sha, size = _write_verified_bytes(kind, filename, file_bytes, fields.get("sha256", ""))
    rec = _record_release_or_catalog(
        database, f"agent:{tok['name']}", kind, version, mc_ver, loader_ver, filename, dest, sha, size,
        changelog, activate, slug=fields.get("slug", ""), title=fields.get("title", ""), required=required,
        pack_version=str(fields.get("packVersion") or "").strip(),
        java_min=int(fields.get("javaMin") or 25) if str(fields.get("javaMin") or "").isdigit() else 25,
        min_launcher_version=str(fields.get("minLauncherVersion") or "").strip(),
        meta_json=str(fields.get("meta") or "{}").strip(),
    )
    if kind in {"mod", "voicechat"} and activate:
        from .launcher import rebuild_active_mod_zip
        rebuild_active_mod_zip(database)
    staged = None
    if target in {"server", "both"} and kind in {"mod", "voicechat"}:
        _auth_agent(request, "server:deploy")
        staged = _stage_server_deploy(database, f"agent:{tok['name']}", kind, rec["id"])
    database.audit({"id": "agent:" + tok["id"], "name": tok["name"]}, "agent.release.upload", rec["id"], details={"kind": kind, "version": version, "target": target, "sha256": sha})
    return {"ok": True, "release": rec, "serverDeploy": staged}


@router.post("/release/from-url")
async def agent_release_from_url(request: Request):
    # Authenticate bearer token BEFORE parsing body so invalid/revoked probes always get 401
    raw_hdr = request.headers.get("authorization") or ""
    raw_tok = raw_hdr[7:].strip() if raw_hdr.lower().startswith("bearer ") else ""
    if not raw_tok.startswith("cmk_") or len(raw_tok) < 24:
        fail(401, "agent_auth_required", "Требуется Bearer токен агента (cmk_...).")
    with request.app.state.database.transaction() as _db:
        _trow = _db.execute(
            "SELECT id FROM cm_agent_tokens WHERE token_hash=%s AND revoked_s=0",
            (digest(raw_tok),),
        ).fetchone()
    if not _trow:
        fail(401, "agent_auth_invalid", "Токен агента недействителен или отозван.")
    try:
        data = await request.json()
        if not isinstance(data, dict):
            raise ValueError("object expected")
    except Exception:
        fail(400, "invalid_json", "Ожидается корректный JSON-объект.")
    kind = str(data.get("kind") or "mod").strip().lower()
    if kind not in ALL_KINDS:
        fail(400, "invalid_kind", f"Допустимые типы: {', '.join(sorted(ALL_KINDS))}.")
    tok = _auth_agent(request, _scope_for_kind(kind))
    target_pre = str(data.get("target") or "launcher").strip().lower()
    if target_pre in {"server", "both"} and kind in {"mod", "voicechat"}:
        _auth_agent(request, "server:deploy")
    database = request.app.state.database
    throttle(database, f"agent-url:{tok['id']}", 30, 300)

    url = _is_safe_public_https(data.get("url", ""))
    version = str(data.get("version") or "").strip()
    if not VERSION_RE.fullmatch(version):
        fail(400, "invalid_version", "Укажи корректную версию.")
    mc_ver = str(data.get("mcVersion") or "26.4").strip()
    if not MC_VERSION_RE.fullmatch(mc_ver):
        mc_ver = "26.4"
    loader_ver = str(data.get("loaderVersion") or "0.20.1").strip()[:32]
    guessed = os.path.basename(urllib.parse.urlsplit(url).path) or f"{kind}-{version}.zip"
    filename = _safe_filename(data.get("filename") or guessed, kind)
    changelog = str(data.get("changelog") or data.get("note") or "").strip()
    activate = bool(data.get("activate", True))
    required = bool(data.get("required", False))
    target = str(data.get("target") or "launcher").strip().lower()

    req = urllib.request.Request(url, headers={"User-Agent": "CopiMine-ReleaseAgent/1.0"})
    try:
        opener = urllib.request.build_opener(_SafeHttpsRedirectHandler(4))
        with opener.open(req, timeout=60) as resp:
            final_url = resp.geturl()
            _is_safe_public_https(final_url)
            buf = bytearray()
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                buf.extend(chunk)
                if len(buf) > MAX_BYTES:
                    fail(413, "file_too_large", "Файл по ссылке превышает 150 МБ.")
            file_bytes = bytes(buf)
    except Exception as exc:
        fail(502, "download_failed", f"Не удалось скачать по ссылке: {type(exc).__name__}")

    dest, sha, size = _write_verified_bytes(kind, filename, file_bytes, str(data.get("sha256") or ""))
    rec = _record_release_or_catalog(
        database, f"agent:{tok['name']}", kind, version, mc_ver, loader_ver, filename, dest, sha, size,
        changelog, activate, slug=str(data.get("slug") or ""), title=str(data.get("title") or ""), required=required, source_url=url,
        pack_version=str(data.get("packVersion") or "").strip(),
        java_min=int(data.get("javaMin") or 25) if str(data.get("javaMin") or "").isdigit() else 25,
        min_launcher_version=str(data.get("minLauncherVersion") or "").strip(),
        meta_json=json.dumps(data.get("meta"), ensure_ascii=False) if isinstance(data.get("meta"), dict) else str(data.get("meta") or "{}"),
    )
    if kind in {"mod", "voicechat"} and activate:
        from .launcher import rebuild_active_mod_zip
        rebuild_active_mod_zip(database)
    staged = None
    if target in {"server", "both"} and kind in {"mod", "voicechat"}:
        _auth_agent(request, "server:deploy")
        staged = _stage_server_deploy(database, f"agent:{tok['name']}", kind, rec["id"])
    database.audit({"id": "agent:" + tok["id"], "name": tok["name"]}, "agent.release.from_url", rec["id"], details={"kind": kind, "version": version, "target": target, "sha256": sha})
    return {"ok": True, "release": rec, "serverDeploy": staged}


@router.post("/server/deploy-stage")
async def agent_stage_deploy(request: Request):
    tok = _auth_agent(request, "server:deploy")
    data = await request.json()
    kind = str(data.get("kind") or "mod").strip().lower()
    release_id = str(data.get("releaseId") or "").strip()
    if not release_id:
        with request.app.state.database.transaction() as db:
            row = db.execute("SELECT id FROM cm_launcher_releases WHERE kind=%s AND is_active=1 LIMIT 1", (kind,)).fetchone()
            if not row:
                fail(404, "no_active_release", "Нет активного релиза этого типа.")
            release_id = row["id"]
    staged = _stage_server_deploy(request.app.state.database, f"agent:{tok['name']}", kind, release_id)
    request.app.state.database.audit({"id": "agent:" + tok["id"], "name": tok["name"]}, "agent.server.stage", staged["deployId"], details=staged)
    return {"ok": True, "deploy": staged}


@router.get("/server/deploy-queue")
def agent_deploy_queue(request: Request):
    _auth_agent(request, "status:read")
    with request.app.state.database.transaction() as db:
        rows = db.execute("SELECT * FROM cm_server_deploy_queue ORDER BY created_s DESC LIMIT 30").fetchall()
    return {"ok": True, "items": [dict(r) for r in rows]}


# ===== Owner-Only Agent Token Management (/api/v6/admin/agent-tokens) =====
@admin_router.get("/agent-tokens")
def admin_list_agent_tokens(request: Request):
    user = current_user(request)
    if user.get("role") != "owner":
        fail(403, "owner_only", "Управление токенами агента доступно только владельцу.")
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT id, name, token_prefix, scopes, created_by, created_s, last_used_s, revoked_s "
            "FROM cm_agent_tokens ORDER BY created_s DESC LIMIT 50"
        ).fetchall()
    return {"ok": True, "tokens": [dict(r) for r in rows]}


@admin_router.post("/agent-tokens")
async def admin_create_agent_token(request: Request):
    user = current_user(request)
    if user.get("role") != "owner":
        fail(403, "owner_only", "Только владелец может выпускать токены агента.")
    data = await request.json()
    name = str(data.get("name") or "").strip()[:64]
    if len(name) < 2:
        fail(400, "invalid_name", "Укажи название токена.")
    raw_scopes = data.get("scopes") if isinstance(data.get("scopes"), list) else sorted(VALID_SCOPES)
    scopes = sorted({str(s).strip() for s in raw_scopes if str(s).strip() in VALID_SCOPES})
    if not scopes:
        fail(400, "invalid_scopes", "Выбери хотя бы одно право токена.")
    raw_tok = "cmk_" + secrets.token_urlsafe(32)
    tid = uuid.uuid4().hex[:16]
    prefix = raw_tok[:12] + "…"
    now_s = int(time.time())
    with request.app.state.database.transaction() as db:
        db.execute(
            "INSERT INTO cm_agent_tokens(id,name,token_hash,token_prefix,scopes,created_by,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s)",
            (tid, name, digest(raw_tok), prefix, ",".join(scopes), user["name"], now_s),
        )
    request.app.state.database.audit(user, "agent.token.create", tid, details={"name": name, "scopes": scopes})
    return {"ok": True, "id": tid, "name": name, "token": raw_tok, "prefix": prefix, "scopes": scopes}


@admin_router.delete("/agent-tokens/{token_id}")
def admin_revoke_agent_token(token_id: str, request: Request):
    user = current_user(request)
    if user.get("role") != "owner":
        fail(403, "owner_only", "Только владелец может отзывать токены агента.")
    with request.app.state.database.transaction() as db:
        row = db.execute("UPDATE cm_agent_tokens SET revoked_s=%s WHERE id=%s AND revoked_s=0 RETURNING id", (int(time.time()), token_id)).fetchone()
        if not row:
            fail(404, "not_found", "Токен не найден или уже отозван.")
    request.app.state.database.audit(user, "agent.token.revoke", token_id)
    return {"ok": True, "revoked": token_id}
