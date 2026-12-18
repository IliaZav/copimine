"""Typed website client for the loopback Fabric bridge. No RCON or redirects."""
import http.client
import json
import os
import re
import socket
import struct
import uuid

from .security import fail

ACTIONS = frozenset({"heal", "feed", "kick"})
ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
MC_NAME = re.compile(r"[A-Za-z0-9_]{1,32}\Z")
MESSAGES = {
    "player_not_authenticated": "Зайдите на CopiMine под указанным ником и войдите в игре через /login. Затем запросите код снова.",
    "player_offline": "Для этого действия игрок должен быть на сервере и войти в игру.",
    "operator_protected": "Игровой оператор защищён: действие доступно только в игровой консоли.",
    "player_inactive": "Игрок сейчас не может принять действие.",
    "link_rate": "Код уже отправлялся этому нику. Подождите 15 секунд.",
    "site_bridge_busy": "Игра ещё не подтвердила запрос. Проверьте состояние и повторите.",
    "idempotency_conflict": "Этот номер уже использован для другого действия.",
    "unsupported_action": "Это действие пока доступно только в игре.",
}


def native_enabled():
    return os.getenv("COPIMINE_SITE_RUNTIME", "").lower() == "fabric"


def _number_port(name, default):
    port = int(os.getenv(name, str(default)))
    if not 1 <= port <= 65535:
        raise ValueError("Invalid local port")
    return port


def call(path, payload=None):
    if path not in {"status", "link", "inventory", "action"}:
        raise ValueError("Unknown typed native operation")
    token = os.getenv("COPIMINE_SITE_BRIDGE_TOKEN", "")
    if not re.fullmatch(r"[A-Za-z0-9._~+/-]{32,160}", token):
        fail(503, "site_bridge_unavailable", "Игровой мост пока недоступен.")
    conn = None
    status, envelope = 503, {}
    try:
        conn = http.client.HTTPConnection("127.0.0.1", _number_port("COPIMINE_SITE_BRIDGE_PORT", 25845), timeout=1.9)
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8") if payload is not None else None
        headers = {"Authorization": "Bearer " + token, "Accept": "application/json"}
        if body is not None:
            headers["Content-Type"] = "application/json"
        conn.request("GET" if body is None else "POST", "/api/v1/site/" + path, body=body, headers=headers)
        response = conn.getresponse()
        status = response.status
        raw = response.read(256 * 1024 + 1)
        if len(raw) > 256 * 1024:
            raise ValueError("Oversized game response")
        envelope = json.loads(raw)
    except (OSError, ValueError, UnicodeError, http.client.HTTPException):
        status, envelope = 503, {}
    finally:
        if conn:
            conn.close()
    if isinstance(envelope, dict) and status == 200 and envelope.get("ok") is True and isinstance(envelope.get("data"), dict):
        return envelope
    code = envelope.get("code", "") if isinstance(envelope, dict) else ""
    if code not in MESSAGES or status not in {400,403,404,409,429,503}:
        fail(503, "site_bridge_unavailable", "Игровой мост не подтвердил операцию.")
    fail(status, code, MESSAGES[code])


def canonical_uuid(value):
    try:
        return str(uuid.UUID(str(value)))
    except (ValueError, AttributeError, TypeError):
        return ""


def _varint(value):
    out = bytearray()
    while value >= 128:
        out.append((value & 127) | 128)
        value >>= 7
    out.append(value)
    return bytes(out)


def _exact(conn, count):
    out = bytearray()
    while len(out) < count:
        block = conn.recv(count - len(out))
        if not block:
            raise OSError("Truncated server status")
        out.extend(block)
    return bytes(out)


def _read_int(read):
    value = 0
    for bit in (0, 7, 14, 21, 28):
        byte = read(1)[0]
        value |= (byte & 127) << bit
        if not byte & 128:
            return value
    raise ValueError("Invalid status varint")


def vanilla_status():
    """Read only the official server-list ping, never infer player counts from TCP reachability."""
    from io import BytesIO
    try:
        port = _number_port("MC_PORT", 25565)
        # Standard status ping works independent of the exact gameplay protocol version.
        host = b"localhost"
        hello = b"\x00" + _varint(1) + _varint(len(host)) + host + struct.pack(">H", port) + b"\x01"
        with socket.create_connection(("127.0.0.1", port), timeout=.65) as conn:
            conn.settimeout(.65)
            conn.sendall(_varint(len(hello)) + hello + b"\x01\x00")
            length = _read_int(lambda n: _exact(conn, n))
            if not 1 <= length <= 65536:
                return None
            packet = BytesIO(_exact(conn, length))
            if _read_int(packet.read) != 0:
                return None
            size = _read_int(packet.read)
            raw = packet.read(size)
        if len(raw) != size:
            return None
        body = json.loads(raw)
        version = str(body["version"]["name"])[:48]
        online = int(body["players"]["online"])
        maximum = int(body["players"]["max"])
        if not version or not 0 <= online <= 10000 or not 1 <= maximum <= 10000:
            return None
        return {"version": version, "players": online, "maxPlayers": maximum}
    except (OSError, KeyError, ValueError, TypeError, IndexError, UnicodeError):
        return None
