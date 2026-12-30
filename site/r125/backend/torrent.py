"""CopiMine Hybrid BitTorrent (BEP-3 / BEP-19 WebSeed) & P2P Piece Swarm API.

Endpoints (all routed automatically under existing Nginx /api/v1/launcher/ rule):
  GET  /api/v1/launcher/torrents/{kind}/{filename}.torrent  — real bencoded .torrent with BEP-19 url-list (server WebSeed)
  GET  /api/v1/launcher/tracker/announce                    — private BEP-3 compact IPv4 HTTP tracker (active releases only)
  POST /api/v1/launcher/p2p/announce                        — launcher P2P piece server announce (started/completed/stopped)
  GET  /api/v1/launcher/p2p/peers                           — JSON peer list for a registered active release sha256
"""
from __future__ import annotations

import hashlib
import ipaddress
import re
import socket
import struct
import threading
import time
import urllib.parse
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Query, Request
from fastapi.responses import Response

from .security import fail, throttle

router = APIRouter(prefix="/api/v1/launcher")

DEFAULT_PIECE_LEN = 2 * 1024 * 1024  # 2 MiB (matches launcher manifest blockSize!)
PEER_TTL_S = 180
MAX_PEERS_PER_SWARM = 64
MAX_PORTS_PER_IP = 2
MAX_HASHES_PER_ANNOUNCE = 16
CGNAT_NET = ipaddress.ip_network("100.64.0.0/10")
PUBLIC_ORIGIN = "https://copimine.ru"
SAFE_FILENAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._+-]{1,120}$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
VALID_KINDS = {"launcher", "mod", "voicechat"}

_LOCK = threading.Lock()
_TORRENT_CACHE: dict[str, tuple[bytes, str]] = {}  # key -> (torrent_bytes, info_hash_hex)
_TRACKER_PEERS: dict[bytes, dict[tuple[str, int], dict[str, Any]]] = {}  # info_hash_20 -> {(ip,port): rec}
_P2P_PEERS: dict[str, dict[tuple[str, int], dict[str, Any]]] = {}  # sha256_hex -> {(ip,port): rec}


def bencode(val: Any) -> bytes:
    if isinstance(val, bool):
        return b"i1e" if val else b"i0e"
    if isinstance(val, int):
        return f"i{val}e".encode("ascii")
    if isinstance(val, bytes):
        return f"{len(val)}:".encode("ascii") + val
    if isinstance(val, str):
        raw = val.encode("utf-8")
        return f"{len(raw)}:".encode("ascii") + raw
    if isinstance(val, (list, tuple)):
        return b"l" + b"".join(bencode(x) for x in val) + b"e"
    if isinstance(val, dict):
        items = []
        for k in sorted(val.keys(), key=lambda x: x.encode("utf-8") if isinstance(x, str) else x):
            kb = k if isinstance(k, bytes) else str(k).encode("utf-8")
            items.append(bencode(kb) + bencode(val[k]))
        return b"d" + b"".join(items) + b"e"
    raise TypeError(f"Unsupported bencode type: {type(val)}")


def _client_ip(request: Request) -> str:
    xf = (request.headers.get("x-real-ip") or "").strip()
    if not xf:
        xff = (request.headers.get("x-forwarded-for") or "").strip()
        if xff:
            xf = xff.split(",")[0].strip()
    if not xf and request.client:
        xf = request.client.host
    try:
        ip_obj = ipaddress.ip_address(xf)
        if isinstance(ip_obj, ipaddress.IPv6Address) and ip_obj.ipv4_mapped:
            return str(ip_obj.ipv4_mapped)
        return str(ip_obj)
    except ValueError:
        return ""


def _build_torrent_for_release(row: dict[str, Any]) -> tuple[bytes, str] | None:
    kind = str(row.get("kind") or "")
    filename = str(row.get("filename") or "")
    sha256 = str(row.get("sha256") or "").lower()
    spath = Path(str(row.get("storage_path") or ""))
    if kind not in VALID_KINDS or not SAFE_FILENAME_RE.fullmatch(filename) or not spath.is_file():
        return None
    piece_len = int(row.get("block_size") or 0) or DEFAULT_PIECE_LEN
    ckey = f"{row.get('id')}:{sha256}:{piece_len}"
    with _LOCK:
        hit = _TORRENT_CACHE.get(ckey)
        if hit:
            return hit

    pieces_sha1 = bytearray()
    total_len = 0
    with spath.open("rb") as f:
        while True:
            chunk = f.read(piece_len)
            if not chunk:
                break
            total_len += len(chunk)
            pieces_sha1.extend(hashlib.sha1(chunk).digest())

    info = {
        "length": total_len,
        "name": filename,
        "piece length": piece_len,
        "pieces": bytes(pieces_sha1),
        "private": 1,
    }
    info_b = bencode(info)
    info_hash_hex = hashlib.sha1(info_b).hexdigest()
    webseed_url = f"{PUBLIC_ORIGIN}/api/v1/launcher/files/{kind}/{filename}"
    meta = {
        "announce": f"{PUBLIC_ORIGIN}/api/v1/launcher/tracker/announce",
        "comment": f"CopiMine {kind} {row.get('version', '')}",
        "created by": "CopiMine-ReleaseServer/2.3",
        "creation date": int(row.get("created_s") or time.time()),
        "info": info,
        "url-list": [webseed_url],
    }
    raw = bencode(meta)
    with _LOCK:
        if len(_TORRENT_CACHE) > 64:
            _TORRENT_CACHE.clear()
        _TORRENT_CACHE[ckey] = (raw, info_hash_hex)
    return raw, info_hash_hex


def enrich_manifest_release(row: dict[str, Any], out: dict[str, Any]) -> None:
    """Attach .torrent URL and infoHash metadata (kept out of player UI)."""
    built = _build_torrent_for_release(row)
    if not built:
        return
    _raw, ih = built
    kind = str(row.get("kind") or "")
    filename = str(row.get("filename") or "")
    out["infoHash"] = ih
    out["torrentUrl"] = f"{PUBLIC_ORIGIN}/api/v1/launcher/torrents/{kind}/{filename}.torrent"


def _is_routable_peer_ip(ip_str: str) -> bool:
    try:
        ip_obj = ipaddress.ip_address(ip_str)
    except ValueError:
        return False
    if isinstance(ip_obj, ipaddress.IPv6Address) and ip_obj.ipv4_mapped:
        ip_obj = ip_obj.ipv4_mapped
    if (
        ip_obj.is_loopback
        or ip_obj.is_private
        or ip_obj.is_link_local
        or ip_obj.is_multicast
        or ip_obj.is_reserved
        or ip_obj.is_unspecified
    ):
        return False
    if isinstance(ip_obj, ipaddress.IPv4Address) and ip_obj in CGNAT_NET:
        return False
    return True


def _prune_dict(bucket: dict[tuple[str, int], dict[str, Any]], now_s: float) -> None:
    dead = [k for k, v in bucket.items() if now_s - v.get("ts", 0) > PEER_TTL_S]
    for k in dead:
        bucket.pop(k, None)
    if len(bucket) > MAX_PEERS_PER_SWARM:
        oldest = sorted(bucket.items(), key=lambda kv: kv[1].get("ts", 0))[: len(bucket) - MAX_PEERS_PER_SWARM]
        for k, _ in oldest:
            bucket.pop(k, None)


def _active_release_maps(database) -> tuple[dict[bytes, str], set[str]]:
    ih_map: dict[bytes, str] = {}
    sha_set: set[str] = set()
    with database.transaction() as db:
        rows = db.execute("SELECT * FROM cm_launcher_releases WHERE is_active=1").fetchall()
    for r in rows:
        d = dict(r)
        sha = str(d.get("sha256") or "").lower()
        if SHA256_RE.fullmatch(sha):
            sha_set.add(sha)
        built = _build_torrent_for_release(d)
        if built:
            ih_map[bytes.fromhex(built[1])] = sha
    return ih_map, sha_set


@router.get("/torrents/{kind}/{filename_torrent}")
def get_torrent_file(kind: str, filename_torrent: str, request: Request):
    if kind not in VALID_KINDS or not filename_torrent.endswith(".torrent"):
        fail(404, "not_found", "Торрент-файл не найден.")
    filename = filename_torrent[: -len(".torrent")]
    if not SAFE_FILENAME_RE.fullmatch(filename):
        fail(404, "not_found", "Торрент-файл не найден.")
    with request.app.state.database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_launcher_releases WHERE kind=%s AND filename=%s AND is_active=1 ORDER BY created_s DESC LIMIT 1",
            (kind, filename),
        ).fetchone()
    if not row:
        fail(404, "not_found", "Релиз не найден.")
    built = _build_torrent_for_release(dict(row))
    if not built:
        fail(404, "not_found", "Файл релиза отсутствует.")
    raw, ih = built
    return Response(
        raw,
        media_type="application/x-bittorrent",
        headers={
            "Content-Disposition": f'attachment; filename="{filename}.torrent"',
            "Cache-Control": "public, max-age=3600",
            "Cross-Origin-Resource-Policy": "cross-origin",
            "X-Info-Hash": ih,
        },
    )


@router.get("/tracker/announce")
def tracker_announce(request: Request):
    """BEP-3 compact IPv4 HTTP tracker restricted strictly to CopiMine active release info-hashes."""
    database = request.app.state.database
    ip = _client_ip(request)
    throttle(database, "tr-ann:" + (ip or "x"), 120, 300)
    raw_qs = request.url.query
    parsed = urllib.parse.parse_qs(raw_qs, keep_blank_values=True, encoding="latin-1")
    ih_str = (parsed.get("info_hash") or [""])[0]
    info_hash = ih_str.encode("latin-1")
    if len(info_hash) != 20:
        return Response(bencode({"failure reason": "invalid info_hash"}), media_type="text/plain")
    try:
        port = int((parsed.get("port") or ["0"])[0])
        left = int((parsed.get("left") or ["0"])[0])
    except ValueError:
        return Response(bencode({"failure reason": "invalid port/left"}), media_type="text/plain")
    event = (parsed.get("event") or [""])[0]

    ih_map, _ = _active_release_maps(database)
    if info_hash not in ih_map:
        return Response(bencode({"failure reason": "unknown swarm"}), media_type="text/plain")

    now_s = time.time()
    caller_key = (ip, port)
    with _LOCK:
        bucket = _TRACKER_PEERS.setdefault(info_hash, {})
        _prune_dict(bucket, now_s)
        if event == "stopped":
            bucket.pop(caller_key, None)
        elif ip and _is_routable_peer_ip(ip) and 1024 <= port <= 65535:
            # Cap ports per IP to prevent single-IP swarm poisoning
            ip_ports = [k for k in bucket if k[0] == ip and k != caller_key]
            if len(ip_ports) >= MAX_PORTS_PER_IP:
                bucket.pop(ip_ports[0], None)
            bucket[caller_key] = {"ts": now_s, "left": max(0, left)}
        complete = sum(1 for v in bucket.values() if v.get("left", 1) == 0)
        incomplete = len(bucket) - complete
        compact = bytearray()
        for (pip, pport), _rec in bucket.items():
            if (pip, pport) == caller_key:
                continue
            try:
                compact.extend(socket.inet_aton(pip))
                compact.extend(struct.pack("!H", pport))
            except OSError:
                continue
    return Response(
        bencode({"interval": 60, "complete": complete, "incomplete": incomplete, "peers": bytes(compact)}),
        media_type="text/plain",
        headers={"Cache-Control": "no-store"},
    )


@router.post("/p2p/announce")
async def p2p_announce(request: Request):
    """Launcher JSON P2P piece-server announce (restricted to active CopiMine release hashes)."""
    database = request.app.state.database
    ip = _client_ip(request)
    throttle(database, "p2p-ann:" + (ip or "x"), 120, 300)
    try:
        data = await request.json()
        if not isinstance(data, dict):
            raise ValueError("object expected")
    except Exception:
        fail(400, "invalid_json", "Ожидается JSON-объект.")
    try:
        port = int(data.get("port") or 0)
    except (TypeError, ValueError):
        return {"ok": False, "reason": "invalid_port"}
    event = str(data.get("event") or "started").strip().lower()
    raw_hashes = data.get("sha256s") or ([] if not data.get("sha256") else [data.get("sha256")])
    if not isinstance(raw_hashes, list):
        raw_hashes = []
    hashes = [
        str(h or "").strip().lower()
        for h in raw_hashes[:MAX_HASHES_PER_ANNOUNCE]
        if SHA256_RE.fullmatch(str(h or "").strip().lower())
    ]
    if not (1024 <= port <= 65535) or not ip:
        return {"ok": False, "reason": "invalid_endpoint"}
    if not _is_routable_peer_ip(ip):
        # Never advertise loopback/private/CGNAT/link-local peers into public player swarms (anti-SSRF!)
        return {"ok": False, "reason": "non_public_peer_ip"}
    _, active_shas = _active_release_maps(database)
    valid = [h for h in hashes if h in active_shas]
    now_s = time.time()
    key = (ip, port)
    with _LOCK:
        if event == "stopped":
            targets = hashes if hashes else list(_P2P_PEERS.keys())
            for h in targets:
                if h in _P2P_PEERS:
                    _P2P_PEERS[h].pop(key, None)
        else:
            for h in valid:
                bucket = _P2P_PEERS.setdefault(h, {})
                _prune_dict(bucket, now_s)
                ip_ports = [k for k in bucket if k[0] == ip and k != key]
                if len(ip_ports) >= MAX_PORTS_PER_IP:
                    bucket.pop(ip_ports[0], None)
                bucket[key] = {"ts": now_s, "seed": event == "completed" or bool(data.get("seed", True))}
    return {"ok": True, "registered": len(valid), "ttlSeconds": PEER_TTL_S}


@router.get("/p2p/peers")
def p2p_peers(request: Request, sha256: str = Query(..., min_length=64, max_length=64)):
    """Return active reachable P2P piece-server peers for a given active release sha256."""
    database = request.app.state.database
    ip = _client_ip(request)
    throttle(database, "p2p-get:" + (ip or "x"), 120, 300)
    h = sha256.strip().lower()
    if not SHA256_RE.fullmatch(h):
        fail(400, "invalid_sha256", "Некорректный SHA-256.")
    self_port = 0
    try:
        self_port = int(request.query_params.get("selfPort") or 0)
    except ValueError:
        self_port = 0
    now_s = time.time()
    with _LOCK:
        bucket = _P2P_PEERS.setdefault(h, {})
        _prune_dict(bucket, now_s)
        peers = [
            {"ip": pip, "port": pport, "seed": bool(rec.get("seed"))}
            for (pip, pport), rec in bucket.items()
            if not (pip == ip and self_port and pport == self_port) and _is_routable_peer_ip(pip)
        ][:24]
    return {"ok": True, "sha256": h, "peers": peers, "count": len(peers)}
