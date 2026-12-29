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
SUPREME_NAMES = frozenset({"sudokilldash9", "alvarez_227"})
SUPREME_UUIDS = frozenset({
    "c88df564-4edb-3c73-89cc-842f480e454d",
    "39b7b919-c93e-310f-ae41-177d9536d862",
})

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


def _bridge_call(path: str, payload: dict[str, Any]) -> tuple[int, dict[str, Any]]:
    token = os.getenv("COPIMINE_SITE_BRIDGE_TOKEN", "").strip()
    if len(token) < 32:
        fail(503, "appeal_bridge_unavailable", "Мост игрового сервера для апелляций временно недоступен.")
    port = int(os.getenv("COPIMINE_AC_APPEAL_PORT", "25849"))
    conn = None
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=3.5)
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers = {
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "Accept": "application/json",
        }
        conn.request("POST", path, body=body, headers=headers)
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
        "findingsCount": len(dossier.get("findings") or []),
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

    # Strict explicit opt-in consent required BEFORE any anti-cheat/behavior dossier is fetched or stored.
    consent = data.get("consentTransferData") is True
    if not consent:
        fail(
            400,
            "consent_required",
            "Без вашего явного согласия на передачу данных античита и 60-секундного серверного журнала поведения апелляция не может быть рассмотрена.",
        )

    code = str(data.get("appealCode") or "").strip().upper()
    if not APPEAL_CODE_RE.fullmatch(code):
        fail(400, "invalid_code", "Укажите корректный код апелляции вида CM-AC-XXXXXX из сообщения о блокировке.")

    comment = str(data.get("comment") or "").strip()
    if len(comment) < 10 or len(comment) > 2000:
        fail(400, "invalid_comment", "Опишите ситуацию подробно (от 10 до 2000 символов).")

    player_name = str(user.get("mc_name") or user.get("mcName") or user.get("name") or user.get("login") or "").strip()
    if not player_name:
        fail(400, "missing_player_name", "Не удалось определить ваш игровой ник.")

    with database.transaction() as db:
        existing = db.execute(
            "SELECT id, status FROM cm_anticheat_appeals WHERE appeal_code=%s",
            (code,),
        ).fetchone()
        if existing:
            fail(409, "appeal_exists", f"Апелляция по коду {code} уже подана (статус: {existing['status']}).")

    # Fetch consented dossier directly from live Minecraft server loopback bridge
    status_code, resp = _bridge_call(
        "/api/v1/ac/appeal/fetch",
        {"appealCode": code, "playerName": player_name},
    )
    if status_code != 200 or not resp.get("ok") or not isinstance(resp.get("dossier"), dict):
        err_code = str(resp.get("code") or "appeal_fetch_failed")
        err_msg = str(resp.get("message") or "Не удалось получить досье блокировки с сервера.")
        fail(status_code if 400 <= status_code < 500 else 502, err_code, err_msg)

    dossier = resp["dossier"]
    now_s = int(time.time())
    appeal_id = uuid.uuid4().hex[:16]
    p_name = str(dossier.get("playerName") or player_name)
    p_uuid = str(dossier.get("playerUuid") or "")

    with database.transaction() as db:
        db.execute(
            """
            INSERT INTO cm_anticheat_appeals (
                id, appeal_code, user_id, player_name, player_uuid, comment,
                consent_transfer_data, consent_at_s, status, dossier_json, created_at_s
            ) VALUES (%s, %s, %s, %s, %s, %s, 1, %s, 'pending', %s, %s)
            """,
            (
                appeal_id,
                code,
                user["id"],
                p_name,
                p_uuid,
                comment,
                now_s,
                json.dumps(dossier, ensure_ascii=False),
                now_s,
            ),
        )
        row = db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s", (appeal_id,)).fetchone()

    database.audit(
        user,
        "anticheat.appeal_submitted",
        code,
        details={"appealId": appeal_id, "playerName": p_name, "consent": True},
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

    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s", (appeal_id.strip(),)).fetchone()
    if not row:
        fail(404, "appeal_not_found", "Апелляция не найдена.")

    pardon_result = None
    if decision == "approved":
        st_code, pardon_resp = _bridge_call(
            "/api/v1/ac/appeal/pardon",
            {
                "playerName": row["player_name"],
                "playerUuid": row["player_uuid"],
                "actor": actor.get("name", "admin"),
            },
        )
        if st_code != 200 or not pardon_resp.get("ok"):
            fail(502, "pardon_failed", str(pardon_resp.get("message") or "Не удалось разбанить игрока на сервере."))
        pardon_result = pardon_resp
        try:
            from .launcher import clear_game_ban
            clear_game_ban(database, target_uuid=row["player_uuid"], target_name=row["player_name"])
        except Exception:
            pass

    now_s = int(time.time())
    with database.transaction() as db:
        db.execute(
            """
            UPDATE cm_anticheat_appeals
            SET status=%s, admin_actor=%s, admin_note=%s, decided_at_s=%s
            WHERE id=%s
            """,
            (decision, actor.get("name", "admin"), note, now_s, row["id"]),
        )
        updated = db.execute("SELECT * FROM cm_anticheat_appeals WHERE id=%s", (row["id"],)).fetchone()

    database.audit(
        actor,
        f"anticheat.appeal_{decision}",
        row["appeal_code"],
        note,
        details={"appealId": row["id"], "playerName": row["player_name"], "pardon": pardon_result},
    )
    return {"ok": True, "item": _serialize_row(updated, include_dossier=True), "pardon": pardon_result}
