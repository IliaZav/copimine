"""Authenticated, bounded live operations over the existing typed Fabric adapter."""
import asyncio
from collections import Counter
import hashlib
import json
import logging
import math
import re
from threading import Lock
import time
import uuid

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import StreamingResponse
from starlette.background import BackgroundTask
from starlette.concurrency import run_in_threadpool
from . import native
from .domain import game_target, require_json_object, safe_reason
from .security import PERMISSIONS, current_user, fail, throttle

router = APIRouter(prefix="/api/v6/admin/live")
log = logging.getLogger(__name__)
ACTIONS = ("heal", "feed", "kick")
PREFIX = "admin.live."
STATES = {"PENDING": "pending", "COMMITTED": "done", "REJECTED": "error", "UNCERTAIN": "unknown"}
REJECTIONS = {"player_not_authenticated", "player_offline", "operator_protected",
              "player_inactive", "idempotency_conflict", "unsupported_action"}
SAMPLE_SECONDS, LEASE_SECONDS, HEARTBEAT_SECONDS = 1.25, 90, 8


class Streams:
    def __init__(self):
        self.lock, self.counts = Lock(), Counter()
        self.total = 0

    def open(self, who):
        with self.lock:
            if self.total >= 24 or self.counts[who] >= 3:
                fail(429, "live_connections_limit", "Слишком много окон мониторинга.")
            self.total += 1
            self.counts[who] += 1
        released = False

        def release():
            nonlocal released
            with self.lock:
                if not released:
                    released = True
                    self.total -= 1
                    self.counts[who] -= 1
                    if not self.counts[who]:
                        del self.counts[who]

        return release


def text(value, pattern):
    return value if isinstance(value, str) and re.fullmatch(pattern, value) else ""


def count(value):
    return min(max(value, 0), 99999) if type(value) is int else None


def metric(value, upper):
    return round(value, 2) if type(value) in (float, int) and 0 <= value <= upper and math.isfinite(value) else None


def roster(health):
    players, source = {}, health.get("onlinePlayers")
    if health.get("ready") is not True or not isinstance(source, list):
        return []
    for item in source[:64]:
        if isinstance(item, dict):
            name = text(item.get("name"), r"[A-Za-z0-9_]{1,32}")
            uid = native.canonical_uuid(item.get("uuid", ""))
            if name and uid:
                players[uid] = {"uuid": uid, "name": name}
    return sorted(players.values(), key=lambda row: (row["name"].casefold(), row["uuid"]))


def capabilities(game, health):
    advertised = health.get("actions")
    return [a for a in ACTIONS if a in native.ACTIONS and a in advertised] if (
        game.native and health.get("ready") is True and isinstance(advertised, list)
    ) else []


def summary(row):
    view = json.loads(row["result"])
    status = STATES.get(row["status"], "unknown")
    if status == "pending" and row["created_s"] + 45 < time.time():
        status = "unknown"  # Never auto-resend an unacknowledged operation.
    return {"id": row["key"].removeprefix("live:"), "kind": row["operation"].removeprefix(PREFIX),
            "target": text(view.get("target"), r"[A-Za-z0-9_]{1,32}"), "status": status,
            "at": row["created_s"], "code": text(view.get("code"), r"[a-z0-9_]{1,40}")}


def sample(request, actor, token_hash):
    database, game = request.app.state.database, request.app.state.game
    now = int(time.time())
    with database.transaction() as con:
        auth = con.execute(
            "SELECT u.role FROM cm_site_sessions s JOIN cm_site_users u ON u.id=s.user_id "
            "WHERE s.token_hash=%s AND s.user_id=%s AND s.revoked_s=0 AND s.expires_s>%s "
            "AND u.enabled=1 AND (u.blocked_until_s=0 OR u.blocked_until_s<=%s)",
            (token_hash, actor, now, now),
        ).fetchone()
        if not auth or "server.monitor" not in PERMISSIONS.get(auth["role"], []):
            return None
        actions = con.execute(
            "SELECT key,operation,status,result,created_s FROM cm_site_receipts "
            "WHERE actor_id=%s AND operation IN (%s,%s,%s) AND created_s>=%s "
            "ORDER BY created_s DESC,key DESC LIMIT 12", (actor, *(PREFIX+x for x in ACTIONS), now-604800),
        ).fetchall()
    data = game.health() if game.native else {}
    online, ready = data.get("online") is True, data.get("ready") is True
    event = data.get("event") if ready else None
    return {"gameOnline": online, "ready": ready, "online": count(data.get("players")) if online else None,
            "maxPlayers": count(data.get("maxPlayers")) if online else None,
            "tps": metric(data.get("tps"), 40) if ready else None, "mspt": metric(data.get("mspt"), 60000) if ready else None,
            "build": text(data.get("build"), r"[A-Za-z0-9._+\-]{1,48}"), "roster": roster(data),
            "event": {"active": event.get("active") is True, "wave": count(event.get("wave")),
                      "phase": text(event.get("phase"), r"[A-Za-z0-9_ -]{1,48}")} if isinstance(event, dict) else None,
            "capabilities": capabilities(game, data) if "players.moderate" in PERMISSIONS[auth["role"]] else [],
            "actions": [summary(row) for row in actions]}


def frame(kind, value):
    body = ("event: " + kind + "\ndata: " + json.dumps(value, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
            + "\n\n").encode()
    if len(body) > 16384:
        raise ValueError("Admin live frame too large")
    return body


@router.get("")
async def live(request: Request):
    actor = current_user(request, "server.monitor")
    origin = request.headers.get("origin")
    if (origin and origin != request.app.state.settings.public_url.rstrip("/")) or request.headers.get("sec-fetch-site") == "cross-site":
        fail(403, "origin", "Панель доступна только с адреса CopiMine.")
    aid, token_hash = actor["id"], request.state.session["token_hash"]
    await run_in_threadpool(throttle, request.app.state.database, "admin-live-stream:" + aid, 24, 60)
    gate = getattr(request.app.state, "live_admin_streams", None)
    if gate is None:
        gate = request.app.state.live_admin_streams = Streams()
    release = gate.open(aid)

    async def stream():
        ends, last, heartbeat = time.monotonic() + LEASE_SECONDS, None, 0
        try:
            while time.monotonic() < ends and not await request.is_disconnected():
                value = await run_in_threadpool(sample, request, aid, token_hash)
                if value is None:
                    yield frame("revoked", {})
                    return
                now, observed = time.monotonic(), int(time.time() * 1000)
                if value != last:
                    yield frame("snapshot", {**value, "observedAt": observed})
                    last, heartbeat = value, now
                elif now - heartbeat >= HEARTBEAT_SECONDS:
                    yield frame("heartbeat", {"observedAt": observed})
                    heartbeat = now
                await asyncio.sleep(SAMPLE_SECONDS)
            yield frame("rotate", {})
        except Exception as error:
            log.warning("Admin live snapshot unavailable (%s)", type(error).__name__)
            yield frame("unavailable", {})
        finally:
            release()

    return StreamingResponse(stream(), media_type="text/event-stream", background=BackgroundTask(release),
                             headers={"Cache-Control": "no-store", "X-Accel-Buffering": "no"})


def receipt(con, actor, key):
    return con.execute("SELECT key,operation,status,result,created_s,fingerprint FROM cm_site_receipts "
                       "WHERE actor_id=%s AND key=%s", (actor["id"], key)).fetchone()


def replay(row, operation, fingerprint):
    if row["operation"] != operation or row["fingerprint"] != fingerprint:
        fail(409, "idempotency_conflict", "Этот номер уже использован для другого действия.")
    return {"action": summary(row)}


def reserve(request, actor, key, kind, player, reason, confirm):
    database, game = request.app.state.database, request.app.state.game
    throttle(database, "admin-live-action:" + actor["id"], 12, 60)
    operation = PREFIX + kind
    fingerprint = hashlib.sha256(json.dumps([kind, player, reason, confirm], separators=(",", ":")).encode()).hexdigest()
    with database.transaction() as con:
        old = receipt(con, actor, key)
    if old:
        return None, replay(old, operation, fingerprint)
    if not game.native:
        fail(503, "site_bridge_unavailable", "Игровой мост Fabric недоступен.")
    health = game.health(detailed=True)
    if kind not in capabilities(game, health):
        fail(409, "unsupported_action", "Игровой мост сейчас не принимает это действие.")
    target = next((p for p in roster(health) if p["uuid"] == player), None)
    if not target:
        fail(409, "player_offline", "Игрок больше не виден в игровом онлайне.")
    if kind == "kick" and confirm != target["name"]:
        fail(400, "confirmation_required", "Для отключения игрока введи его игровой ник.")
    checked = game_target(request, player, mutation=True)
    if checked.get("uuid") != player:
        fail(409, "game_link_mismatch", "Игровая привязка изменилась. Выбери игрока заново.")
    with database.transaction() as con:
        claimed = con.execute(
            "INSERT INTO cm_site_receipts(actor_id,key,operation,fingerprint,status,result,created_s) "
            "VALUES(%s,%s,%s,%s,'PENDING',%s,%s) ON CONFLICT(actor_id,key) DO NOTHING RETURNING actor_id",
            (actor["id"], key, operation, fingerprint, json.dumps({"target": target["name"]}), int(time.time())),
        ).fetchone()
        if not claimed:
            return None, replay(receipt(con, actor, key), operation, fingerprint)
    return {**target, "reason": reason}, None


def finish(database, actor, key, kind, target, status, code):
    with database.transaction() as con:
        row = con.execute("UPDATE cm_site_receipts SET status=%s,result=%s WHERE actor_id=%s AND key=%s "
                          "AND operation=%s AND status='PENDING'",
                          (status, json.dumps({"target": target["name"], "code": code}), actor["id"], key, PREFIX+kind))
        if row.rowcount != 1:
            raise RuntimeError("Missing or settled admin operation receipt")
        con.execute("INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) "
                    "VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",
                    (uuid.uuid4().hex, actor["id"], actor["name"], "game." + kind +
                     ("" if status == "COMMITTED" else "." + STATES[status]), target["name"], target["reason"],
                     json.dumps({"requestId": key.removeprefix("live:"), "origin": "admin-live", "status": STATES[status]}),
                     int(time.time())))
        return {"action": summary(receipt(con, actor, key))}


@router.post("/actions")
async def action(request: Request):
    current_user(request, "server.monitor")
    actor = current_user(request, "players.moderate", fresh=True)
    data = await require_json_object(request)  # Middleware checks origin and CSRF independently.
    kind = data.get("action")
    if not isinstance(kind, str) or kind not in ACTIONS or set(data) - {"action", "player", "reason", "key", "confirm"}:
        fail(400, "unsupported_action", "Поддерживаются только подтверждённые операции обслуживания.")
    player, key = native.canonical_uuid(data.get("player", "")), text(data.get("key"), r"[a-f0-9]{32}")
    if not player or not key or not isinstance(data.get("reason"), str):
        fail(400, "invalid_action", "Проверь игрока, причину и номер операции.")
    confirm = text(data.get("confirm"), r"[A-Za-z0-9_]{1,32}") if kind == "kick" else ""
    key = "live:" + key
    target, old = await run_in_threadpool(reserve, request, actor, key, kind, player, safe_reason(data["reason"]), confirm)
    if old:
        return old
    status, code = "UNCERTAIN", "unconfirmed"
    try:
        # Keep the existing typed adapter and UUID/hierarchy checks; no command string.
        result = await run_in_threadpool(request.app.state.game.rpc, kind, actor,
                                         {"uuid": target["uuid"], "player": target["name"], "reason": target["reason"]}, key)
        if isinstance(result, dict) and result.get("ok") is True:
            status, code = "COMMITTED", ""
    except HTTPException as error:
        detail = error.detail if isinstance(error.detail, dict) else {}
        candidate = detail.get("code")
        if isinstance(candidate, str) and candidate in REJECTIONS:
            status, code = "REJECTED", candidate
    except Exception as error:
        log.warning("Admin live action unconfirmed (%s)", type(error).__name__)
    return await run_in_threadpool(finish, request.app.state.database, actor, key, kind, target, status, code)
