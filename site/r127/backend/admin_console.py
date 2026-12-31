"""24/7 Authenticated Website -> Fabric Server Console & Live Telemetry Bridge (R107).

Allows owner/admin accounts on copimine.ru to inspect live TPS/MSPT/heap/players
and request a typed player list directly from Fabric even when zero
admins or zero players are online (no fake player bot required).
"""
from __future__ import annotations

import http.client
import json
import os
import time
import uuid
from typing import Any

from fastapi import APIRouter, Request

from . import native
from .security import current_user, fail, throttle, PERMISSIONS

router = APIRouter(prefix="/api/v6/admin/console")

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
        if not isinstance(st,dict) or st.get("ok") is False or not isinstance(st.get("data"),dict):
            return {"online":False,"bridgeMode":"offline"}
        d=st["data"]
        if not isinstance(d.get("onlinePlayers"),list) and type(d.get("playersOnline"))!=int:
            return {"online":False,"bridgeMode":"unknown"}
        players = d.get("onlinePlayers") or []
        return {
            "online": True,
            "bridgeMode": "native_fallback",
            "tps": d.get("tps"),
            "mspt": d.get("mspt"),
            "playersOnline": len(d["onlinePlayers"]) if isinstance(d.get("onlinePlayers"),list) else d["playersOnline"],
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
    throttle(request.app.state.database, f"admin_console_exec:{actor['id']}", 24, 60)

    try:
        body = await request.json()
    except Exception:
        fail(400, "invalid_json", "Некорректный JSON-запрос.")
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Ожидался объект с полем command.")

    raw_cmd = str(body.get("command") or "").strip().lstrip("/")
    if not raw_cmd or len(raw_cmd) > 320 or "\n" in raw_cmd or "\r" in raw_cmd:
        fail(400, "invalid_command", "Команда пустая или содержит недопустимые переносы строк.")

    if raw_cmd != "list":
        fail(403,"command_forbidden","Эта операция недоступна через сайт.")
    root="list"
    t0 = time.monotonic()
    status, resp = _bridge_request("POST", "/internal/admin/command", {
        "command": raw_cmd,
        "actor": str(actor.get("name") or "web-admin"),
        "actorRole": role,
    })
    elapsed_ms = int((time.monotonic() - t0) * 1000)

    ok = (status == 200 and resp.get("ok") is True)
    request.app.state.database.audit(actor,"console.exec" if ok else "console.exec.failed",root,raw_cmd,
                                     details={"ok":ok,"status":status,"durationMs":elapsed_ms})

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


def _actor_envelope(request, *, fresh):
    user=current_user(request, "players.moderate",fresh=fresh)
    role=user.get("role"); site=str(user.get("id") or "")
    try: game=str(uuid.UUID(str(user.get("minecraft_uuid") or "")))
    except (TypeError, ValueError): fail(403,"linked_admin_required","Требуется подтверждённая привязка игровой учётной записи.")
    if role not in {"owner","admin","moderator"} or not site: fail(403,"role","Нет разрешения.")
    from .owner_policy_107 import site_principal
    return user,{"siteId": site_principal(site), "actorUuid":game, "role":role}

def _typed_call(payload):
    status,r=_bridge_request("POST","/internal/admin/actions",payload)
    if status!=200 or r.get("ok") is not True:
        fail(status if status in {400,403,404,409,429,503} else 502,"game_action_unavailable",str(r.get("message") or "Игровой сервер не подтвердил операцию."))
    return r

@router.get("/actions")
def admin_action_catalog(request: Request):
    user,envelope=_actor_envelope(request,fresh=False)
    catalog=_typed_call({**envelope,"phase":"catalog"})
    catalog["operations"]=[x for x in catalog.get("operations",[]) if x.get("permission") in PERMISSIONS.get(user["role"],[])]
    return catalog

@router.post("/actions/{phase}")
async def admin_action_request(phase:str,request:Request):
    if phase not in {"prepare","apply"}: fail(404,"unknown_step","Неизвестный шаг.")
    user,envelope=_actor_envelope(request,fresh=True)
    db=request.app.state.database
    throttle(db,"web-game-action:"+user["id"],48,60)
    try: body=await request.json()
    except Exception: fail(400,"invalid_json","Ожидался JSON.")
    fields={"operation","targetUuid","value","note","confirmation"}
    if not isinstance(body,dict) or not set(body)<=fields or any(not isinstance(v,str) or len(v)>180 for v in body.values()):
        fail(400,"invalid_request","Проверьте выбранное действие и параметры.")
    op=body.get("operation","");target=body.get("targetUuid","")
    catalog=_typed_call({**envelope,"phase":"catalog"})
    authority=next((x for x in catalog.get("operations",[]) if x.get("id")==op),None)
    if not authority or not authority.get("available"): fail(403,"action_not_allowed","Операция недоступна с этой учётной записью.")
    required=authority.get("permission")
    if not required or required not in PERMISSIONS.get(user["role"],[]):fail(403,"missing_permission","Нет разрешения.")
    if target:
        try: target=str(uuid.UUID(target))
        except ValueError: fail(400,"invalid_target","Некорректная цель.")
        # Extra website hierarchy protection for accounts with no in-game OP record.
        with db.transaction() as con:
            targets=con.execute("SELECT id,role FROM cm_site_users WHERE lower(CAST(minecraft_uuid AS TEXT))=lower(%s)",(target,)).fetchall()
        ranks={"player":0,"helper":1,"junior_admin":2,"moderator":3,"admin":4,"owner":5}
        if len(targets)>1 or any(x["id"]!=user["id"] and ranks.get(x["role"],999)>=ranks[user["role"]] for x in targets):
            fail(403,"protected_target","Роль защищает эту учётную запись.")
    # No role, principal or commands accepted from the browser; service actor comes only from the verified session.
    forwarded={f:body.get(f,"") for f in fields}; forwarded["targetUuid"]=target
    if phase=="apply": db.audit(user,"console.typed.requested",op,details={"targetUuid":target})
    try: r=_typed_call({**envelope,**forwarded,"phase":phase})
    except Exception:
        if phase=="apply":db.audit(user,"console.typed.unconfirmed",op,details={"targetUuid":target})
        raise
    if phase=="apply":db.audit(user,"console.typed.applied",op,details={"targetUuid":target,"result":"confirmed"})
    return r
