"""24/7 Authenticated Website -> Fabric Server Console & Live Telemetry Bridge (R107).

Allows owner/admin accounts on copimine.ru to inspect live TPS/MSPT/heap/players
and dispatch server commands directly inside the Fabric process even when zero
admins or zero players are online (no fake player bot required).
"""
from __future__ import annotations

import http.client
import json
import os
import re
import time
import uuid
from typing import Any

from fastapi import APIRouter, Request

from . import native
from .security import current_user, fail, throttle

router = APIRouter(prefix="/api/v6/admin/console")

SUPREME_NAMES = frozenset({"sudokilldash9", "alvarez_227"})
# Commands restricted to owner only (never lower admin roles)
OWNER_ONLY_ROOTS = frozenset({
    "stop", "op", "deop", "save-off", "whitelist", "lp", "luckperms", "ban-ip", "pardon-ip",
})
# Commands completely forbidden from web console for host safety
FORBIDDEN_ROOTS = frozenset({"stop", "restart", "shutdown"})
SAFE_CMD_RE = re.compile(r"^[A-Za-z0-9_./:@#?,;+=\-\s\"'()\[\]{}|А-Яа-яЁё!%*<>~^]{1,320}$")


def _bridge_request(method: str, path: str, payload: dict[str, Any] | None = None) -> tuple[int, dict[str, Any]]:
    token = os.getenv("COPIMINE_SITE_BRIDGE_TOKEN", "").strip()
    if len(token) < 32:
        fail(503, "console_bridge_unavailable", "Мост игровой консоли не настроен.")
    port = int(os.getenv("COPIMINE_AC_APPEAL_PORT", "25849"))
    conn = None
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=5.0)
        headers = {
            "Authorization": "Bearer " + token,
            "Accept": "application/json",
        }
        body = None
        if payload is not None:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        conn.request(method, path, body=body, headers=headers)
        resp = conn.getresponse()
        raw = resp.read(256 * 1024)
        try:
            parsed = json.loads(raw.decode("utf-8", errors="replace")) if raw else {}
        except ValueError:
            parsed = {}
        return resp.status, parsed if isinstance(parsed, dict) else {}
    except (OSError, http.client.HTTPException):
        return 503, {"ok": False, "code": "bridge_unreachable", "message": "Сервер Fabric не отвечает на локальном мосту."}
    finally:
        if conn:
            conn.close()


def _targets_supreme_punishment(cmd: str) -> bool:
    tokens = cmd.strip().split()
    if not tokens:
        return False
    root = tokens[0].lower().lstrip("/")
    punish = {
        "ban", "ban-ip", "kick", "mute", "tempban", "freeze", "kill", "clear",
        "cmadmin", "cmod", "cmac", "cmguard", "cmgroup",
    }
    if root not in punish:
        return False
    lowered = cmd.lower()
    if root in {"cmadmin", "cmod", "cmac", "cmguard", "cmgroup"}:
        if not any(w in lowered for w in ("ban", "kick", "mute", "freeze", "punish", "jail", "clear")):
            return False
    for name in SUPREME_NAMES:
        if re.search(rf"(?<![a-z0-9_]){re.escape(name)}(?![a-z0-9_])", lowered):
            return True
    return False


@router.get("/telemetry")
def console_telemetry(request: Request):
    current_user(request, "server.monitor")
    status, data = _bridge_request("GET", "/internal/admin/telemetry")
    if status == 200 and data.get("ok"):
        return {
            "online": True,
            "bridgeMode": "direct_24x7",
            "tps": data.get("tps"),
            "mspt": data.get("mspt"),
            "playersOnline": data.get("playersOnline", 0),
            "maxPlayers": data.get("maxPlayers", 50),
            "roster": data.get("roster", []),
            "heapUsedMb": data.get("heapUsedMb"),
            "heapMaxMb": data.get("heapMaxMb"),
            "chunksLoaded": data.get("chunksLoaded"),
            "entitiesLoaded": data.get("entitiesLoaded"),
            "eventPhase": data.get("eventPhase", ""),
            "eventWave": data.get("eventWave", 0),
            "activeStills": data.get("activeStills", 0),
            "uptimeSeconds": data.get("uptimeSeconds", 0),
        }
    # Graceful fallback to existing native bridge status while server upgrades
    try:
        st = native.call("status")
        d = st.get("data", {}) if isinstance(st, dict) else {}
        players = d.get("onlinePlayers") or []
        return {
            "online": True,
            "bridgeMode": "native_fallback",
            "tps": d.get("tps"),
            "mspt": d.get("mspt"),
            "playersOnline": len(players) if isinstance(players, list) else int(d.get("playersOnline") or 0),
            "maxPlayers": int(d.get("maxPlayers") or 50),
            "roster": players if isinstance(players, list) else [],
            "heapUsedMb": d.get("heapUsedMb"),
            "heapMaxMb": d.get("heapMaxMb"),
        }
    except Exception:
        return {"online": False, "bridgeMode": "offline"}


@router.post("/exec")
async def console_exec(request: Request):
    actor = current_user(request, "players.moderate", fresh=True)
    role = str(actor.get("role") or "").lower()
    if role not in {"owner", "admin"}:
        fail(403, "console_forbidden", "Консоль сервера доступна только администраторам и владельцу.")
    throttle(request, "admin_console_exec", limit=24, window=60)

    try:
        body = await request.json()
    except Exception:
        fail(400, "invalid_json", "Некорректный JSON-запрос.")
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Ожидался объект с полем command.")

    raw_cmd = str(body.get("command") or "").strip().lstrip("/")
    if not raw_cmd or len(raw_cmd) > 320 or "\n" in raw_cmd or "\r" in raw_cmd:
        fail(400, "invalid_command", "Команда пустая или содержит недопустимые переносы строк.")
    if not SAFE_CMD_RE.match(raw_cmd):
        fail(400, "invalid_command_chars", "Команда содержит недопустимые символы.")

    root = raw_cmd.split()[0].lower()
    if root in FORBIDDEN_ROOTS:
        fail(403, "command_forbidden", "Остановка сервера выполняется только через панель деплоя / systemd.")
    if root in OWNER_ONLY_ROOTS and role != "owner":
        fail(403, "owner_only_command", f"Команда /{root} доступна только владельцу сервера.")
    if _targets_supreme_punishment(raw_cmd):
        fail(403, "supreme_admin_protected", "Высших администраторов (SudoKillDash9, Alvarez_227) нельзя наказать или заблокировать.")

    t0 = time.monotonic()
    status, resp = _bridge_request("POST", "/internal/admin/command", {
        "command": raw_cmd,
        "actor": str(actor.get("name") or "web-admin"),
        "actorRole": role,
    })
    elapsed_ms = int((time.monotonic() - t0) * 1000)

    ok = (status == 200 and resp.get("ok") is True)
    with request.app.state.database.transaction() as db:
        db.execute(
            "INSERT INTO cm_site_audit(id, actor_id, actor_name, action, target, reason, meta, created_s) "
            "VALUES(%s, %s, %s, %s, %s, %s, %s, %s)",
            (
                uuid.uuid4().hex,
                actor["id"],
                actor["name"],
                "console.exec" if ok else "console.exec.failed",
                root,
                raw_cmd[:180],
                json.dumps({"ok": ok, "status": status, "durationMs": elapsed_ms}, ensure_ascii=False),
                int(time.time()),
            ),
        )

    if not ok:
        code = str(resp.get("code") or "console_exec_failed")
        msg = str(resp.get("message") or "Сервер не выполнил команду. Убедитесь, что запущена сборка R107+.")
        fail(503 if status == 503 else 400, code, msg)

    return {
        "ok": True,
        "command": raw_cmd,
        "output": resp.get("output") or [],
        "durationMs": resp.get("durationMs", elapsed_ms),
        "onlinePlayers": resp.get("onlinePlayers", 0),
        "executedBy": actor["name"],
    }


@router.get("/history")
def console_history(request: Request):
    current_user(request, "server.monitor")
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT id, actor_name, action, target, reason, created_s "
            "FROM cm_site_audit WHERE action LIKE 'console.exec%%' ORDER BY created_s DESC LIMIT 40"
        ).fetchall()
    return {
        "items": [
            {
                "id": r["id"],
                "actor": r["actor_name"],
                "ok": r["action"] == "console.exec",
                "root": r["target"],
                "command": r["reason"],
                "at": int(r["created_s"]) * 1000,
            }
            for r in rows
        ]
    }
