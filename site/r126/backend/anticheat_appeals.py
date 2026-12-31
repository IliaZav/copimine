"""Opt-in Auto-Ban Appeal API and Admin Review for CopiMine Anti-Cheat (R106)."""
from __future__ import annotations

import http.client
import json
import os
import re
import time
import uuid
from typing import Any

from fastapi import APIRouter, Request

from .security import current_user, fail, throttle

router = APIRouter(prefix="/api/v6/support/anticheat")
admin_router = APIRouter(prefix="/api/v6/admin/anticheat")

APPEAL_CODE_RE = re.compile(r"^CM-AC-[A-Z0-9]{6}$")
_SCHEMA_READY = False


def ensure_schema(database) -> None:
    global _SCHEMA_READY
    if _SCHEMA_READY:
        return
    with database.transaction() as db:
        db.execute(
            """
            CREATE TABLE IF NOT EXISTS cm_anticheat_appeals (
                id TEXT PRIMARY KEY,
                appeal_code TEXT UNIQUE NOT NULL,
                user_id TEXT NOT NULL,
                player_name TEXT NOT NULL,
                player_uuid TEXT NOT NULL DEFAULT '',
                comment TEXT NOT NULL,
                consent_transfer_data INTEGER NOT NULL,
                consent_at_s INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                dossier_json TEXT NOT NULL DEFAULT '{}',
                admin_actor TEXT NOT NULL DEFAULT '',
                admin_note TEXT NOT NULL DEFAULT '',
                decided_at_s INTEGER NOT NULL DEFAULT 0,
                created_at_s INTEGER NOT NULL
            )
            """
        )
    _SCHEMA_READY = True


def _bridge_call(path: str, payload: dict[str, Any] | None = None, method: str = "POST") -> tuple[int, dict[str, Any]]:
    token = os.getenv("COPIMINE_SITE_BRIDGE_TOKEN", "").strip()
    if len(token) < 32:
        fail(503, "appeal_bridge_unavailable", "Мост игрового сервера для апелляций временно недоступен.")
    port = int(os.getenv("COPIMINE_AC_APPEAL_PORT", "25849"))
    conn = None
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=3.5)
        headers = {
            "Authorization": f"Bearer {token}",
            "Accept": "application/json",
        }
        body = None
        if payload is not None:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        conn.request(method, path, body=body, headers=headers)
        resp = conn.getresponse()
        raw = resp.read(512 * 1024 + 1)
        if len(raw) > 512 * 1024:
            fail(502, "appeal_dossier_too_large", "Ответ сервера превысил допустимый размер.")
        data = json.loads(raw.decode("utf-8", errors="replace"))
        return resp.status, data if isinstance(data, dict) else {}
    except (OSError, ValueError, http.client.HTTPException):
        fail(503, "appeal_bridge_unavailable", "Игровой сервер сейчас не отвечает на запрос досье. Попробуйте чуть позже.")
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass


def _serialize_row(row: Any, include_dossier: bool = False) -> dict[str, Any]:
    dossier: dict[str, Any] = {}
    try:
        parsed = json.loads(row["dossier_json"] or "{}")
        if isinstance(parsed, dict):
            dossier = parsed
    except Exception:
        dossier = {}
    item: dict[str, Any] = {
        "id": row["id"],
        "appealCode": row["appeal_code"],
        "userId": row["user_id"],
        "playerName": row["player_name"],
        "playerUuid": row["player_uuid"],
        "comment": row["comment"],
        "consentTransferData": bool(row["consent_transfer_data"]),
        "consentAt": int(row["consent_at_s"] or 0) * 1000,
        "status": row["status"],
        "ruleCode": str(dossier.get("ruleCode") or ""),
        "banReason": str(dossier.get("reason") or ""),
        "vlSummary": str(dossier.get("vlSummary") or ""),
        "source": str(dossier.get("source") or "server"),
        "grimRecent5m": int(dossier.get("grimRecent5m") or 0),
        "launcherVersion": str(dossier.get("launcherVersion") or ""),
        "recentFlagsCount": len(dossier.get("recentFlags") or []),
        "reportedModsCount": len(dossier.get("reportedMods") or []),
        "findingsCount": len(dossier.get("reportedFindings") or dossier.get("findings") or []),
        "timelinePoints": len(dossier.get("behaviorTimeline60s") or []),
        "adminActor": row["admin_actor"] or "",
        "adminNote": row["admin_note"] or "",
        "decidedAt": int(row["decided_at_s"] or 0) * 1000 if row["decided_at_s"] else 0,
        "createdAt": int(row["created_at_s"] or 0) * 1000,
    }
    if include_dossier:
        item["dossier"] = dossier
    return item


@router.get("/appeals/mine")
def my_appeals(request: Request):
    user = current_user(request)
    database = request.app.state.database
    ensure_schema(database)
    with database.transaction() as db:
        rows = db.execute(
            "SELECT * FROM cm_anticheat_appeals WHERE user_id=%s ORDER BY created_at_s DESC LIMIT 20",
            (user["id"],),
        ).fetchall()
    return {"ok": True, "items": [_serialize_row(r, include_dossier=False) for r in rows]}


@router.post("/appeals")
async def submit_appeal(request: Request):
    user = current_user(request)
    database = request.app.state.database
    ensure_schema(database)
    throttle(database, f"ac-appeal:{user['id']}", 6, 3600)

    try:
        data = await request.json()
    except Exception:
        fail(400, "invalid_json", "Неверный формат запроса.")
    if not isinstance(data, dict):
        fail(400, "invalid_json", "Ожидается JSON-объект.")

    # Mandatory incident metadata is needed for review. Diagnostics are a separate optional transfer.
    consent = data.get("consentTransferData") is True
    code = str(data.get("appealCode") or "").strip().upper()
    if not APPEAL_CODE_RE.fullmatch(code):
        fail(400, "invalid_code", "Укажите корректный код апелляции вида CM-AC-XXXXXX из сообщения о блокировке.")

    comment = str(data.get("comment") or "").strip()
    if len(comment) < 10 or len(comment) > 2000:
        fail(400, "invalid_comment", "Опишите ситуацию подробно (от 10 до 2000 символов).")

    try:
        # Never accept a display name, player name, UUID or role from the request body as proof.
        player_uuid = str(uuid.UUID(str(user.get("minecraft_uuid") or "")))
    except (ValueError,TypeError):
        fail(403,"unlinked_player","Привяжите игровой аккаунт, чтобы открыть его обращение.")
    # Fetch consented dossier directly from live Minecraft server loopback bridge
    status_code, resp = _bridge_call(
        "/api/v1/ac/appeal/fetch-scoped",
        {"appealCode": code, "playerUuid": player_uuid, "consentTransferData": consent},
    )
    if status_code != 200 or not resp.get("ok") or not isinstance(resp.get("dossier"), dict):
        err_code = str(resp.get("code") or "appeal_fetch_failed")
        err_msg = str(resp.get("message") or "Не удалось получить досье блокировки с сервера.")
        fail(status_code if 400 <= status_code < 500 else 502, err_code, err_msg)

    scope = "diagnostics" if consent else "incident"
    if resp.get("schemaVersion") != 2 or resp.get("scope") != scope:
        fail(502,"incompatible_appeal_bridge","Сервер разбора обращений временно недоступен.")
    raw = resp["dossier"]
    if str(raw.get("playerUuid") or "").lower()!=player_uuid or raw.get("appealCode")!=code:
        fail(403,"incident_mismatch","Дело не принадлежит привязанному игровому аккаунту.")
    incident_keys = {
        "appealCode",
        "createdAt",
        "playerUuid",
        "playerName",
        "dimension",
        "posX",
        "posY",
        "posZ",
        "ruleCode",
        "reason",
        "banDurationDays",
        "vlSummary",
        "recentFlags",
        "grimRecent5m",
        "source",
    }
    opt_keys = (
        {"launcherVersion", "reportedMods", "reportedFindings", "behaviorTimeline60s"}
        if consent
        else set()
    )
    dossier = {k: v for k, v in raw.items() if k in incident_keys | opt_keys}
    if not all(isinstance(dossier.get(k),str) and dossier[k].strip() for k in ("createdAt","reason","ruleCode","dimension")) or not all(type(dossier.get(k)) in (int,float) and -30_001_000<dossier[k]<30_001_000 for k in ("posX","posY","posZ")):
        fail(502,"incomplete_incident","Игровой сервер вернул неполную запись: проверьте причину, время и координаты.")
    if consent:
        extra=data.get("diagnostics",{})
        if not isinstance(extra,dict):fail(400,"invalid_diagnostics","Проверьте версию лаунчера и идентификаторы модов.")
        version=extra.get("launcherVersion",""); mods=extra.get("modIds",[])
        if not isinstance(version,str) or not re.fullmatch(r"[a-zA-Z0-9._+\-]{0,40}",version) or not isinstance(mods,list) or len(mods)>256 or any(not isinstance(m,str) or not re.fullmatch(r"[a-z0-9][a-z0-9_\-]{0,63}",m) for m in mods):
            fail(400,"invalid_diagnostics","Укажите только версию лаунчера и ID модов, без путей и файлов.")
        if version or mods: dossier["playerProvided"]={"launcherVersion":version,"modIds":list(dict.fromkeys(mods))}
    now_s = int(time.time())
    appeal_id = uuid.uuid4().hex[:16]
    p_name = str(dossier.get("playerName") or "")
    p_uuid = str(dossier.get("playerUuid") or "")

    with database.transaction() as db:
        inserted=db.execute(
            """
            INSERT INTO cm_anticheat_appeals (
                id, appeal_code, user_id, player_name, player_uuid, comment,
                consent_transfer_data, consent_at_s, status, dossier_json, created_at_s
            ) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, 'pending', %s, %s) ON CONFLICT(appeal_code) DO NOTHING RETURNING id
            """,
            (
                appeal_id,
                code,
                user["id"],
                p_name,
                p_uuid,
                comment,
                int(consent),
                now_s if consent else 0,
                json.dumps(dossier, ensure_ascii=False),
                now_s,
            ),
        )
        if not inserted.fetchone(): fail(409,"appeal_exists","По этому инциденту уже подана апелляция.")
        row = db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s", (appeal_id,)).fetchone()

    database.audit(
        user,
        "anticheat.appeal_submitted",
        code,
        details={"appealId": appeal_id, "playerName": p_name, "consent": consent},
    )
    return {"ok": True, "item": _serialize_row(row, include_dossier=False)}


@admin_router.get("/appeals")
def admin_list_appeals(request: Request, status: str = ""):
    current_user(request, "players.moderate")
    database = request.app.state.database
    ensure_schema(database)
    st = status.strip().lower()
    with database.transaction() as db:
        if st in ("pending", "approved", "rejected"):
            rows = db.execute(
                "SELECT * FROM cm_anticheat_appeals WHERE status=%s ORDER BY created_at_s DESC LIMIT 100",
                (st,),
            ).fetchall()
        else:
            rows = db.execute(
                "SELECT * FROM cm_anticheat_appeals ORDER BY created_at_s DESC LIMIT 100",
            ).fetchall()
    return {"ok": True, "items": [_serialize_row(r, include_dossier=False) for r in rows]}


@admin_router.get("/appeals/{appeal_id}")
def admin_get_appeal(request: Request, appeal_id: str):
    current_user(request, "players.moderate")
    database = request.app.state.database
    ensure_schema(database)
    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s", (appeal_id.strip(),)).fetchone()
    if not row:
        fail(404, "appeal_not_found", "Апелляция не найдена.")
    return {"ok": True, "item": _serialize_row(row, include_dossier=True)}


def _find_exact_launcher_incident(db, player_uuid, appeal_code):
    # Old launcher records have no FK to game dossiers. The game embeds a unique
    # incident marker in the actual reason. No matching marker = no modification.
    # Never infer a sanction from nickname, approximate timestamp, or just UUID.
    if not re.fullmatch(r"CM-AC-[A-Z0-9]{6}",str(appeal_code or "")) or not player_uuid:
        return None
    suffix=" [Код апелляции: "+appeal_code+"]"
    matches=db.execute(
        "SELECT id,reason FROM cm_launcher_bans WHERE active=1 AND source IN ('game','anticheat') AND mc_uuid=%s"+(" FOR UPDATE" if not getattr(db,"sqlite",False) else ""),
        (str(player_uuid),)).fetchall()
    ids=[r["id"] for r in matches if str(r["reason"] or "").endswith(suffix)]
    if not ids: return None
    if len(ids)!=1: fail(409,"launcher_incident_ambiguous","Несколько записей одной апелляции требуют отдельной проверки.")
    return ids[0]

def _clear_exact_launcher_incident(db, target, player_uuid, appeal_code):
    if target is None:return
    suffix=" [Код апелляции: "+appeal_code+"]"
    db.execute("UPDATE cm_launcher_bans SET active=0 WHERE id=%s AND mc_uuid=%s AND active=1 AND source IN ('game','anticheat') AND reason LIKE %s",
               (target,str(player_uuid),"%"+suffix))

@admin_router.post("/appeals/{appeal_id}/decision")
async def admin_decide_appeal(request: Request, appeal_id: str):
    actor = current_user(request, "players.moderate", fresh=True)
    database = request.app.state.database
    ensure_schema(database)

    try:
        data = await request.json()
    except Exception:
        fail(400, "invalid_json", "Неверный формат запроса.")
    if not isinstance(data, dict):
        fail(400, "invalid_json", "Ожидается JSON-объект.")

    decision = str(data.get("decision") or "").strip().lower()
    if decision not in ("approved", "rejected"):
        fail(400, "invalid_decision", "Решение должно быть 'approved' или 'rejected'.")
    note = str(data.get("note") or "").strip()[:1000]

    # Claim the decision *inside* the same SQL transaction, before doing external work.
    # A concurrent PostgreSQL UPDATE waits on the row, then rechecks the pending predicate.
    # Fabric pardon is idempotent and restricted to this exact incident; an HTTP error rolls this transaction back.
    with database.transaction() as db:
        claimed = db.execute(
            "UPDATE cm_anticheat_appeals SET status=%s,admin_actor=%s,admin_note=%s,decided_at_s=%s WHERE id=%s AND status='pending' RETURNING *",
            (decision,actor.get("name","admin"),note,int(time.time()),appeal_id.strip())
        ).fetchone()
        if not claimed:
            existing=db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s",(appeal_id.strip(),)).fetchone()
            if not existing: fail(404,"appeal_not_found","Апелляция не найдена.")
            if existing["status"]!=decision: fail(409,"decision_conflict","По этой апелляции уже принято другое решение.")
            return {"ok":True,"item":_serialize_row(existing,True),"repeated":True}
        row=claimed
        pardon_result=None
        if decision=="approved":
            launcher_id = _find_exact_launcher_incident(db,row["player_uuid"],row["appeal_code"])
            status,pardon_result=_bridge_call("/api/v1/ac/appeal/pardon",{
                "appealCode":row["appeal_code"],"playerName":row["player_name"],"playerUuid":row["player_uuid"],
                "actor":actor.get("name","admin")})
            if status==409: fail(409,"ban_changed","У игрока уже другая блокировка; она не снята.")
            if status!=200 or pardon_result.get("ok") is not True or pardon_result.get("pardoned") is not True:
                fail(502,"pardon_failed","Игровой сервер не подтвердил снятие этой блокировки.")
            # Only a launcher row that names this exact game incident may be removed.
            # The SQL update and appeal decision share this transaction; unrelated bans stay intact.
            _clear_exact_launcher_incident(db,launcher_id,row["player_uuid"],row["appeal_code"])
            pardon_result["launcherIncidentCleared"] = bool(launcher_id)
            if launcher_id: pardon_result["launcherBanId"] = launcher_id
    database.audit(actor,f"anticheat.appeal_{decision}",row["appeal_code"],note,
                   details={"appealId":row["id"],"gameServerPardon":pardon_result})
    return {"ok":True,"item":_serialize_row(row,True),"pardon":pardon_result}


@admin_router.get("/live")
def admin_anticheat_live(request: Request):
    """Live 24/7 anti-cheat telemetry, player risk roster, watchlist, GrimAC stats, and launcher security summary."""
    current_user(request, "server.monitor")
    database = request.app.state.database
    ensure_schema(database)

    live_data: dict[str, Any] = {"ok": False, "online": False}
    try:
        status, data = _bridge_call("/internal/admin/anticheat-live", None, method="GET")
        if status == 200 and data.get("ok"):
            live_data = {**data, "online": True}
    except Exception:
        live_data = {"ok": False, "online": False}

    now_s = int(time.time())
    pending_appeals = 0
    launcher_flags_24h = 0
    recent_launcher_reports: list[dict[str, Any]] = []
    with database.transaction() as db:
        r1 = db.execute("SELECT COUNT(*) AS n FROM cm_anticheat_appeals WHERE status='pending'").fetchone()
        pending_appeals = int(r1["n"] or 0) if r1 else 0
        try:
            r2 = db.execute(
                "SELECT COUNT(*) AS n FROM cm_launcher_events WHERE event_type='anticheat_violation' AND created_s>=%s",
                (now_s - 86400,),
            ).fetchone()
            launcher_flags_24h = int(r2["n"] or 0) if r2 else 0
            rows = db.execute(
                "SELECT id, mc_name, launcher_version, mod_version, details_json, created_s "
                "FROM cm_launcher_events WHERE event_type='anticheat_violation' ORDER BY created_s DESC LIMIT 25"
            ).fetchall()
            from .launcher_security import read_report, format_violation_reason_ru
            for row in rows:
                rep = read_report(row["details_json"])
                findings = rep.get("findings", [])
                summary_ru = "; ".join(format_violation_reason_ru(f) for f in findings[:3]) if findings else "Событие античита"
                recent_launcher_reports.append({
                    "id": row["id"],
                    "playerName": row["mc_name"] or "",
                    "launcherVersion": row["launcher_version"] or "",
                    "modVersion": row["mod_version"] or "",
                    "receivedAt": int(row["created_s"] or 0) * 1000,
                    "stage": rep.get("stage", "unknown"),
                    "outcome": rep.get("outcome", "unknown"),
                    "summaryRu": summary_ru,
                    "findings": findings,
                })
        except Exception:
            pass

    return {
        "ok": True,
        "server": live_data,
        "pendingAppeals": pending_appeals,
        "launcherFlags24h": launcher_flags_24h,
        "recentLauncherReports": recent_launcher_reports,
        "checkedAt": now_s * 1000,
    }


@admin_router.post("/recheck")
async def admin_anticheat_recheck(request: Request):
    """Trigger immediate live re-attestation scan for a connected player."""
    actor = current_user(request, "players.moderate", fresh=True)
    database = request.app.state.database
    throttle(database, f"ac-recheck:{actor['id']}", 20, 600)
    try:
        data = await request.json()
    except Exception:
        fail(400, "invalid_json", "Неверный формат запроса.")
    raw_uuid = str((data or {}).get("uuid") or "").strip()
    try:
        target_uuid = str(uuid.UUID(raw_uuid))
    except (ValueError, TypeError):
        fail(400, "invalid_uuid", "Укажите корректный UUID игрока.")
    status, resp = _bridge_call("/internal/admin/anticheat-recheck", {"uuid": target_uuid}, method="POST")
    if status != 200 or not resp.get("ok"):
        fail(status if 400 <= status < 500 else 502, str(resp.get("code") or "recheck_failed"), str(resp.get("message") or "Не удалось отправить запрос перепроверки."))
    database.audit(actor, "anticheat.recheck", target_uuid)
    return {"ok": True, **resp}
