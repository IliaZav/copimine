import asyncio
import base64
import csv
from pathlib import Path
import hashlib
import hmac
import io
import os
import json
import re
import secrets
import time
import uuid
from urllib.parse import quote, urlparse

try:
    import httpx
except ImportError:  # httpx нужен только для прокси скинов
    httpx = None

from fastapi import APIRouter, HTTPException, Request, Response
from starlette.concurrency import run_in_threadpool

from .auth import create_user, issue_session, login, logout
from .cms import public_config, public_sections
from .game import catalog_version
from .security import COOKIE, PERMISSIONS, RANK, check_hierarchy, current_user, fail, hash_password, public_user, throttle, verify_password

router = APIRouter()
# Карточка товара показывает либо файл из репозитория, либо загруженное фото.
_CATALOG_IMAGE = re.compile(r"^assets/[A-Za-z0-9_./-]+\.(?:png|jpe?g|webp|avif|gif)$", re.I)
_CATALOG_MEDIA = re.compile(r"^/api/v6/media/[a-f0-9]{24}\.(?:webp|mp4|webm)$")
# Операции, которые подтверждённо исполняет игровой плагин CopiMineWebsiteBridge.
# Список должен совпадать с его switch в action(): иначе сайт предлагает действие,
# а сервер отвечает «не подключено».
SUPPORTED_ACTIONS = {
    # наказания и доступ
    "kick", "ban", "ban.ip", "unban", "mute", "warn", "jail", "unjail",
    "whitelist.add", "whitelist.remove",
    # состояние игрока
    "heal", "feed", "kill", "extinguish", "effect.clear", "fly", "god", "gamemode",
    "freeze", "unfreeze",
    # перемещение
    "teleport", "tp.spawn", "tp.bed", "tp.up10", "tp.random",
    # предметы
    "give", "inventory.snapshot", "inventory.remove", "inventory.clear",
    "inventory.armor-off", "inventory.repair-hand",
    # эффекты и развлечения
    "fun.title", "fun.lightning", "fun.launch", "fun.knockback", "fun.blind",
    "fun.pumpkin", "effects.burn5", "effects.slow10", "effects.god10",
    # мир
    "time.day", "time.night", "weather.clear", "weather.rain", "save",
}


def review_user(row):
    value = public_user(row)
    return {**value, "username": row["name"], "display_name": row["display_name"], "email_verified": bool(row["email_verified"]), "blocked": not bool(row["enabled"]), "block_reason": row["blocked_reason"], "email_hint_dismissed": True}


async def require_json_object(request: Request) -> dict:
    try:
        data = await request.json()
    except ValueError:
        fail(422, "invalid_json", "Ожидался JSON-объект с параметрами формы.")
    if not isinstance(data, dict):
        fail(422, "invalid_json", "Ожидался JSON-объект с параметрами формы.")
    return data


def safe_reason(value):
    reason = str(value or "").strip()
    if not 3 <= len(reason) <= 500 or any(c in reason for c in "\r\n\x00"):
        fail(400, "reason_required", "Укажите причину от 3 до 500 символов, одной строкой.")
    return reason


def target_user(database, identifier):
    ident = str(identifier or "").strip()
    low = ident.lower()
    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_site_users "
            "WHERE id=%s OR name_norm=%s OR (minecraft_name<>'' AND LOWER(minecraft_name)=%s) "
            "ORDER BY (id=%s) DESC, (name_norm=%s) DESC LIMIT 1",
            (ident, low, low, ident, low),
        ).fetchone()
    if not row:
        fail(404, "not_found", "Аккаунт не найден.")
    return dict(row)


def _normalize_order_status(raw_status, delivery_status=None):
    st = str(raw_status or "").upper()
    dl = str(delivery_status or "").upper()
    if st in {"DELIVERED", "CLAIMED", "COMPLETED"} or dl in {"DELIVERED", "CLAIMED"}:
        return "delivered"
    if st in {"REFUNDED"}:
        return "refunded"
    if st in {"CANCELLED", "CANCELED", "VOIDED"}:
        return "cancelled"
    if st in {"FAILED", "ERROR"} or dl in {"FAILED", "ERROR"}:
        return "failed"
    return "pending"


def pickup_orders(db, player_uuid):
    """Fetch AR shop orders and pending deliveries for a linked player UUID."""
    if not player_uuid:
        return []
    try:
        rows = db.execute(
            """SELECT p.purchase_id,p.item_id,p.price_ar,p.status,p.created_at,p.updated_at,
                      d.status AS delivery_status
               FROM artifact_purchases p LEFT JOIN artifact_pending_deliveries d
                 ON d.purchase_id=p.purchase_id AND d.player_uuid=p.player_uuid
                AND d.unique_item_id=p.unique_item_id AND d.item_id=p.item_id
               WHERE p.player_uuid=%s AND p.price_ar>0
               ORDER BY p.created_at DESC,p.purchase_id DESC LIMIT 100""",
            (str(player_uuid),),
        ).fetchall()
    except Exception:
        return []
    out = []
    for row in rows:
        raw_st = str(row["status"] or "")
        raw_dl = row["delivery_status"]
        out.append({
            "id": str(row["purchase_id"]),
            "itemId": str(row["item_id"]),
            "total": int(row["price_ar"] or 0),
            "currency": "AR",
            "status": _normalize_order_status(raw_st, raw_dl),
            "rawStatus": raw_st,
            "deliveryStatus": raw_dl,
            "at": int(row["created_at"] or 0),
            "updatedAt": int(row["updated_at"] or 0),
            "claimable": raw_st == "PENDING_DELIVERY" and str(raw_dl or "") == "PENDING",
            "pickupCommand": "/cmshop",
        })
    return out


def cm_orders_for_uuid(db, player_uuid):
    """Fetch CM (donation) shop orders and claim states for a linked player UUID."""
    if not player_uuid:
        return []
    try:
        rows = db.execute(
            """SELECT p.id,p.item_id,p.price_donation,p.price,p.status,p.created_at,p.updated_at,
                      c.status AS claim_status,c.claimed_at
               FROM donation_purchases p
               LEFT JOIN donation_item_claims c ON c.purchase_id=p.id
               WHERE p.player_uuid=%s
               ORDER BY p.created_at DESC,p.id DESC LIMIT 100""",
            (str(player_uuid),),
        ).fetchall()
    except Exception:
        return []
    out = []
    for row in rows:
        raw_st = str(row["status"] or "")
        raw_cl = row["claim_status"]
        total = int(row["price_donation"] or row["price"] or 0)
        out.append({
            "id": str(row["id"]),
            "itemId": str(row["item_id"]),
            "total": total,
            "currency": "CM",
            "status": _normalize_order_status(raw_st, raw_cl),
            "rawStatus": raw_st,
            "deliveryStatus": raw_cl or "UNCLAIMED",
            "at": int(row["created_at"] or 0),
            "updatedAt": int(row["updated_at"] or 0),
            "claimable": raw_st in {"CLAIM_PENDING", "PENDING_DELIVERY"} and str(raw_cl or "UNCLAIMED") == "UNCLAIMED",
            "pickupCommand": "/cmshop",
        })
    return out


def add_notification(database, user_id, title, body, identifier=None, href=""):
    notification_id = identifier or uuid.uuid4().hex
    with database.transaction() as db:
        db.execute(
            "INSERT INTO cm_site_notifications(id,user_id,title,body,href,created_s) VALUES(%s,%s,%s,%s,%s,%s) ON CONFLICT(id) DO NOTHING",
            (notification_id, user_id, title[:120], body[:1000], href[:500], int(time.time())),
        )


def notify_staff(database, except_user_id, permission, title, body, identifier, href=""):
    """Одно уведомление каждому админу с нужным правом; автор события пропускается."""
    roles = sorted(role for role, rights in PERMISSIONS.items() if permission in rights)
    if not roles:
        return
    marks = ",".join(["%s"] * len(roles))
    with database.transaction() as db:
        rows = db.execute("SELECT id FROM cm_site_users WHERE enabled=1 AND id<>%s AND role IN (" + marks + ")",
                          (except_user_id, *roles)).fetchall()
        for row in rows:
            # id — первичный ключ: у каждого получателя своё уведомление, тип берётся из префикса.
            db.execute(
                "INSERT INTO cm_site_notifications(id,user_id,title,body,href,created_s)"
                " VALUES(%s,%s,%s,%s,%s,%s) ON CONFLICT(id) DO NOTHING",
                (identifier + ":" + row["id"], row["id"], title[:120], body[:1000], href[:500], int(time.time())),
            )


def notification_feed(database, user_id):
    with database.transaction() as db:
        rows = db.execute(
            "SELECT id,title,body,href,created_s,read_s FROM cm_site_notifications WHERE user_id=%s ORDER BY created_s DESC LIMIT 50",
            (user_id,),
        ).fetchall()
        unread = db.execute(
            "SELECT COUNT(*) AS count FROM cm_site_notifications WHERE user_id=%s AND read_s=0",
            (user_id,),
        ).fetchone()["count"]
    return {
        "unread": int(unread),
        "notifications": [
            {"id": row["id"], "type": str(row["id"]).split(":", 1)[0], "title": row["title"], "body": row["body"], "href": row["href"], "createdAt": int(row["created_s"]) * 1000, "read": bool(row["read_s"])}
            for row in rows
        ],
    }


def ledger_visible_to_player(raw_details):
    """Показывать ли запись леджера в кабинете игрока.

    Поле может быть строкой JSON, словарём или пустым. Отсутствие отметки
    означает "видно": старые записи и обычные переводы не должны исчезнуть
    из кабинета из-за новой проверки.
    """
    details = raw_details
    if isinstance(details, str):
        try:
            details = json.loads(details)
        except (TypeError, ValueError):
            return True
    if not isinstance(details, dict):
        return True
    return details.get("visibleToPlayer") is not False


def transfer_history(database, user, value):
    with database.transaction() as db:
        linked = db.execute(
            "SELECT id,name,display_name,minecraft_uuid,minecraft_name FROM cm_site_users WHERE minecraft_uuid<>''"
        ).fetchall()
    by_uuid = {str(row["minecraft_uuid"]): dict(row) for row in linked}
    own_name = user.get("minecraft_name") or user["name"]
    results = []
    for row in value.get("ledger", []):
        kind = str(row.get("tx_type") or "").upper()
        if kind not in {"TRANSFER_IN", "TRANSFER_OUT"} or (row.get("status") and row["status"] != "COMMITTED"):
            continue
        # Операция владельца с visibleToPlayer=False меняет баланс, но в
        # кабинете игрока не появляется. Решение принимает только сервер:
        # отметка лежит в details записи леджера, и клиент её не видит.
        if not ledger_visible_to_player(row.get("details")):
            continue
        details = row.get("details") or "{}"
        try:
            details = json.loads(details) if isinstance(details, str) else details
        except (TypeError, ValueError):
            details = {}
        if not isinstance(details, dict):
            details = {}
        counterparty = str(row.get("counterparty_account_id") or "")
        peer_uuid = counterparty.split(":", 1)[1] if ":" in counterparty else ""
        peer = by_uuid.get(peer_uuid, {})
        incoming = kind == "TRANSFER_IN"
        peer_name = row.get("counterparty_name") or peer.get("minecraft_name") or peer.get("name") or "Игрок"
        tx_id = str(row.get("tx_id") or "")
        for suffix in (":in", ":out"):
            if tx_id.endswith(suffix):
                tx_id = tx_id[:-len(suffix)]
                break
        results.append({
            "id": tx_id,
            "sender": peer.get("id", "") if incoming else user["id"],
            "recipient": user["id"] if incoming else peer.get("id", ""),
            "fromName": peer_name if incoming else own_name,
            "toName": own_name if incoming else (details.get("recipient") or peer_name),
            "amount": abs(int(row.get("amount") or 0)),
            "fee": 0,
            "fee_percent": 0,
            "at": int(row.get("created_at") or 0),
            "note": str(details.get("note") or "")[:140],
            "status": "COMMITTED",
            "incoming": incoming,
            "seen": True,
        })
    return sorted(results, key=lambda item: item["at"], reverse=True)[:100]


def sync_incoming_transfer_notifications(database, user_id, value):
    now = int(time.time())
    with database.transaction() as db:
        for row in value.get("ledger", []):
            if str(row.get("tx_type") or "").upper() != "TRANSFER_IN" or row.get("status", "COMMITTED") != "COMMITTED":
                continue
            tx_id = str(row.get("tx_id") or "")
            if tx_id.endswith(":in"):
                tx_id = tx_id[:-3]
            if not tx_id:
                continue
            try:
                details = row.get("details") or "{}"
                details = json.loads(details) if isinstance(details, str) else details
            except (TypeError, ValueError):
                details = {}
            if not isinstance(details, dict):
                details = {}
            created_ms = int(row.get("created_at") or now * 1000)
            created_s = max(1, created_ms // 1000)
            sender = str(row.get("counterparty_name") or "Игрок")[:32]
            body = f"{sender} перевёл {abs(int(row.get('amount') or 0))} АР."
            note = str(details.get("note") or "")[:140]
            if note:
                body += f" Сообщение: {note}"
            read_s = 0 if now - 7 * 86400 <= created_s <= now + 300 else created_s
            db.execute(
                "INSERT INTO cm_site_notifications(id,user_id,title,body,href,created_s,read_s) VALUES(%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(id) DO NOTHING",
                (f"transfer:{tx_id}", user_id, "Входящий перевод", body[:1000], f"#account/transfers?history=1&transfer={quote(tx_id, safe='')}", created_s, read_s),
            )


def content(request):
    return public_sections(request)


def _scoped_user(row, viewer):
    data = public_user(dict(row))
    if viewer["role"] != "owner" and row["id"] != viewer["id"]:
        em = str(data.get("email") or "")
        if "@" in em:
            local, dom_part = em.split("@", 1)
            data["email"] = (local[:2] + "***@" + dom_part) if len(local) > 2 else ("***@" + dom_part)
        else:
            data["email"] = ""
    return data



SEASON_MODES = (
    "auto", "off",
    "winter", "spring", "summer", "autumn",
    "newyear", "valentine", "sakura", "april1", "cosmo", "earthday",
    "solstice", "copimine_bday", "meteors", "autumn_eq", "halloween", "minecraft_day",
)

DEFAULT_HOLIDAY_SCHEDULES = {
    "newyear":       {"enabled": True,  "start": "12-20", "end": "01-14", "label": "Новый год"},
    "valentine":     {"enabled": True,  "start": "02-12", "end": "02-16", "label": "День любви и дружбы (14 фев)"},
    "sakura":        {"enabled": True,  "start": "03-20", "end": "04-03", "label": "Фестиваль сакуры"},
    "april1":        {"enabled": True,  "start": "04-01", "end": "04-02", "label": "День смеха (1 апреля)"},
    "cosmo":         {"enabled": True,  "start": "04-11", "end": "04-13", "label": "День космоса (Yuri's Night)"},
    "earthday":      {"enabled": True,  "start": "04-21", "end": "04-24", "label": "День Земли"},
    "solstice":      {"enabled": True,  "start": "06-20", "end": "06-23", "label": "Летнее солнцестояние"},
    "copimine_bday": {"enabled": False, "start": "07-01", "end": "07-03", "label": "День сервера CopiMine"},
    "meteors":       {"enabled": True,  "start": "08-11", "end": "08-14", "label": "Звездопад Персеиды"},
    "autumn_eq":     {"enabled": True,  "start": "09-21", "end": "09-25", "label": "Осеннее равноденствие"},
    "halloween":     {"enabled": True,  "start": "10-25", "end": "11-02", "label": "Хэллоуин"},
    "minecraft_day": {"enabled": True,  "start": "11-17", "end": "11-19", "label": "День рождения Minecraft"},
}

_MMDD_RE = re.compile(r"^(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])$")


def _normalize_holiday_schedules(raw):
    src = raw if isinstance(raw, dict) else {}
    out = {}
    for key, base in DEFAULT_HOLIDAY_SCHEDULES.items():
        item = src.get(key) if isinstance(src.get(key), dict) else {}
        start = str(item.get("start") or base["start"]).strip()
        end = str(item.get("end") or base["end"]).strip()
        if not _MMDD_RE.match(start):
            start = base["start"]
        if not _MMDD_RE.match(end):
            end = base["end"]
        out[key] = {
            "enabled": bool(item.get("enabled", base["enabled"])),
            "start": start,
            "end": end,
            "label": base["label"],
        }
    return out


DEFAULT_STYLING = {
    "holidayEnabled": True,
    "seasonMode": "auto",
    "snowflakes": True,
    "snowIntensity": "normal",
    "santaHat": True,
    "snowCap": False,
    "garland": True,
    "holidaySchedules": {k: dict(v) for k, v in DEFAULT_HOLIDAY_SCHEDULES.items()},
}


def read_styling(database):
    # DISABLED seasonal/holiday themes per R106 (original implementation preserved in comments):
    # raw = database.setting("site_styling", DEFAULT_STYLING)
    # if not isinstance(raw, dict):
    #     return {**DEFAULT_STYLING, "holidaySchedules": _normalize_holiday_schedules({})}
    # intensity = raw.get("snowIntensity", "normal")
    # if intensity not in ("light", "normal", "heavy"):
    #     intensity = "normal"
    # mode = str(raw.get("seasonMode", "auto"))
    # if mode not in SEASON_MODES:
    #     mode = "auto"
    # return {
    #     "holidayEnabled": bool(raw.get("holidayEnabled", True)),
    #     "seasonMode": mode,
    #     "snowflakes": bool(raw.get("snowflakes", True)),
    #     "snowIntensity": intensity,
    #     "santaHat": bool(raw.get("santaHat", True)),
    #     "snowCap": bool(raw.get("snowCap", False)),
    #     "garland": bool(raw.get("garland", True)),
    #     "holidaySchedules": _normalize_holiday_schedules(raw.get("holidaySchedules")),
    # }
    return {
        "holidayEnabled": False,
        "seasonMode": "off",
        "snowflakes": False,
        "snowIntensity": "light",
        "santaHat": False,
        "snowCap": False,
        "garland": False,
        "holidaySchedules": {},
    }


@router.get("/api/v6/public/styling")
def public_styling(request: Request):
    return {"ok": True, "styling": read_styling(request.app.state.database)}


@router.post("/api/v6/admin/styling")
async def save_styling(request: Request):
    user = current_user(request, "settings.manage")
    data = await request.json()
    current = read_styling(request.app.state.database)
    intensity = str(data.get("snowIntensity", current["snowIntensity"]))
    if intensity not in ("light", "normal", "heavy"):
        intensity = "normal"
    mode = str(data.get("seasonMode", current["seasonMode"]))
    if mode not in SEASON_MODES:
        mode = "auto"
    raw_sched = data.get("holidaySchedules") if "holidaySchedules" in data else current.get("holidaySchedules")
    value = {
        "holidayEnabled": bool(data.get("holidayEnabled", current["holidayEnabled"])),
        "seasonMode": mode,
        "snowflakes": bool(data.get("snowflakes", current["snowflakes"])),
        "snowIntensity": intensity,
        "santaHat": bool(data.get("santaHat", current["santaHat"])),
        "snowCap": bool(data.get("snowCap", current["snowCap"])),
        "garland": bool(data.get("garland", current["garland"])),
        "holidaySchedules": _normalize_holiday_schedules(raw_sched),
    }
    request.app.state.database.set_setting("site_styling", value, user["name"])
    request.app.state.database.audit(user, "site.styling", "website", details={"seasonMode": mode, "holidayEnabled": value["holidayEnabled"]})
    return {"ok": True, "styling": value}


def build_state(request):
    database, game = request.app.state.database, request.app.state.game
    info = game.health()
    config = {
        "serverName": "CopiMine", "serverIp": "copimine.ru", "serverAddress": "copimine.ru",
        "serverVersion": "26.4", "online": info["online"], "playersOnline": info["players"],
        "maxPlayers": info["maxPlayers"], "transferFeePercent": 0, "production": True,
        "maintenance": database.setting("maintenance", {"enabled": False}),
    }
    config.update(public_config(request))
    from .launcher import get_active_releases, _releases_root
    active_rel = get_active_releases(database)
    if active_rel.get("launcher"):
        portable_url = f"/api/v1/launcher/files/launcher/{active_rel['launcher']['filename']}"
        config["launcherUrl"] = portable_url
        config["launcherPortableUrl"] = portable_url
    config["modUrl"] = ""
    config["serverVersion"] = info["version"] if info.get("platform") == "Fabric" else config.get("gameVersion", config["serverVersion"])
    if info.get("platform") == "Fabric":
        config["gameVersion"] = config["serverVersion"]
    result = {
        "players": [], "catalog": game.catalog(private=bool(request.state.user and "catalog.manage" in PERMISSIONS.get(request.state.user["role"], []))), "orders": [], "payments": [], "ledger": [],
        "tickets": [], "audit": [], "sanctions": [], "playerSnapshots": [], "playerActions": [],
        "purchaseLimits": [], "contactIdentities": [], "siteSessions": [], "eventLog": [],
        "config": {**config, "styling": read_styling(database)}, "game": {key: info[key] for key in ("online", "ready", "players", "maxPlayers", "version")}, **content(request),
    }
    if not request.state.user:
        return result
    user = request.state.user
    permissions = PERMISSIONS.get(user["role"], [])
    with database.transaction() as db:
        rows = db.execute("SELECT * FROM cm_site_users ORDER BY created_s DESC LIMIT 500").fetchall() if "players.view" in permissions else [user]
        balances = player_balances(db, rows)
        skins = skins_for(db, rows)
        result["players"] = [
            {**_scoped_user(row, user),
             "AR": balances.get(("AR", str(row["minecraft_uuid"] or "")), 0)
             if row["minecraft_uuid"] else 0,
             "CM": balances.get(("DONATION", str(row["minecraft_uuid"] or "")), 0)
             if row["minecraft_uuid"] else 0,
             "skin": skins.get(str(row["id"])) or None,
             "online": False, "purchaseLimits": []}
            for row in rows
        ]
        if "logs.view" in permissions:
            result["audit"] = [{"id": r["id"], "actor": r["actor_name"], "action": r["action"], "target": r["target"], "reason": r["reason"], "at": r["created_s"] * 1000} for r in db.execute("SELECT * FROM cm_site_audit ORDER BY created_s DESC LIMIT 300").fetchall()]
        ticket_rows = db.execute("SELECT t.*,u.name AS player,u.display_name AS player_name FROM cm_site_tickets t JOIN cm_site_users u ON u.id=t.user_id ORDER BY t.updated_s DESC LIMIT 200").fetchall() if "tickets.manage" in permissions else db.execute("SELECT t.*,u.name AS player,u.display_name AS player_name FROM cm_site_tickets t JOIN cm_site_users u ON u.id=t.user_id WHERE t.user_id=%s ORDER BY t.updated_s DESC LIMIT 100", (user["id"],)).fetchall()
        ticket_ids = [row["id"] for row in ticket_rows]
        ticket_messages = {}
        ticket_files = {}
        if ticket_ids:
            marks = ",".join(["%s"] * len(ticket_ids))
            message_rows = db.execute(f"SELECT * FROM cm_site_ticket_messages WHERE ticket_id IN ({marks}) ORDER BY created_s,id", tuple(ticket_ids)).fetchall()
            for message in message_rows:
                ticket_messages.setdefault(message["ticket_id"], []).append({"id": message["id"], "actorId": message["actor_id"], "actor": message["actor_name"], "role": message["actor_role"], "body": message["body"], "at": message["created_s"]})
            for row in db.execute(f"SELECT id,ticket_id,name,mime,bytes,uploader_name,created_s FROM cm_site_ticket_files WHERE ticket_id IN ({marks}) ORDER BY created_s,id", tuple(ticket_ids)).fetchall():
                ticket_files.setdefault(row["ticket_id"], []).append({"id": row["id"], "name": row["name"], "mime": row["mime"], "bytes": row["bytes"], "by": row["uploader_name"], "at": row["created_s"]})
        result["tickets"] = [{**dict(row), "playerId": row["user_id"], "player": row["player"], "playerName": row["player_name"] or row["player"], "at": row["created_s"] * 1000, "createdAt": row["created_s"] * 1000, "firstReplyAt": row["first_reply_s"] * 1000 if row["first_reply_s"] else None, "messages": ticket_messages.get(row["id"], []), "files": ticket_files.get(row["id"], [])} for row in ticket_rows]
        result["siteSessions"] = [{"id": row["token_hash"][:20], "playerId": row["user_id"], "createdAt": row["created_s"] * 1000, "expiresAt": row["expires_s"] * 1000, "device": row["user_agent"], "current": row["token_hash"] == request.state.session["token_hash"]} for row in db.execute("SELECT * FROM cm_site_sessions WHERE user_id=%s AND revoked_s=0 AND expires_s>%s ORDER BY created_s DESC", (user["id"], int(time.time()))).fetchall()]
        receipts = db.execute("SELECT * FROM cm_site_receipts WHERE actor_id=%s AND status='COMMITTED' ORDER BY created_s DESC LIMIT 100", (user["id"],)).fetchall()
        for row in receipts:
            saved = json.loads(row["result"])
            if row["operation"] == "checkout":
                result["orders"].extend(saved.get("orders", []))
        if user["minecraft_uuid"] and not database.sqlite:
            ar_actual = pickup_orders(db, user["minecraft_uuid"])
            cm_actual = cm_orders_for_uuid(db, user["minecraft_uuid"])
            actual_by_id = {row["id"]: row for row in (ar_actual + cm_actual)}
            seen_ids = set()
            for order in result["orders"]:
                oid = str(order.get("id") or "")
                seen_ids.add(oid)
                current = actual_by_id.get(oid)
                if current and current["itemId"] == order.get("itemId"):
                    order.update(
                        status=current["status"],
                        rawStatus=current.get("rawStatus"),
                        deliveryStatus=current.get("deliveryStatus"),
                        claimable=current.get("claimable", False),
                        pickupCommand=current.get("pickupCommand", "/cmshop"),
                        updatedAt=current["updatedAt"],
                    )
                elif str(order.get("status") or "").upper() in {"CLAIM_PENDING", "PENDING_DELIVERY"}:
                    order["status"] = "pending"
            for row in (ar_actual + cm_actual):
                if row["id"] not in seen_ids:
                    result["orders"].append({**row, "playerId": user["id"], "qty": 1})
            result["orders"].sort(key=lambda o: int(o.get("at") or 0), reverse=True)
    if info.get("adapter"):
        online_ids = {row["uuid"] for row in info.get("onlinePlayers", [])}
        for player_data in result["players"]:
            player_data["online"] = player_data.get("minecraftUuid") in online_ids
    if info.get("adapter") and "players.view" in permissions:
        existing = {p.get("minecraftUuid") for p in result["players"] if p.get("minecraftUuid")}
        for player in info.get("onlinePlayers", []):
            match = next((p for p in result["players"] if p.get("minecraftUuid") == player["uuid"]), None)
            if match:
                match["online"] = True
            elif player["uuid"] not in existing:
                result["players"].append({"id": player["uuid"], "name": player["name"], "displayName": player["name"], "role": "player", "enabled": True, "status": "active", "gameUUID": player["uuid"], "minecraftUuid": player["uuid"], "minecraftName": player["name"], "gameLinkVerified": False, "online": True, "AR": None, "CM": None, "purchaseLimits": [], "gameOnly": True})
    return result


SKIN_PLACEHOLDER_BYTES = 900  # меньше — это стандартный Стив от сервиса, а не скин игрока


def _offline_uuid(name):
    """UUID пиратского аккаунта: тот же алгоритм, что у Bukkit OfflinePlayer."""
    digest = bytearray(hashlib.md5(("OfflinePlayer:" + str(name or "")).encode()).digest())
    digest[6] = (digest[6] & 0x0F) | 0x30
    digest[8] = (digest[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


def skins_for(db, rows):
    """Ссылки на скин и аватар для каждого аккаунта.

    Сервер работает без лицензии, поэтому у игроков нет официальных скинов.
    Текстуру всё равно пробуем: её мог задать SkinRestorer или загрузить сам
    игрок на сайт. Когда скина нет, отдаём силуэт по нику, а не битую картинку.
    """
    uuids = [str(row["minecraft_uuid"]) for row in rows if row["minecraft_uuid"]]
    uploaded = {}
    if uuids:
        try:
            marks = ",".join(["%s"] * len(uuids))
            for row in db.execute(
                f"SELECT player_uuid, slim FROM cm_site_skins WHERE player_uuid IN ({marks})",
                tuple(uuids),
            ).fetchall():
                uploaded[str(row["player_uuid"])] = bool(row["slim"])
        except Exception:  # noqa: BLE001 — таблицы может не быть до миграции
            uploaded = {}
    found = {}
    for row in rows:
        name = str(row["minecraft_name"] or "")
        uuid_ = str(row["minecraft_uuid"] or "")
        if not uuid_ and name:
            uuid_ = _offline_uuid(name)
        if not uuid_:
            continue
        key = uuid_.replace("-", "").lower()
        found[str(row["id"])] = {
            "uuid": uuid_,
            "texture": f"/api/v6/skin/{key}/texture",
            "avatar": f"/api/v6/skin/{key}/avatar",
            "body": f"/api/v6/skin/{key}/body",
            "source": "uploaded" if uuid_ in uploaded else "lookup",
            "slim": uploaded.get(uuid_, False),
        }
    return found


SKIN_CACHE = {}
SKIN_CACHE_TTL = 900
SKIN_CACHE_MAX = 512
SKIN_RATE = {}


def _skin_cache_get(key):
    hit = SKIN_CACHE.get(key)
    if hit and time.time() - hit[0] < SKIN_CACHE_TTL:
        return hit[1], hit[2]
    return None, None


def _skin_cache_put(key, body, mime):
    if len(SKIN_CACHE) >= SKIN_CACHE_MAX:
        SKIN_CACHE.pop(min(SKIN_CACHE, key=lambda k: SKIN_CACHE[k][0]), None)
    SKIN_CACHE[key] = (time.time(), body, mime)


def _render_head(texture, scale=8):
    """Собрать голову 8×8 из текстуры скина — тот же кроп, что у клиента.

    Голова и слой шапки лежат в известных местах атласа 64×64. Рисуем сами,
    чтобы аватар не зависел от чужих сервисов и не ждал сеть.
    """
    try:
        import io as _io
        from PIL import Image
    except ImportError:
        return None
    try:
        source = Image.open(_io.BytesIO(texture)).convert("RGBA")
    except Exception:  # noqa: BLE001 — битая текстура не должна ронять страницу
        return None
    if source.size not in ((64, 64), (64, 32)):
        return None
    face = source.crop((8, 8, 16, 16))
    head = Image.new("RGBA", (8, 8))
    head.paste(face, (0, 0))
    if source.size == (64, 64):
        hat = source.crop((40, 8, 48, 16))
        head = Image.alpha_composite(head, hat)
    enlarged = head.resize((8 * scale, 8 * scale), Image.NEAREST)
    buffer = _io.BytesIO()
    enlarged.save(buffer, "PNG")
    return buffer.getvalue()


def _skin_letter_avatar(key):
    """Аватар-заглушка без внешних сервисов: инициал на цвете из UUID.

    Рисуем SVG, чтобы балансировщик не мог отдать чужую картинку и чтобы
    страница не ждала сеть ради иконки.
    """
    import hashlib as _hash
    digest = _hash.sha256(key.encode()).hexdigest()
    hue = int(digest[:4], 16) % 360
    letter = (digest[4:6].upper() or "?")[0]
    svg = (
        '<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 64 64">'
        f'<rect width="64" height="64" rx="14" fill="hsl({hue} 42% 24%)"/>'
        f'<text x="32" y="43" font-family="system-ui,sans-serif" font-size="30" font-weight="600"'
        f' fill="hsl({hue} 60% 72%)" text-anchor="middle">{letter}</text></svg>'
    )
    return svg.encode(), "image/svg+xml"


async def _skin_fetch(urls):
    if httpx is None:
        return None, None
    timeout = httpx.Timeout(6.0, connect=3.0)
    async with httpx.AsyncClient(timeout=timeout, follow_redirects=True) as client:
        for url in urls:
            try:
                remote = await client.get(url)
            except Exception:  # noqa: BLE001 — сеть до чужого сервиса не должна ронять страницу
                continue
            if remote.status_code != 200:
                continue
            mime = remote.headers.get("content-type", "")
            if "image" not in mime or len(remote.content) > 2 * 1024 * 1024:
                continue
            # Сервисы иногда отвечают 200 и HTML вместо картинки: проверяем
            # сигнатуру, иначе браузер получит мусор вместо аватара.
            magic = remote.content[:12]
            if not (magic.startswith(b"\x89PNG\r\n\x1a\n") or magic[:4] == b"RIFF"
                    or magic[:6] in (b"GIF87a", b"GIF89a")):
                continue
            return remote.content, mime
    return None, None


def _skin_key(value):
    key = str(value or "").strip().lower().replace("-", "")
    return key if len(key) == 32 and all(c in "0123456789abcdef" for c in key) else ""


def _texture_bytes(value):
    """Привести текстуру из базы к байтам.

    Колонка хранится как bytea, но psycopg отдаёт её строкой '\x89504e...':
    без этой конвертации картинка превращается в мусор.
    """
    if isinstance(value, (bytes, bytearray)):
        return bytes(value)
    if isinstance(value, str) and value.startswith("\\x"):
        try:
            return bytes.fromhex(value[2:])
        except ValueError:
            return b""
    return b""


def _rate_skin(request, key):
    """Мягкий лимит на поиск скина во внешнем сервисе.

    Отдача аватарки — обычная загрузка картинки, и каждая страница со списком
    игроков сразу тянет десятки штук, поэтому запас щедрый.
    """
    now = time.time()
    if key not in SKIN_RATE and len(SKIN_RATE) >= 1024:
        stale = [item for item, hits in SKIN_RATE.items() if not hits or now - hits[-1] > 60]
        for item in stale:
            SKIN_RATE.pop(item, None)
        if len(SKIN_RATE) >= 1024:
            fail(429, "too_many_requests", "Подождите немного, прежде чем загружать ещё один скин.")
    bucket = SKIN_RATE.setdefault(key, [])
    while bucket and now - bucket[0] > 60:
        bucket.pop(0)
    if len(bucket) >= 600:
        fail(429, "too_many_requests", "Слишком много запросов. Подождите минуту.")
    bucket.append(now)


SKIN_MAX_BYTES = 64 * 1024


def _validate_skin(raw):
    """Проверить PNG-текстуру скина: размер 64×64 или 64×32, формат PNG."""
    import struct
    if not raw or len(raw) < 24:
        fail(400, "invalid_skin", "Файл пустой или повреждён.")
    if len(raw) > SKIN_MAX_BYTES:
        fail(400, "skin_too_large", "Скин больше 64 КБ.")
    if raw[:8] != b"\x89PNG\r\n\x1a\n":
        fail(400, "invalid_skin", "Нужен файл PNG. Пересохраните картинку в PNG и попробуйте снова.")
    width, height = struct.unpack(">II", raw[16:24])
    if (width, height) not in ((64, 64), (64, 32)):
        fail(400, "invalid_skin", f"Размер скина должен быть 64×64 или 64×32, а не {width}×{height}.")
    return width, height


def _saved_skin(value, slim, sha, uploaded=True):
    key = _skin_key(value)
    suffix = f"?v={sha[:16]}" if sha else ""
    return {"uuid": value, "source": "uploaded" if uploaded else "lookup", "slim": bool(slim),
            **{part: f"/api/v6/skin/{key}/{part}{suffix}" for part in ("texture", "avatar", "body")}}


def _skin_state(request, user):
    game = request.app.state.game
    info = game.health() if game.native else {}
    row = None
    if user["minecraft_uuid"]:
        with request.app.state.database.transaction() as db:
            row = db.execute("SELECT slim, sha256 FROM cm_site_skins WHERE player_uuid=%s",
                             (user["minecraft_uuid"],)).fetchone()
    return {"linked": bool(user["minecraft_uuid"]),
            "skin": _saved_skin(user["minecraft_uuid"], row["slim"], row["sha256"]) if row else None,
            "gameSync": {"available": bool(info.get("gameSkinSync")), "intervalSeconds": info.get("skinIntervalSeconds", 5)}}


@router.get("/api/v6/account/skin")
def my_skin(request: Request):
    return _skin_state(request, current_user(request))


@router.post("/api/v6/account/skin")
async def upload_skin(request: Request):
    """Загрузить свой скин. Нужен пиратским аккаунтам: лицензионного скина у них нет."""
    user = current_user(request)
    if not user["minecraft_uuid"]:
        fail(409, "not_linked", "Сначала привяжите аккаунт Minecraft — скин привязан к игровому профилю.")
    from .site_skin import clean_png
    database = request.app.state.database
    throttle(database, "skin-upload:" + user["id"], 12, 600)
    data = await request.json()
    preset = str(data.get("preset") or "").strip()
    if preset:
        known = next((entry for entry in SKIN_PRESETS if entry["id"] == preset), None)
        if known is None or data.get("image"):
            fail(400, "invalid_skin", "Выберите один скин из набора.")
        try:
            path = request.app.state.settings.frontend / "assets" / "skins" / (known["id"] + ".png")
            raw = path.read_bytes()
        except OSError:
            fail(404, "invalid_skin", "Файл набора не найден.")
        slim = known["slim"]
    else:
        try:
            raw = base64.b64decode(str(data.get("image") or ""), validate=True)
        except (ValueError, TypeError):
            fail(400, "invalid_skin", "Не удалось прочитать файл скина.")
        slim = data.get("slim") is True
    raw, width, height = await run_in_threadpool(clean_png, raw)
    # Legacy 64x32 has no narrow independent left arm layout.
    slim = slim and height == 64
    uuid_ = str(user["minecraft_uuid"])
    sha = hashlib.sha256(raw).hexdigest()
    now = int(time.time())
    with database.transaction() as db:
        db.execute(
            "INSERT INTO cm_site_skins(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)"
            " VALUES(%s,%s,%s,%s,%s,%s,%s,%s)"
            " ON CONFLICT(player_uuid) DO UPDATE SET texture=excluded.texture,slim=excluded.slim,"
            " bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,"
            " actor_id=excluded.actor_id",
            (uuid_, raw, 1 if slim else 0, len(raw), sha, now, now, user["id"]),
        )
    for key in list(SKIN_CACHE):
        if key.endswith(_skin_key(uuid_)):
            SKIN_CACHE.pop(key, None)
    database.audit(user, "account.skin", user["name"], details={"size": f"{width}×{height}", "slim": slim})
    return {"ok": True, **_skin_state(request, user)}


@router.delete("/api/v6/account/skin")
async def delete_skin(request: Request):
    """Вернуть стандартный вид: удалить загруженный скин."""
    user = current_user(request)
    if not user["minecraft_uuid"]:
        fail(409, "not_linked", "Аккаунт Minecraft не привязан.")
    with request.app.state.database.transaction() as db:
        db.execute("DELETE FROM cm_site_skins WHERE player_uuid=%s", (str(user["minecraft_uuid"]),))
    key = str(user["minecraft_uuid"]).replace("-", "").lower()
    for cached in list(SKIN_CACHE):
        if cached.endswith(key):
            SKIN_CACHE.pop(cached, None)
    request.app.state.database.audit(user, "account.skin.reset", user["name"])
    return {"ok": True}


# Набор готовых скинов: у аккаунта без лицензии нет своего официального скина,
# поэтому выбор должен быть прямо на сайте. Файлы — из стандартного набора
# Minecraft, они уже лежат в frontend/assets/skins.
SKIN_PRESETS = [
    {"id": "steve", "name": "Стив", "slim": False},
    {"id": "alex", "name": "Алекс", "slim": True},
    {"id": "ari", "name": "Ари", "slim": True},
    {"id": "efe", "name": "Эфе", "slim": True},
    {"id": "kai", "name": "Кай", "slim": False},
    {"id": "makena", "name": "Макена", "slim": True},
    {"id": "noor", "name": "Нур", "slim": True},
    {"id": "sunny", "name": "Санни", "slim": True},
    {"id": "zuri", "name": "Зури", "slim": False},
]


@router.get("/api/v6/skins/presets")
def skin_presets():
    """Готовые скины на выбор."""
    return {"presets": [
        {**item,
         "texture": f"/assets/skins/{item['id']}.png",
         "avatar": f"/assets/skins/{item['id']}-head.png"}
        for item in SKIN_PRESETS
    ]}


@router.post("/api/v6/admin/players/{player_id}/skin")
async def admin_set_player_skin(request: Request, player_id: str):
    """Сменить скин игроку: готовый из набора или свой PNG.

    Право players.moderate: скин — внешний вид, но всё равно действие над
    чужим аккаунтом, поэтому пишется в журнал.
    """
    from .site_skin import clean_png
    actor = current_user(request, "players.moderate", fresh=True)
    data = await request.json()
    with request.app.state.database.transaction() as db:
        target = db.execute("SELECT id, name, minecraft_uuid, role FROM cm_site_users WHERE id=%s"
                            , (player_id,)).fetchone()
        if not target:
            fail(404, "unknown_player", "Аккаунт не найден.")
        check_hierarchy(actor, dict(target))
        uuid_ = str(target["minecraft_uuid"] or "")
        if not uuid_:
            fail(409, "not_linked", "У игрока нет привязанного аккаунта Minecraft.")
        preset = str(data.get("preset") or "").strip()
        image = data.get("image")
        now = int(time.time())
        if data.get("reset") or (not preset and not image):
            db.execute("DELETE FROM cm_site_skins WHERE player_uuid=%s", (uuid_,))
            action = "admin.skin.reset"
        elif image:
            import base64
            try:
                raw = base64.b64decode(str(image), validate=True)
            except Exception:  # noqa: BLE001
                fail(400, "invalid_skin", "Не удалось прочитать файл скина.")
            raw, width, height = clean_png(raw)
            db.execute(
                "INSERT INTO cm_site_skins(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)"
                " VALUES(%s,%s,%s,%s,%s,%s,%s,%s)"
                " ON CONFLICT(player_uuid) DO UPDATE SET texture=excluded.texture,slim=excluded.slim,"
                " bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,"
                " actor_id=excluded.actor_id",
                (uuid_, raw, 1 if data.get("slim") is True and height == 64 else 0, len(raw),
                 hashlib.sha256(raw).hexdigest(), now, now, actor["id"]),
            )
            action = "admin.skin.upload"
        else:
            known = {item["id"]: item for item in SKIN_PRESETS}
            if preset not in known:
                fail(400, "invalid_skin", "Неизвестный скин из набора.")
            path = request.app.state.settings.frontend / "assets" / "skins" / f"{preset}.png"
            try:
                raw = path.read_bytes()
            except OSError:
                fail(404, "invalid_skin", "Файл набора не найден.")
            db.execute(
                "INSERT INTO cm_site_skins(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)"
                " VALUES(%s,%s,%s,%s,%s,%s,%s,%s)"
                " ON CONFLICT(player_uuid) DO UPDATE SET texture=excluded.texture,slim=excluded.slim,"
                " bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,"
                " actor_id=excluded.actor_id",
                (uuid_, raw, 1 if known[preset]["slim"] else 0, len(raw),
                 hashlib.sha256(raw).hexdigest(), now, now, actor["id"]),
            )
            action = "admin.skin.preset"
    key = uuid_.replace("-", "").lower()
    for cached in list(SKIN_CACHE):
        if cached.endswith(key):
            SKIN_CACHE.pop(cached, None)
    request.app.state.database.audit(actor, action, target["name"],
                                     details={"preset": preset, "playerId": player_id})
    stamp = f"?v={now}"
    return {"ok": True, "skin": None if action == "admin.skin.reset" else {
        "uuid": uuid_,
        "texture": f"/api/v6/skin/{key}/texture{stamp}",
        "avatar": f"/api/v6/skin/{key}/avatar{stamp}",
        "body": f"/api/v6/skin/{key}/body{stamp}",
        "source": "uploaded",
    }}


# Ключ для подписи текстур. Minecraft проверяет подпись профиля, даже когда
# сервер работает без лицензии, поэтому сайт подписывает текстуру сам.
SKIN_SIGN_KEY = None


def skin_signing_key(db):
    """Ключ подписи текстур: однажды созданный, дальше стабильный.

    Подпись нужна, чтобы клиент принял текстуру: он проверяет её наличие даже
    когда сервер работает без лицензии.
    """
    global SKIN_SIGN_KEY
    if SKIN_SIGN_KEY:
        return SKIN_SIGN_KEY
    value = os.getenv("SKIN_SIGN_KEY", "").strip()
    if not value:
        row = db.execute("SELECT value FROM cm_site_settings WHERE key=%s", ("skin.sign_key",)).fetchone()
        if row:
            value = row["value"]
        else:
            value = base64.b64encode(secrets.token_bytes(32)).decode()
            db.execute(
                "INSERT INTO cm_site_settings(key,value,updated_s,actor) VALUES(%s,%s,%s,%s)"
                " ON CONFLICT(key) DO NOTHING",
                ("skin.sign_key", value, int(time.time()), "system"),
            )
    SKIN_SIGN_KEY = value.encode()
    return SKIN_SIGN_KEY


SKIN_TIMEOUT = 8.0

# Откуда брать скин. Лицензии Mojang у игроков чаще всего нет, зато есть
# Ely.by или TLauncher — они отдают текстуру по нику и не требуют аккаунта.
SKIN_SOURCES = [
    ("ely", "Ely.by"),
    ("mojang", "Mojang"),
    ("tlauncher", "TLauncher"),
]


async def _http_json(url):
    if httpx is None:
        return None
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(SKIN_TIMEOUT, connect=4.0),
                                     follow_redirects=True) as client:
            response = await client.get(url)
            if response.status_code != 200 or not response.content:
                return None
            return response.json()
    except Exception:  # noqa: BLE001 — чужая сеть не должна ронять страницу
        return None


def _skin_from_textures(payload):
    """Разобрать ответ в формате {SKIN:{url, metadata}} — так отвечают все три."""
    if not isinstance(payload, dict):
        return None
    skin = payload.get("SKIN") or payload.get("skin")
    if not isinstance(skin, dict):
        return None
    url = skin.get("url")
    if not url:
        return None
    model = ((skin.get("metadata") or {}).get("model") or "classic").lower()
    return {"url": url, "slim": model == "slim"}


async def _lookup_ely(name):
    """Ely.by: текстура по нику, без своего аккаунта."""
    payload = await _http_json(
        f"https://skinsystem.ely.by/textures/{quote(name)}"
    )
    return _skin_from_textures(payload)


async def _lookup_tlauncher(name):
    """TLauncher отдаёт адрес картинки по нику."""
    payload = await _http_json(
        f"https://auth.tlauncher.org/skin/profile/texture/login/{quote(name)}"
    )
    found = _skin_from_textures(payload)
    if not found:
        return None
    found["url"] = found["url"].replace("http://", "https://", 1)
    return found


async def _lookup_mojang(name):
    """Mojang: текстура лежит в подписанном свойстве профиля."""
    if httpx is None:
        return None
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(SKIN_TIMEOUT, connect=4.0),
                                     follow_redirects=True) as client:
            found = await client.get(
                f"https://api.mojang.com/users/profiles/minecraft/{quote(name)}"
            )
            if found.status_code != 200 or not found.content:
                return None
            uuid_hex = found.json().get("id", "")
            if len(uuid_hex) != 32:
                return None
            full = await client.get(
                f"https://sessionserver.mojang.com/session/minecraft/profile/{uuid_hex}"
            )
            if full.status_code != 200:
                return None
            data = full.json()
    except Exception:  # noqa: BLE001
        return None
    for prop in data.get("properties") or []:
        if prop.get("name") != "textures":
            continue
        try:
            payload = json.loads(base64.b64decode(prop.get("value") or ""))
        except Exception:  # noqa: BLE001
            continue
        skin = (payload.get("textures") or {}).get("SKIN")
        if not skin or not skin.get("url"):
            continue
        model = ((skin.get("metadata") or {}).get("model") or "classic").lower()
        return {"url": skin["url"], "slim": model == "slim"}
    return None


LOOKUPS = {"ely": _lookup_ely, "mojang": _lookup_mojang, "tlauncher": _lookup_tlauncher}


async def _find_skin(name, source=None):
    """Найти скин по нику. Без указания источника проверяем все по порядку.

    Порядок не случайный: Ely.by первым, потому что лицензии Mojang у игроков
    чаще нет, а сменить скин там можно бесплатно.
    """
    order = [source] if source in LOOKUPS else [key for key, _ in SKIN_SOURCES]
    async def bounded(key):
        try:
            return key, await asyncio.wait_for(LOOKUPS[key](name), timeout=SKIN_TIMEOUT)
        except Exception:  # noqa: BLE001
            return key, None
    for key, found in await asyncio.gather(*(bounded(k) for k in order)):
        if found:
            return key, found
    return None, None


async def _download_texture(url):
    """Скачать саму картинку скина."""
    body, _ = await _skin_fetch([url])
    return body


async def detect_skin_source(name):
    """Проверить, где у игрока есть скин: показывает это в кабинете."""
    found = []
    for key, title in SKIN_SOURCES:
        try:
            result = await asyncio.wait_for(LOOKUPS[key](name), timeout=SKIN_TIMEOUT)
        except Exception:  # noqa: BLE001
            result = None
        if result:
            found.append({"id": key, "title": title})
    return found


async def refresh_skin_from_source(db, user_row, force=False):
    """Обновить скин с источника, если ник сменился или скин устарел.

    Ник и скин меняют в лаунчере или на Ely.by, а не здесь, поэтому сайт
    проверяет источник сам. Опрос идёт не чаще SKIN_REFRESH_AFTER секунд,
    чтобы не дёргать чужой сервис на каждый вход.
    """
    uuid_ = str(user_row["minecraft_uuid"] or "")
    nick = str(user_row.get("premium_name") or user_row["minecraft_name"] or "")
    if not uuid_ or not nick:
        return None
    now = int(time.time())
    stored = db.execute("SELECT updated_s, actor_id FROM cm_site_skins WHERE player_uuid=%s", (uuid_,)).fetchone()
    if stored and not force and str(stored["actor_id"]) not in LOOKUPS:
        return None  # preserve an explicitly selected website skin
    if stored and not force and now - int(stored["updated_s"]) < SKIN_REFRESH_AFTER:
        return None
    source = str(user_row.get("skin_source") or "") or None
    key, found = await _find_skin(nick, source)
    if not found:
        return None
    raw = await _download_texture(found["url"])
    if not raw:
        return None
    try:
        _validate_skin(raw)
    except HTTPException:
        return None
    db.execute(
        "INSERT INTO cm_site_skins(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)"
        " VALUES(%s,%s,%s,%s,%s,%s,%s,%s)"
        " ON CONFLICT(player_uuid) DO UPDATE SET texture=excluded.texture,slim=excluded.slim,"
        " bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,actor_id=excluded.actor_id",
        (uuid_, raw, 1 if found["slim"] else 0, len(raw),
         hashlib.sha256(raw).hexdigest(), now, now, key),
    )
    db.execute("UPDATE cm_site_users SET skin_source=%s, updated_s=%s WHERE minecraft_uuid=%s",
               (key, now, uuid_))
    cache_key = uuid_.replace("-", "").lower()
    for cached in list(SKIN_CACHE):
        if cached.endswith(cache_key):
            SKIN_CACHE.pop(cached, None)
    return {"changed": True, "source": key}


@router.get("/api/v6/account/skin-source")
async def my_skin_source(request: Request):
    """Где у игрока нашёлся скин: Ely.by, Mojang или TLauncher."""
    user = current_user(request)
    nick = user.get("premium_name") or user["minecraft_name"]
    if not nick:
        fail(409, "not_linked", "Сначала привяжите аккаунт Minecraft.")
    found = await detect_skin_source(nick)
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT skin_source FROM cm_site_users WHERE id=%s", (user["id"],)).fetchone()
    return {"name": nick, "available": found,
            "current": (row["skin_source"] if row else "") or "",
            "connected": bool(found)}


@router.post("/api/v6/account/skin-source")
async def refresh_my_skin(request: Request):
    """Apply a verified source only after a real skin was obtained."""
    user = current_user(request)
    uuid_ = user["minecraft_uuid"]
    if not uuid_:
        fail(409, "not_linked", "Сначала привяжите аккаунт Minecraft.")
    database = request.app.state.database
    data = await require_json_object(request)
    throttle(database, "skin-source:" + user["id"], 10, 600)
    requested = str(data.get("source") or "").strip() or None
    if requested and requested != "auto" and requested not in LOOKUPS:
        fail(400, "invalid_source", "Неизвестный источник скина.")
    nick = str(data.get("name") or user.get("premium_name") or user["minecraft_name"] or "").strip()
    if not re.fullmatch(r"[A-Za-z0-9_]{1,32}", nick):
        fail(400, "invalid_skin_name", "Укажите Minecraft-ник из букв, цифр и подчёркиваний.")
    source = None if requested == "auto" else requested or (user.get("skin_source") or None)
    with database.transaction() as db:
        previous = db.execute("SELECT actor_id,sha256,updated_s FROM cm_site_skins WHERE player_uuid=%s", (uuid_,)).fetchone()

    # Do not keep a database transaction open while waiting on external sources.
    provider, found = await _find_skin(nick, source)
    if provider not in LOOKUPS or not found:
        fail(404, "skin_source_empty", "У источника нет этого скина. Текущий скин сохранён.")
    downloaded = await _download_texture(found["url"])
    if not downloaded:
        fail(502, "skin_source_unavailable", "Источник не отдал текстуру. Текущий скин сохранён.")
    from .site_skin import clean_png
    try:
        raw, _, height = await run_in_threadpool(clean_png, downloaded)
    except HTTPException:
        fail(502, "skin_source_invalid", "Источник отдал повреждённую текстуру. Текущий скин сохранён.")
    slim = bool(found.get("slim")) and height == 64
    now = int(time.time())
    sha = hashlib.sha256(raw).hexdigest()
    with database.transaction() as db:
        active_user = db.execute("SELECT minecraft_uuid,premium_name,skin_source FROM cm_site_users WHERE id=%s AND enabled=1 FOR UPDATE",
                                 (user["id"],)).fetchone()
        if (not active_user or active_user["minecraft_uuid"] != uuid_
                or active_user["premium_name"] != user.get("premium_name")
                or active_user["skin_source"] != user.get("skin_source")):
            fail(409, "skin_source_changed", "Профиль изменился. Обновите страницу и повторите.")
        insert = ("INSERT INTO cm_site_skins(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)"
                  " VALUES(%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(player_uuid) ")
        values = (uuid_, raw, 1 if slim else 0, len(raw), sha, now, now, provider)
        if previous is None:
            written = db.execute(insert + "DO NOTHING", values)
        else:
            written = db.execute(insert + "DO UPDATE SET texture=excluded.texture,slim=excluded.slim,"
                " bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,actor_id=excluded.actor_id"
                " WHERE cm_site_skins.actor_id=%s AND cm_site_skins.sha256=%s AND cm_site_skins.updated_s=%s",
                (*values, previous["actor_id"], previous["sha256"], previous["updated_s"]))
        if written.rowcount != 1:
            fail(409, "skin_source_changed", "Скин уже сменился. Обновите страницу и повторите.")
        db.execute("UPDATE cm_site_users SET premium_name=%s,skin_source=%s,updated_s=%s WHERE id=%s",
                   (nick, provider, now, user["id"]))

    for cached in list(SKIN_CACHE):
        if cached.endswith(_skin_key(uuid_)):
            SKIN_CACHE.pop(cached, None)
    skin = _saved_skin(uuid_, slim, sha, uploaded=False)
    skin["source"] = "external"
    return {"ok": True, "skin": skin}


@router.get("/api/v6/skin/{uuid}/profile")
async def skin_profile(request: Request, uuid: str):
    """Профиль текстур для игрового сервера: value + signature.

    Игровой плагин спрашивает этот адрес при входе игрока. Если у аккаунта
    указан лицензионный ник, скин обновляется здесь же — поэтому смена ника
    в лаунчере подхватывается при следующем заходе в игру.
    """
    key = _skin_key(uuid)
    if not key:
        fail(404, "no_skin", "Скин не найден.")
    _rate_skin(request, "pr:" + key)
    uuid_full = key[:8] + "-" + key[8:12] + "-" + key[12:16] + "-" + key[16:20] + "-" + key[20:]
    game_name = (request.query_params.get("name") or "").strip()
    with request.app.state.database.transaction() as db:
        user_row = db.execute(
            "SELECT minecraft_uuid, minecraft_name, premium_name, skin_source"
            " FROM cm_site_users WHERE minecraft_uuid=%s",
            (uuid_full,),
        ).fetchone()
        if not user_row and game_name:
            # Игрок ещё не привязал аккаунт, но зашёл в игру: запоминаем ник,
            # чтобы скин с Ely.by или TLauncher подтянулся и в кабинет.
            db.execute(
                "INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,"
                "minecraft_uuid,minecraft_name,created_s,updated_s)"
                " VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(name_norm) DO NOTHING",
                ("mc:" + key, game_name, "mc:" + game_name.lower(), game_name,
                 "!game-only", uuid_full, game_name, int(time.time()), int(time.time())),
            )
            user_row = db.execute(
                "SELECT minecraft_uuid, minecraft_name, premium_name, skin_source"
                " FROM cm_site_users WHERE minecraft_uuid=%s",
                (uuid_full,),
            ).fetchone()
        if user_row and not user_row["premium_name"] and user_row["minecraft_name"]:
            db.execute("UPDATE cm_site_users SET premium_name=%s WHERE minecraft_uuid=%s",
                       (user_row["minecraft_name"], uuid_full))
            user_row = db.execute(
                "SELECT minecraft_uuid, minecraft_name, premium_name, skin_source"
                " FROM cm_site_users WHERE minecraft_uuid=%s",
                (uuid_full,),
            ).fetchone()
        if user_row:
            try:
                await refresh_skin_from_source(db, dict(user_row))
            except Exception:  # noqa: BLE001 — недоступный источник не должен ломать вход
                pass
        row = db.execute("SELECT texture, slim, updated_s FROM cm_site_skins WHERE player_uuid=%s",
                         (uuid_full,)).fetchone()
    if not row:
        return {"ok": True, "texture": None, "signature": None,
                "model": "classic", "source": "none"}
    model = "slim" if row["slim"] else "classic"
    payload = {
        "timestamp": int(row["updated_s"]),
        "profileId": key,
        "profileName": "",
        "signatureRequired": True,
        "textures": {"SKIN": {"url": f"https://copimine.ru/api/v6/skin/{key}/texture",
                              "metadata": {"model": model}}},
    }
    encoded = base64.b64encode(json.dumps(payload, separators=(",", ":")).encode()).decode()
    with request.app.state.database.transaction() as db:
        signing = skin_signing_key(db)
    signature = base64.b64encode(hmac.new(signing, encoded.encode(), hashlib.sha256).digest()).decode()
    return {"ok": True, "texture": encoded, "signature": signature,
            "model": model, "source": "uploaded"}


@router.get("/api/v6/skin/{uuid}/texture")
async def skin_texture(request: Request, uuid: str):
    """Текстура скина 64×64: сначала загруженная игроком, иначе из сервиса."""
    key = _skin_key(uuid)
    if not key:
        fail(404, "no_skin", "Скин не найден.")
    _rate_skin(request, "tex:" + key)
    cached, mime = _skin_cache_get("t:" + key)
    if cached:
        return Response(cached, media_type=mime, headers={"Cache-Control": "public, max-age=600"})
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT texture, slim FROM cm_site_skins WHERE player_uuid=%s",
                         (f"{key[:8]}-{key[8:12]}-{key[12:16]}-{key[16:20]}-{key[20:]}",)).fetchone()
    if row:
        body, mime = _texture_bytes(row["texture"]), "image/png"
    else:
        body, mime = await _skin_fetch([
            f"https://mc-heads.net/skin/{key}",
            f"https://minotar.net/skin/{key}",
        ])
    if not body:
        fail(404, "no_skin", "Для этого аккаунта нет скина.")
    _skin_cache_put("t:" + key, body, mime)
    return Response(body, media_type=mime,
                    headers={"Cache-Control": "public, max-age=600",
                             "X-Skin-Source": "uploaded" if row else "remote"})


@router.get("/api/v6/skin/{uuid}/avatar")
async def skin_avatar(request: Request, uuid: str):
    """Аватар для списков и карточек: работает и без лицензии, и без сети."""
    key = _skin_key(uuid)
    if not key:
        fail(404, "no_skin", "Скин не найден.")
    _rate_skin(request, "av:" + key)
    cached, mime = _skin_cache_get("a:" + key)
    if cached:
        return Response(cached, media_type=mime, headers={"Cache-Control": "public, max-age=600"})
    uuid_full = key[:8] + "-" + key[8:12] + "-" + key[12:16] + "-" + key[16:20] + "-" + key[20:]
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT texture FROM cm_site_skins WHERE player_uuid=%s", (uuid_full,)).fetchone()
    # Своя текстура важнее любых сервисов: голову рисуем из неё сами.
    texture = _texture_bytes(row["texture"]) if row else None
    if not texture:
        texture, _ = await _skin_fetch([
            f"https://mc-heads.net/skin/{key}",
            f"https://minotar.net/skin/{key}",
        ])
    head = _render_head(texture) if texture and (row or len(texture) >= SKIN_PLACEHOLDER_BYTES) else None
    if head:
        _skin_cache_put("a:" + key, head, "image/png")
        return Response(head, media_type="image/png",
                        headers={"Cache-Control": "public, max-age=600", "X-Skin-Source": "rendered"})
    body, mime = await _skin_fetch([
        f"https://mc-heads.net/avatar/{key}/64",
        f"https://minotar.net/helm/{key}/64",
    ])
    # Короткий ответ сервиса — стандартная голова, а не скин игрока.
    if not body or len(body) < SKIN_PLACEHOLDER_BYTES:
        body, mime = _skin_letter_avatar(key)
    _skin_cache_put("a:" + key, body, mime)
    return Response(body, media_type=mime, headers={"Cache-Control": "public, max-age=600"})


@router.get("/api/v6/skin/{uuid}/body")
async def skin_body(request: Request, uuid: str):
    """Полное тело игрока для витрины и карточки."""
    key = _skin_key(uuid)
    if not key:
        fail(404, "no_skin", "Скин не найден.")
    _rate_skin(request, "bd:" + key)
    uuid_full = key[:8] + "-" + key[8:12] + "-" + key[12:16] + "-" + key[16:20] + "-" + key[20:]
    with request.app.state.database.transaction() as db:
        picked = db.execute("SELECT texture, slim, sha256 FROM cm_site_skins WHERE player_uuid=%s", (uuid_full,)).fetchone()
    if picked:
        from .site_skin import front
        cache_key = f"b-local:{picked['sha256']}:{picked['slim']}:{key}"
        cached, _ = _skin_cache_get(cache_key)
        if cached is None:
            image = _texture_bytes(picked["texture"])
            try:
                cached = await run_in_threadpool(front, image, bool(picked["slim"]))
            except (OSError, ValueError, SyntaxError):
                cached = None
            if cached:
                _skin_cache_put(cache_key, cached, "image/png")
        if cached:
            return Response(cached, media_type="image/png",
                            headers={"Cache-Control": "public, max-age=60", "X-Skin-Source": "uploaded"})
    cached, mime = _skin_cache_get("b:" + key)
    if cached:
        return Response(cached, media_type=mime, headers={"Cache-Control": "public, max-age=600"})
    body, mime = await _skin_fetch([
        f"https://mc-heads.net/body/{key}/right",
        f"https://minotar.net/armor/body/{key}/192",
    ])
    if not body:
        fail(404, "no_skin", "Для этого аккаунта нет скина.")
    _skin_cache_put("b:" + key, body, mime)
    return Response(body, media_type=mime, headers={"Cache-Control": "public, max-age=600"})


def player_balances(db, rows):
    """Балансы привязанных игроков одним запросом.

    AR лежит в банковских счетах по игровому UUID, донат-валюта — в счетах
    доната. Аккаунты без привязки баланса не имеют, поэтому их не запрашиваем.
    """
    uuids = sorted({str(row["minecraft_uuid"]) for row in rows if row["minecraft_uuid"]})
    if not uuids:
        return {}
    marks = ",".join(["%s"] * len(uuids))
    found = {}
    for row in db.execute(
        f"SELECT owner_uuid, currency, balance FROM cmv4_bank_accounts "
        f"WHERE currency='AR' AND status='ACTIVE' AND owner_uuid IN ({marks})", tuple(uuids)
    ).fetchall():
        found[("AR", str(row["owner_uuid"]))] = int(row["balance"] or 0)
    for row in db.execute(
        f"SELECT player_uuid, balance FROM donation_accounts WHERE player_uuid IN ({marks})", tuple(uuids)
    ).fetchall():
        found[("DONATION", str(row["player_uuid"]))] = int(row["balance"] or 0)
    return found


@router.get("/api/v7/bootstrap")
def bootstrap(request: Request):
    user = request.state.user
    return {"csrf": request.state.csrf, "user": review_user(user) if user else None, "workspace": build_state(request), "personal": {"preferences": json.loads(user["preferences"]) if user else {}}, "maintenance": request.app.state.database.setting("maintenance", {"enabled": False}), "production": True}


@router.post("/api/v7/login")
async def review_login(request: Request, response: Response):
    result = await login(request, response)
    user = target_user(request.app.state.database, result["user"]["id"])
    return {**result, "user": review_user(user)}


@router.post("/api/v7/logout")
def review_logout(request: Request, response: Response):
    return logout(request, response)


@router.post("/api/v7/personal")
async def personal(request: Request):
    user = current_user(request)
    data = await request.json()
    allowed = {"theme", "animations", "reducedMotion", "notifyTransfers", "cookies", "rememberCart"}
    preferences = {key: value for key, value in data.get("preferences", {}).items() if key in allowed and isinstance(value, (str, bool, dict))}
    if len(json.dumps(preferences)) > 4096:
        fail(400, "invalid_preferences", "Настройки слишком большие.")
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_users SET preferences=%s,updated_s=%s WHERE id=%s", (json.dumps(preferences), int(time.time()), user["id"]))
    return {"ok": True}


@router.post("/api/v7/workspace")
async def workspace(request: Request):
    current_user(request, "content.manage")
    data = await request.json()
    if any(key not in {"pages", "gallery", "faq"} for key in data):
        fail(400, "authoritative_state", "Игроки, права, деньги и инвентари изменяются только отдельными защищёнными операциями.")
    return await save_content(request, data)


@router.post("/api/v7/profile")
@router.patch("/api/v6/account/profile")
async def profile(request: Request):
    user = current_user(request)
    data = await request.json()
    name = str(data.get("displayName", user["display_name"])).strip()
    if not 1 <= len(name) <= 32:
        fail(400, "invalid_profile", "Отображаемое имя: от 1 до 32 символов.")
    if "email" in data and str(data["email"]).lower() != user["email"].lower():
        fail(400, "invalid_profile", "В этой форме можно изменить только отображаемое имя.")
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_users SET display_name=%s,updated_s=%s WHERE id=%s", (name, int(time.time()), user["id"]))
    return {"ok": True, "user": review_user(target_user(request.app.state.database, user["id"]))}


@router.post("/api/v7/password")
@router.post("/api/v6/account/password")
async def password(request: Request):
    user = current_user(request)
    data = await request.json()
    throttle(request.app.state.database, "password:" + user["id"], 5)
    if not verify_password(data.get("current", data.get("currentPassword", "")), user["password_hash"]):
        fail(401, "invalid_credentials", "Текущий пароль указан неверно.")
    encoded = hash_password(data.get("password", ""))
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_users SET password_hash=%s,updated_s=%s WHERE id=%s", (encoded, now, user["id"]))
        db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s AND token_hash<>%s", (now, user["id"], request.state.session["token_hash"]))
    request.app.state.database.audit(user, "password.changed", user["name"])
    add_notification(request.app.state.database, user["id"], "Пароль изменён", "Пароль аккаунта CopiMine обновлён.", f"password:{user['id']}:{now}", "#settings/security")
    return {"ok": True, "user": review_user(user)}


@router.post("/api/v6/account/sessions/{identifier}/revoke")
def revoke_account_session(identifier: str, request: Request):
    user = current_user(request)
    if not re.fullmatch(r"[a-f0-9]{20}", identifier):
        fail(404, "not_found", "Сеанс не найден.")
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT token_hash FROM cm_site_sessions WHERE user_id=%s AND substr(token_hash,1,20)=%s AND revoked_s=0 AND token_hash<>%s", (user["id"], identifier, request.state.session["token_hash"])).fetchone()
        if not row:
            fail(404, "not_found", "Сеанс не найден или это текущее устройство.")
        db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE token_hash=%s", (now, row["token_hash"]))
    request.app.state.database.audit(user, "session.revoked", identifier)
    return {"ok": True}


@router.post("/api/v6/account/sessions/revoke-others")
def revoke_other_account_sessions(request: Request):
    user = current_user(request)
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        cursor = db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s AND revoked_s=0 AND token_hash<>%s", (now, user["id"], request.state.session["token_hash"]))
        revoked = cursor.rowcount
    request.app.state.database.audit(user, "sessions.revoked_others", user["id"], details={"count": revoked})
    return {"ok": True, "revoked": revoked}


@router.post("/api/v6/account/export")
def export_account(request: Request):
    """Returns everything the site stores about the caller as one JSON document."""
    user = current_user(request, fresh=True)
    database = request.app.state.database
    with database.transaction() as db:
        tickets = db.execute("SELECT id,title,body,type,status,created_s,updated_s FROM cm_site_tickets WHERE user_id=%s ORDER BY created_s", (user["id"],)).fetchall()
        messages = db.execute("SELECT m.ticket_id,m.actor_name,m.actor_role,m.body,m.created_s FROM cm_site_ticket_messages m JOIN cm_site_tickets t ON t.id=m.ticket_id WHERE t.user_id=%s ORDER BY m.created_s", (user["id"],)).fetchall()
        receipts = db.execute("SELECT key,operation,status,result,created_s FROM cm_site_receipts WHERE actor_id=%s ORDER BY created_s", (user["id"],)).fetchall()
        sessions = db.execute("SELECT created_s,expires_s,revoked_s,ip,user_agent FROM cm_site_sessions WHERE user_id=%s ORDER BY created_s DESC", (user["id"],)).fetchall()
        logins = db.execute("SELECT result,ip,user_agent,created_s FROM cm_site_login_events WHERE user_id=%s ORDER BY created_s DESC LIMIT 500", (user["id"],)).fetchall()
        notifications = db.execute("SELECT title,body,created_s,read_s FROM cm_site_notifications WHERE user_id=%s ORDER BY created_s DESC", (user["id"],)).fetchall()
    database.audit(user, "account.exported", user["id"])
    return {
        "exportedAt": int(time.time() * 1000),
        "account": {key: user[key] for key in ("id", "name", "display_name", "email", "role", "created_s", "last_login_s", "minecraft_uuid", "minecraft_name", "email_verified") if key in user.keys()},
        "preferences": user["preferences"],
        "tickets": [dict(row) for row in tickets],
        "ticketMessages": [dict(row) for row in messages],
        "orders": [dict(row) for row in receipts],
        "sessions": [dict(row) for row in sessions],
        "logins": [dict(row) for row in logins],
        "notifications": [dict(row) for row in notifications],
    }


@router.post("/api/v6/account/delete")
async def delete_account(request: Request, response: Response):
    """Anonymises the account. Financial receipts and the audit trail stay for legal reasons.

    The anonymised row keeps its id so receipts, audit entries and legacy links stay
    resolvable, but every identifying column is replaced. Columns declared NOT NULL
    receive tombstones, never NULL: email_norm is UNIQUE, so each alias gets its own.
    """
    user = current_user(request, fresh=True)
    data = await request.json()
    throttle(request.app.state.database, "account-delete:" + user["id"], 5, 3600)
    if data.get("confirm") != "УДАЛИТЬ":
        fail(400, "confirm_required", "Введите слово УДАЛИТЬ, чтобы подтвердить.")
    if not verify_password(data.get("password", ""), user["password_hash"]):
        fail(401, "invalid_credentials", "Пароль указан неверно.")
    if user["role"] == "owner":
        fail(409, "owner_transfer_required", "Сначала передайте владение другому аккаунту.")
    database = request.app.state.database
    now = int(time.time())
    alias = "deleted_" + uuid.uuid4().hex[:8]
    database.audit(user, "account.deleted", user["name"], details={"alias": alias})
    from .attachments import _root as _attachment_root
    files_root = _attachment_root(request)
    tombstone_email = alias + "@deleted.invalid"
    with database.transaction() as db:
        for row in db.execute("SELECT f.id,f.mime FROM cm_site_ticket_files f JOIN cm_site_tickets t ON t.id=f.ticket_id WHERE t.user_id=%s", (user["id"],)).fetchall():
            from .attachments import ALLOWED as _attachment_types
            (files_root / (row["id"] + _attachment_types.get(row["mime"], ""))).unlink(missing_ok=True)
        db.execute("DELETE FROM cm_site_ticket_files WHERE ticket_id IN (SELECT id FROM cm_site_tickets WHERE user_id=%s)", (user["id"],))
        db.execute("DELETE FROM cm_site_ticket_messages WHERE ticket_id IN (SELECT id FROM cm_site_tickets WHERE user_id=%s)", (user["id"],))
        db.execute("DELETE FROM cm_site_tickets WHERE user_id=%s", (user["id"],))
        for table in ("cm_site_notifications", "cm_site_backup_codes", "cm_site_login_events"):
            db.execute("DELETE FROM " + table + " WHERE user_id=%s", (user["id"],))
        db.execute("DELETE FROM cm_site_oauth WHERE user_id=%s", (user["id"],))
        db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s AND revoked_s=0", (now, user["id"]))
        db.execute(
            "UPDATE cm_site_users SET name=%s,name_norm=%s,display_name=%s,email=%s,email_norm=%s,"
            "password_hash=%s,minecraft_uuid='',minecraft_name='',totp_secret='',"
            "pending_totp='',preferences='{}',enabled=0,updated_s=%s,blocked_reason=%s,blocked_until_s=%s WHERE id=%s",
            (alias, alias, "Удалённый аккаунт", tombstone_email, tombstone_email,
             hash_password(secrets.token_urlsafe(48)), now, "account.deleted", now + 315360000, user["id"]),
        )
    response.delete_cookie(COOKIE, path="/", secure=request.app.state.settings.secure_cookies, httponly=True, samesite="lax")
    return {"ok": True, "alias": alias}


@router.post("/api/v7/dismiss-hint")
def dismiss_hint(request: Request):
    current_user(request)
    return {"ok": True}


@router.post("/api/v7/unlink")
async def unlink(request: Request):
    user = current_user(request, fresh=True)
    data = await request.json()
    if data.get("kind") != "email":
        fail(400, "invalid_connection", "Неизвестный способ входа.")
    fail(409, "recovery_contact_required", "Сначала подтвердите новый адрес почты. Контакт для восстановления должен сохраняться.")


@router.post("/api/v6/tickets")
async def create_ticket(request: Request):
    user = current_user(request)
    throttle(request.app.state.database, "ticket:" + user["id"], 10, 3600)
    data = await request.json()
    title, body = str(data.get("title", "")).strip(), str(data.get("body", "")).strip()
    if not 3 <= len(title) <= 160 or not 5 <= len(body) <= 6000:
        fail(400, "invalid_ticket", "Заполните тему и описание обращения.")
    ticket = {"id": uuid.uuid4().hex, "title": title, "body": body, "type": str(data.get("type", "support"))[:32], "player": user["name"], "priority": "normal", "status": "open"}
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        db.execute("INSERT INTO cm_site_tickets(id,user_id,title,body,type,status,created_s,updated_s,priority) VALUES(%s,%s,%s,%s,%s,'open',%s,%s,'normal')", (ticket["id"], user["id"], title, body, ticket["type"], now, now))
        db.execute("INSERT INTO cm_site_ticket_messages(id,ticket_id,actor_id,actor_name,actor_role,body,created_s) VALUES(%s,%s,%s,%s,'player',%s,%s)", (uuid.uuid4().hex, ticket["id"], user["id"], user["display_name"] or user["name"], body, int(time.time() * 1000)))
    request.app.state.database.audit(user, "ticket.created", ticket["id"])
    notify_staff(request.app.state.database, user["id"], "tickets.manage", "Новое обращение",
                 f"{user['display_name'] or user['name']}: «{title}».",
                 f"ticket-new:{ticket['id']}", f"#admin/requests?status=open")
    return {"ok": True, "ticket": ticket}


@router.post("/api/v6/tickets/{identifier}/messages")
async def add_ticket_message(identifier: str, request: Request):
    user = current_user(request)
    data = await request.json()
    body = str(data.get("body", "")).strip()
    if not 3 <= len(body) <= 6000:
        fail(400, "invalid_ticket_message", "Сообщение должно содержать от 3 до 6000 символов.")
    throttle(request.app.state.database, "ticket-message:" + user["id"], 20, 3600)
    now = int(time.time())
    message_id = uuid.uuid4().hex
    with request.app.state.database.transaction() as db:
        ticket = db.execute("SELECT id,status FROM cm_site_tickets WHERE id=%s AND user_id=%s", (identifier, user["id"])).fetchone()
        if not ticket:
            fail(404, "not_found", "Обращение не найдено.")
        if ticket["status"] == "closed":
            fail(409, "ticket_closed", "Обращение закрыто. Создай новое, если вопрос остался.")
        previous = db.execute("SELECT max(created_s) AS created_s FROM cm_site_ticket_messages WHERE ticket_id=%s", (identifier,)).fetchone()["created_s"] or 0
        message_at = max(int(time.time() * 1000), previous + 1)
        db.execute("INSERT INTO cm_site_ticket_messages(id,ticket_id,actor_id,actor_name,actor_role,body,created_s) VALUES(%s,%s,%s,%s,'player',%s,%s)", (message_id, identifier, user["id"], user["display_name"] or user["name"], body, message_at))
        db.execute("UPDATE cm_site_tickets SET status='open',updated_s=%s WHERE id=%s", (now, identifier))
    request.app.state.database.audit(user, "ticket.message", identifier)
    return {"ok": True, "message": {"id": message_id, "actorId": user["id"], "actor": user["display_name"] or user["name"], "role": "player", "body": body, "at": message_at}}


@router.patch("/api/v6/admin/tickets/{identifier}")
async def reply_ticket(identifier: str, request: Request):
    user = current_user(request, "tickets.manage")
    data = await request.json()
    reply, status = str(data.get("reply", "")).strip(), data.get("status", "open")
    priority = data.get("priority", "normal")
    if len(reply) > 6000 or status not in {"open", "review", "closed", "in_progress", "resolved", "answered"} or priority not in {"low", "normal", "high", "urgent"}:
        fail(400, "invalid_ticket", "Проверьте ответ и статус обращения.")
    with request.app.state.database.transaction() as db:
        ticket = db.execute("SELECT id,user_id,title FROM cm_site_tickets WHERE id=%s", (identifier,)).fetchone()
        if not ticket:
            fail(404, "not_found", "Обращение не найдено.")
        updated = int(time.time())
        if reply:
            db.execute("UPDATE cm_site_tickets SET reply=%s,status=%s,priority=%s,updated_s=%s,first_reply_s=CASE WHEN first_reply_s=0 THEN %s ELSE first_reply_s END WHERE id=%s", (reply, status, priority, updated, updated, identifier))
            previous = db.execute("SELECT max(created_s) AS created_s FROM cm_site_ticket_messages WHERE ticket_id=%s", (identifier,)).fetchone()["created_s"] or 0
            message_at = max(int(time.time() * 1000), previous + 1)
            db.execute("INSERT INTO cm_site_ticket_messages(id,ticket_id,actor_id,actor_name,actor_role,body,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s)", (uuid.uuid4().hex, identifier, user["id"], user["display_name"] or user["name"], user["role"], reply, message_at))
        else:
            db.execute("UPDATE cm_site_tickets SET status=%s,priority=%s,updated_s=%s WHERE id=%s", (status, priority, updated, identifier))
    request.app.state.database.audit(user, "ticket.replied" if reply else "ticket.updated", identifier, details={"status": status, "priority": priority})
    if reply:
        add_notification(request.app.state.database, ticket["user_id"], "Ответ по обращению", f"Команда ответила на обращение «{ticket['title']}».", f"ticket-reply:{identifier}:{uuid.uuid4().hex}", f"#account/support?ticket={quote(identifier, safe='')}")
    return {"ok": True}


@router.get("/api/v6/admin/ticket-templates")
def list_ticket_templates(request: Request):
    current_user(request, "tickets.manage")
    with request.app.state.database.transaction() as db:
        rows = db.execute("SELECT id,title,body,actor_name,created_s FROM cm_site_ticket_templates"
                          " ORDER BY created_s DESC LIMIT 100").fetchall()
    return {"templates": [{"id": row["id"], "title": row["title"], "body": row["body"],
                           "actor": row["actor_name"], "at": row["created_s"] * 1000} for row in rows]}


@router.post("/api/v6/admin/ticket-templates")
async def create_ticket_template(request: Request):
    user = current_user(request, "tickets.manage")
    data = await request.json()
    title = str(data.get("title", "")).strip()
    body = str(data.get("body", "")).strip()
    if not 2 <= len(title) <= 120 or not 3 <= len(body) <= 6000:
        fail(400, "invalid_template", "Название — от 2 до 120 символов, текст — от 3 до 6000.")
    if any(c in title + body for c in "\x00"):
        fail(400, "invalid_template", "В шаблоне недопустимые символы.")
    template_id = uuid.uuid4().hex
    with request.app.state.database.transaction() as db:
        db.execute("INSERT INTO cm_site_ticket_templates(id,title,body,actor_id,actor_name,created_s)"
                   " VALUES(%s,%s,%s,%s,%s,%s)",
                   (template_id, title, body, user["id"], user["display_name"] or user["name"], int(time.time())))
    request.app.state.database.audit(user, "ticket.template", template_id, details={"title": title})
    return {"ok": True, "template": {"id": template_id, "title": title, "body": body}}


@router.delete("/api/v6/admin/ticket-templates/{identifier}")
def delete_ticket_template(identifier: str, request: Request):
    user = current_user(request, "tickets.manage")
    with request.app.state.database.transaction() as db:
        deleted = db.execute("DELETE FROM cm_site_ticket_templates WHERE id=%s", (identifier,))
        if deleted.rowcount != 1:
            fail(404, "not_found", "Шаблон не найден.")
    request.app.state.database.audit(user, "ticket.template.deleted", identifier)
    return {"ok": True}


@router.get("/api/v6/admin/roles")
def admin_roles(request: Request):
    """Настоящая матрица прав: то же, что проверяет сервер, а не текст в вёрстке."""
    current_user(request, "players.view")
    with request.app.state.database.transaction() as db:
        rows = db.execute("SELECT role,count(*) AS n FROM cm_site_users WHERE enabled=1 GROUP BY role").fetchall()
    counts = {row["role"]: int(row["n"]) for row in rows}
    return {"roles": [
        {"id": role, "rank": RANK[role], "permissions": list(PERMISSIONS.get(role, [])),
         "accounts": counts.get(role, 0)}
        for role in sorted(RANK, key=lambda name: RANK[name], reverse=True)
    ]}


def _player_rows(actor, query="", role="", only="", limit=500):
    """Выборка игроков с поиском по логину, почте, отображаемому имени, нику и UUID Minecraft."""
    where, params = [], []
    text = str(query or "").strip()
    if text:
        safe = text.lower().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        like = "%" + safe + "%"
        where.append("(lower(name) LIKE %s ESCAPE '\\' OR lower(display_name) LIKE %s ESCAPE '\\' "
                     "OR lower(email) LIKE %s ESCAPE '\\' OR lower(minecraft_name) LIKE %s ESCAPE '\\' "
                     "OR lower(minecraft_uuid) LIKE %s ESCAPE '\\')")
        params.extend([like] * 5)
    if role:
        where.append("role=%s")
        params.append(role)
    if only == "linked":
        where.append("minecraft_uuid<>''")
    elif only == "unlinked":
        where.append("minecraft_uuid=''")
    elif only == "verified":
        where.append("email_verified=1")
    elif only == "unverified":
        where.append("email_verified=0")
    elif only == "blocked":
        where.append("(enabled=0 OR blocked_until_s>%s)")
        params.append(int(time.time()))
    elif only == "active":
        where.append("(enabled=1 AND (blocked_until_s=0 OR blocked_until_s<=%s))")
        params.append(int(time.time()))
    elif only == "team":
        where.append("role IN ('owner','admin','moderator','junior_admin','helper')")
    clause = (" WHERE " + " AND ".join(where)) if where else ""
    return clause, params


_WATCHLIST_CACHE = {"at": 0.0, "map": {}}


def _cached_watchlist_map():
    now = time.time()
    if now - _WATCHLIST_CACHE["at"] < 10.0:
        return _WATCHLIST_CACHE["map"]
    mapping: dict[str, int] = {}
    try:
        from .admin_console import _bridge_request
        status, data = _bridge_request("GET", "/internal/admin/anticheat-watchlist")
        if status == 200 and isinstance(data, dict) and data.get("available"):
            for item in data.get("players") or []:
                u = str(item.get("uuid") or "").strip().lower()
                if u:
                    mapping[u] = int(item.get("flagCount") or 1)
    except Exception:
        pass
    _WATCHLIST_CACHE["at"] = now
    _WATCHLIST_CACHE["map"] = mapping
    return mapping


@router.get("/api/v6/admin/players/search")
def search_players(
    request: Request,
    q: str = "",
    role: str = "",
    only: str = "",
    sort: str = "created_desc",
    offset: int = 0,
    limit: int = 100,
):
    """Расширенный поиск игроков с фасетными фильтрами, сортировкой, пагинацией и обогащением."""
    current_user(request, "players.view")
    limit = max(1, min(int(limit), 500))
    offset = max(0, int(offset))
    now_s = int(time.time())

    # Online players from live Fabric health
    online_uuids: set[str] = set()
    online_names: set[str] = set()
    try:
        info = request.app.state.game.health()
        for op in info.get("onlinePlayers") or []:
            u = str(op.get("uuid") or "").strip().lower()
            n = str(op.get("name") or "").strip().lower()
            if u:
                online_uuids.add(u)
            if n:
                online_names.add(n)
    except Exception:
        pass

    watch_map = _cached_watchlist_map()

    # Load rows filtered by q and role first so facet counts reflect current search query
    clause_base, params_base = _player_rows(None, q, role, "")
    with request.app.state.database.transaction() as db:
        all_rows = db.execute(
            f"SELECT * FROM cm_site_users{clause_base}",
            tuple(params_base),
        ).fetchall()
        excl_map = stats_exclusions(db)

        launcher_by_user: dict[str, str] = {}
        try:
            for r in db.execute(
                "SELECT user_id, max(launcher_version) AS ver FROM cm_launcher_sessions GROUP BY user_id"
            ).fetchall():
                launcher_by_user[str(r["user_id"])] = str(r["ver"] or "")
        except Exception:
            pass
        try:
            for r in db.execute(
                "SELECT user_id, max(launcher_version) AS ver FROM cm_launcher_telemetry WHERE user_id<>'' GROUP BY user_id"
            ).fetchall():
                uid = str(r["user_id"])
                if uid not in launcher_by_user or not launcher_by_user[uid]:
                    launcher_by_user[uid] = str(r["ver"] or "")
        except Exception:
            pass

    # Optional balances from legacy store
    balances_by_uuid: dict[str, tuple[int, int]] = {}
    try:
        legacy = request.app.state.game.legacy()
        if legacy and hasattr(legacy, "list_balances_map"):
            balances_by_uuid = legacy.list_balances_map() or {}
    except Exception:
        pass

    facets = {
        "all": 0, "online": 0, "team": 0, "blocked": 0, "active": 0,
        "linked": 0, "unlinked": 0, "verified": 0, "unverified": 0,
        "launcher": 0, "mod_only": 0, "watchlist": 0, "excluded": 0,
    }
    team_roles = {"owner", "admin", "moderator", "junior_admin", "helper"}
    enriched = []

    for row in all_rows:
        rec = dict(row)
        uid = str(rec["id"])
        mc_uuid = str(rec.get("minecraft_uuid") or "").strip()
        mc_uuid_low = mc_uuid.lower()
        mc_name = str(rec.get("minecraft_name") or "").strip()
        is_online = (mc_uuid_low in online_uuids) or (bool(mc_name) and mc_name.lower() in online_names)
        is_blocked = (not bool(rec.get("enabled", 1))) or (int(rec.get("blocked_until_s") or 0) > now_s)
        is_team = rec.get("role", "player") in team_roles
        is_linked = bool(mc_uuid)
        is_verified = bool(rec.get("email_verified"))
        has_launcher = uid in launcher_by_user
        client_source = "launcher" if has_launcher else ("mod_only" if is_linked else "unknown")
        w_flags = watch_map.get(mc_uuid_low, 0) if mc_uuid_low else 0
        ex_set = excl_map.get(uid, set())
        is_excluded = bool(ex_set)

        facets["all"] += 1
        if is_online:
            facets["online"] += 1
        if is_team:
            facets["team"] += 1
        if is_blocked:
            facets["blocked"] += 1
        else:
            facets["active"] += 1
        if is_linked:
            facets["linked"] += 1
        else:
            facets["unlinked"] += 1
        if is_verified:
            facets["verified"] += 1
        else:
            facets["unverified"] += 1
        if client_source == "launcher":
            facets["launcher"] += 1
        elif client_source == "mod_only":
            facets["mod_only"] += 1
        if w_flags > 0:
            facets["watchlist"] += 1
        if is_excluded:
            facets["excluded"] += 1

        # Apply facet filter
        if only == "online" and not is_online:
            continue
        if only == "team" and not is_team:
            continue
        if only == "blocked" and not is_blocked:
            continue
        if only == "active" and is_blocked:
            continue
        if only == "linked" and not is_linked:
            continue
        if only == "unlinked" and is_linked:
            continue
        if only == "verified" and not is_verified:
            continue
        if only == "unverified" and is_verified:
            continue
        if only == "launcher" and client_source != "launcher":
            continue
        if only == "mod_only" and client_source != "mod_only":
            continue
        if only == "watchlist" and w_flags <= 0:
            continue
        if only == "excluded" and not is_excluded:
            continue

        item = _scoped_user(rec, request.state.user)
        bal = balances_by_uuid.get(mc_uuid_low) or (0, 0)
        item.update({
            "online": is_online,
            "blocked": is_blocked,
            "blockedReason": str(rec.get("blocked_reason") or ""),
            "blockedUntil": int(rec.get("blocked_until_s") or 0) * 1000,
            "emailVerified": is_verified,
            "clientSource": client_source,
            "lastLauncherVersion": launcher_by_user.get(uid, ""),
            "watchlistActive": w_flags > 0,
            "watchlistFlags": w_flags,
            "exclusions": {
                "money": "money" in ex_set,
                "activity": "activity" in ex_set,
                "registration": "registration" in ex_set,
            },
            "AR": int(bal[0]),
            "CM": int(bal[1]),
            "createdAt": int(rec.get("created_s") or 0) * 1000,
            "lastLoginAt": int(rec.get("last_login_s") or 0) * 1000,
            "_rank": RANK.get(rec.get("role", "player"), 0),
        })
        enriched.append(item)

    # Sort
    if sort == "created_asc":
        enriched.sort(key=lambda x: x["createdAt"])
    elif sort == "login_desc":
        enriched.sort(key=lambda x: (x["lastLoginAt"], x["createdAt"]), reverse=True)
    elif sort == "name_asc":
        enriched.sort(key=lambda x: str(x.get("name") or "").lower())
    elif sort == "mc_asc":
        enriched.sort(key=lambda x: (0 if x.get("minecraftName") else 1, str(x.get("minecraftName") or x.get("name") or "").lower()))
    elif sort == "role_desc":
        enriched.sort(key=lambda x: (x["_rank"], x["createdAt"]), reverse=True)
    else:
        enriched.sort(key=lambda x: (1 if x["online"] else 0, x["createdAt"]), reverse=True)

    filtered_total = len(enriched)
    page_items = enriched[offset:offset + limit]
    for it in page_items:
        it.pop("_rank", None)

    return {
        "total": filtered_total,
        "allTotal": facets["all"],
        "offset": offset,
        "limit": limit,
        "facets": facets,
        "players": page_items,
    }


@router.get("/api/v6/admin/quick-search")
def admin_quick_search(request: Request, q: str = ""):
    """Глобальный быстрый поиск для командной палитры админки (Ctrl+K)."""
    current_user(request, "players.view")
    text = str(q or "").strip()
    safe = text.lower().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    like = "%" + safe + "%"
    players_out = []
    tickets_out = []
    appeals_out = []

    with request.app.state.database.transaction() as db:
        if text:
            p_rows = db.execute(
                "SELECT id,name,display_name,minecraft_name,role,enabled,email_verified FROM cm_site_users "
                "WHERE lower(name) LIKE %s ESCAPE '\\' OR lower(display_name) LIKE %s ESCAPE '\\' "
                "OR lower(minecraft_name) LIKE %s ESCAPE '\\' OR lower(email) LIKE %s ESCAPE '\\' "
                "OR lower(minecraft_uuid) LIKE %s ESCAPE '\\' ORDER BY last_login_s DESC, created_s DESC LIMIT 8",
                (like, like, like, like, like),
            ).fetchall()
        else:
            p_rows = db.execute(
                "SELECT id,name,display_name,minecraft_name,role,enabled,email_verified FROM cm_site_users "
                "ORDER BY last_login_s DESC, created_s DESC LIMIT 8"
            ).fetchall()
        for r in p_rows:
            players_out.append({
                "id": str(r["id"]),
                "name": str(r["name"]),
                "displayName": str(r["display_name"] or r["name"]),
                "minecraftName": str(r["minecraft_name"] or ""),
                "role": str(r["role"] or "player"),
                "enabled": bool(r["enabled"]),
            })

        try:
            if text:
                t_rows = db.execute(
                    "SELECT id,title,status,user_name,updated_s FROM cm_site_tickets "
                    "WHERE lower(id) LIKE %s ESCAPE '\\' OR lower(title) LIKE %s ESCAPE '\\' "
                    "OR lower(user_name) LIKE %s ESCAPE '\\' ORDER BY updated_s DESC LIMIT 5",
                    (like, like, like),
                ).fetchall()
            else:
                t_rows = db.execute(
                    "SELECT id,title,status,user_name,updated_s FROM cm_site_tickets "
                    "WHERE status<>'closed' ORDER BY updated_s DESC LIMIT 5"
                ).fetchall()
            for r in t_rows:
                tickets_out.append({
                    "id": str(r["id"]),
                    "title": str(r["title"] or "Обращение"),
                    "status": str(r["status"] or "open"),
                    "userName": str(r["user_name"] or ""),
                })
        except Exception:
            pass

        try:
            if text:
                a_rows = db.execute(
                    "SELECT appeal_code,player_name,check_code,status FROM cm_ac_appeals "
                    "WHERE lower(appeal_code) LIKE %s ESCAPE '\\' OR lower(player_name) LIKE %s ESCAPE '\\' "
                    "OR lower(check_code) LIKE %s ESCAPE '\\' ORDER BY created_s DESC LIMIT 5",
                    (like, like, like),
                ).fetchall()
            else:
                a_rows = db.execute(
                    "SELECT appeal_code,player_name,check_code,status FROM cm_ac_appeals "
                    "WHERE status='pending' ORDER BY created_s DESC LIMIT 5"
                ).fetchall()
            for r in a_rows:
                appeals_out.append({
                    "code": str(r["appeal_code"]),
                    "playerName": str(r["player_name"] or ""),
                    "checkCode": str(r["check_code"] or ""),
                    "status": str(r["status"] or "pending"),
                })
        except Exception:
            pass

    return {"ok": True, "players": players_out, "tickets": tickets_out, "appeals": appeals_out}


@router.get("/api/v6/admin/players/export")
def export_players(request: Request, q: str = "", role: str = "", only: str = ""):
    """Выгрузка игроков в CSV (UTF-8 BOM, чтобы Excel открывал без кракозябр)."""
    actor = current_user(request, "players.view")
    clause, params = _player_rows(actor, q, role, only)
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            f"SELECT * FROM cm_site_users{clause} ORDER BY created_s DESC", tuple(params)
        ).fetchall()
    buffer = io.StringIO()
    writer = csv.writer(buffer, lineterminator="\r\n")
    writer.writerow(["Логин", "Отображаемое имя", "Почта", "Почта подтверждена", "Minecraft",
                     "UUID", "Роль", "Активен", "Создан", "Последний вход"])
    for row in rows:
        record = dict(row)
        writer.writerow([
            record["name"], record["display_name"], record["email"],
            "да" if record["email_verified"] else "нет",
            record["minecraft_name"], record["minecraft_uuid"], record["role"],
            "да" if record["enabled"] else "нет",
            time.strftime("%Y-%m-%d %H:%M", time.localtime(record["created_s"])),
            time.strftime("%Y-%m-%d %H:%M", time.localtime(record["last_login_s"])) if record["last_login_s"] else "",
        ])
    request.app.state.database.audit(
        actor, "players.export", details={"count": len(rows), "query": q, "only": only}
    )
    return Response(
        "\ufeff" + buffer.getvalue(),
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": 'attachment; filename="players.csv"'},
    )


# Какие грани аккаунта можно исключить из статистики. Каждая отвечает за свою
# группу показателей, чтобы владелец мог скрыть баланс, но остаться в отчётах по
# активности — и наоборот.
STATS_EXCLUSION_KINDS = {
    "money": "Балансы и деньги",
    "activity": "Активность и входы",
    "registration": "Регистрации и привязки",
}


def stats_exclusions(db):
    """Карта id аккаунта -> набор исключённых граней."""
    try:
        rows = db.execute(
            "SELECT id, exclude_money, exclude_activity, exclude_registration "
            "FROM cm_site_stats_exclusions"
        ).fetchall()
    except Exception:  # noqa: BLE001 — старая база без таблицы не должна ронять статистику
        return {}
    result = {}
    for row in rows:
        kinds = {
            kind for kind, column in (
                ("money", "exclude_money"),
                ("activity", "exclude_activity"),
                ("registration", "exclude_registration"),
            ) if int(row[column] or 0)
        }
        if kinds:
            result[row["id"]] = kinds
    return result


def _exclusion_placeholders(values):
    return ",".join(["%s"] * len(values)) if values else "''"


@router.get("/api/v6/admin/stats/exclusions")
def list_stats_exclusions(request: Request):
    """Кто исключён из статистики и в каких разрезах."""
    current_user(request, "players.view")
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT e.id, e.exclude_money, e.exclude_activity, e.exclude_registration, "
            "e.updated_s, e.actor_name, u.name, u.display_name, u.role "
            "FROM cm_site_stats_exclusions e JOIN cm_site_users u ON u.id=e.id "
            "WHERE e.exclude_money<>0 OR e.exclude_activity<>0 OR e.exclude_registration<>0 "
            "ORDER BY e.updated_s DESC"
        ).fetchall()
    return {"kinds": STATS_EXCLUSION_KINDS, "players": [
        {
            "id": row["id"], "name": row["name"], "displayName": row["display_name"],
            "role": row["role"],
            "excludeMoney": bool(row["exclude_money"]),
            "excludeActivity": bool(row["exclude_activity"]),
            "excludeRegistration": bool(row["exclude_registration"]),
            "updatedAt": int(row["updated_s"] or 0) * 1000, "actorName": row["actor_name"],
        }
        for row in rows
    ]}


@router.post("/api/v6/admin/stats/exclusions")
async def set_stats_exclusion(request: Request):
    """Включить или выключить исключение аккаунта из статистики.

    Право аналитики плюс подтверждение пароля: подмена флагов меняет цифры,
    которые видит руководство, поэтому действие приравнено к финансовому.
    """
    actor = current_user(request, "analytics.read", fresh=True)
    if actor["role"] not in ("owner", "admin"):
        fail(403, "forbidden", "Менять исключения может только администрация.")
    data = await request.json()
    player_id = str(data.get("playerId") or "").strip()
    if not player_id:
        fail(400, "invalid_player", "Укажите аккаунт.")
    kinds = data.get("kinds")
    if not isinstance(kinds, dict):
        fail(400, "invalid_exclusion", "Укажите, какие данные исключать.")
    unknown = set(kinds) - set(STATS_EXCLUSION_KINDS)
    if unknown:
        fail(400, "invalid_exclusion", "Неизвестный раздел: " + ", ".join(sorted(unknown)))
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        exists = db.execute("SELECT id FROM cm_site_users WHERE id=%s", (player_id,)).fetchone()
        if not exists:
            fail(404, "unknown_player", "Аккаунт не найден.")
        db.execute(
            "INSERT INTO cm_site_stats_exclusions"
            "(id,exclude_money,exclude_activity,exclude_registration,updated_s,actor_id,actor_name)"
            " VALUES(%s,%s,%s,%s,%s,%s,%s)"
            " ON CONFLICT(id) DO UPDATE SET exclude_money=excluded.exclude_money,"
            " exclude_activity=excluded.exclude_activity,"
            " exclude_registration=excluded.exclude_registration,"
            " updated_s=excluded.updated_s, actor_id=excluded.actor_id, actor_name=excluded.actor_name",
            (
                player_id,
                1 if kinds.get("money") else 0,
                1 if kinds.get("activity") else 0,
                1 if kinds.get("registration") else 0,
                now, actor["id"], actor["name"],
            ),
        )
    request.app.state.database.audit(
        actor, "stats.exclusion", player_id,
        details={"kinds": {kind: bool(value) for kind, value in kinds.items()}},
    )
    return {"ok": True, "playerId": player_id,
            "kinds": {kind: bool(kinds.get(kind)) for kind in STATS_EXCLUSION_KINDS}}


@router.get("/api/v6/admin/analytics/business")
def analytics_business(request: Request, days: int = 30):
    """Бизнес-показатели по дням: регистрации, привязки, покупки, обращения.

    Отдельно от /admin/analytics: там про визиты сайта, здесь — про игроков и деньги.
    Аккаунты с флагами исключения не попадают в соответствующие показатели:
    служебный баланс владельца иначе рисует несуществующий рост денег.
    """
    current_user(request, "analytics.read")
    days = max(1, min(int(days), 365))
    now = int(time.time())
    start_s = now - days * 86400
    sqlite = request.app.state.database.sqlite
    day = ("strftime('%Y-%m-%d', created_s, 'unixepoch')" if sqlite
           else "to_char(to_timestamp(created_s) AT TIME ZONE 'UTC', 'YYYY-MM-DD')")
    with request.app.state.database.transaction() as db:
        exclusions = stats_exclusions(db)
        skip_registration = [pid for pid, kinds in exclusions.items() if "registration" in kinds]
        skip_activity = [pid for pid, kinds in exclusions.items() if "activity" in kinds]
        skip_tickets = sorted(set(skip_registration) | set(skip_activity))
        not_registered = (
            f" AND id NOT IN ({_exclusion_placeholders(skip_registration)})" if skip_registration else ""
        )
        not_active = (
            f" AND id NOT IN ({_exclusion_placeholders(skip_activity)})" if skip_activity else ""
        )
        not_tickets = (
            f" AND user_id NOT IN ({_exclusion_placeholders(skip_tickets)})" if skip_tickets else ""
        )
        registrations = db.execute(
            f"SELECT {day} AS day, count(*) AS n FROM cm_site_users "
            f"WHERE created_s >= %s{not_registered} GROUP BY 1 ORDER BY 1",
            (start_s,) + tuple(skip_registration),
        ).fetchall()
        verified = db.execute(
            f"SELECT {day} AS day, count(*) AS n FROM cm_site_users "
            f"WHERE email_verified=1 AND created_s >= %s{not_registered} GROUP BY 1 ORDER BY 1",
            (start_s,) + tuple(skip_registration),
        ).fetchall()
        linked = db.execute(
            f"SELECT {day} AS day, count(*) AS n FROM cm_site_users "
            f"WHERE minecraft_uuid<>'' AND created_s >= %s{not_registered} GROUP BY 1 ORDER BY 1",
            (start_s,) + tuple(skip_registration),
        ).fetchall()
        tickets = db.execute(
            f"SELECT {day} AS day, count(*) AS n FROM cm_site_tickets "
            f"WHERE created_s >= %s{not_tickets} GROUP BY 1 ORDER BY 1",
            (start_s,) + tuple(skip_tickets),
        ).fetchall()
        totals = db.execute(
            f"SELECT (SELECT count(*) FROM cm_site_users WHERE 1=1{not_registered}) AS users, "
            f"(SELECT count(*) FROM cm_site_users WHERE email_verified=1{not_registered}) AS verified, "
            f"(SELECT count(*) FROM cm_site_users WHERE minecraft_uuid<>''{not_registered}) AS linked, "
            f"(SELECT count(*) FROM cm_site_users WHERE last_login_s>=%s{not_active}) AS active, "
            f"(SELECT count(*) FROM cm_site_tickets WHERE status<>'closed'{not_tickets}) AS open_tickets",
            tuple(skip_registration) * 3 + (now - 7 * 86400,) + tuple(skip_activity) + tuple(skip_tickets),
        ).fetchone()
    def series(rows):
        return [{"day": row["day"], "count": int(row["n"])} for row in rows]
    return {
        "days": days,
        "totals": {key: int(totals[key]) for key in ("users", "verified", "linked", "active", "open_tickets")},
        "series": {
            "registrations": series(registrations),
            "verified": series(verified),
            "linked": series(linked),
            "tickets": series(tickets),
        },
    }


BACKUP_DIR = "/var/lib/copimine-site/backups/db"


@router.get("/api/v6/admin/backups")
def list_backups(request: Request):
    """Список резервных копий базы: что есть и насколько свежее."""
    current_user(request, "release.manage")
    import os
    entries = []
    if os.path.isdir(BACKUP_DIR):
        for name in sorted(os.listdir(BACKUP_DIR), reverse=True):
            if not name.endswith(".dump"):
                continue
            path = os.path.join(BACKUP_DIR, name)
            try:
                stat = os.stat(path)
            except OSError:
                continue
            entries.append({
                "name": name,
                "bytes": stat.st_size,
                "at": int(stat.st_mtime) * 1000,
            })
    return {"dir": BACKUP_DIR, "backups": entries[:50], "count": len(entries)}


@router.post("/api/v6/admin/backups")
async def create_backup(request: Request):
    """Запустить резервное копирование вручную (тот же скрипт, что и в таймере)."""
    actor = current_user(request, "release.manage", fresh=True)
    import asyncio
    script = "/opt/copimine-site/deploy/cm-backup"
    env_file = {}
    try:
        with open("/etc/copimine-site.env", encoding="utf-8") as handle:
            for line in handle:
                line = line.strip()
                if line and not line.startswith("#") and "=" in line:
                    key, _, value = line.partition("=")
                    env_file[key.strip()] = value.strip()
    except OSError as error:
        fail(500, "backup_env_missing", f"Не удалось прочитать настройки: {error}")
    process = await asyncio.create_subprocess_exec(
        script,
        env={**env_file, "PATH": "/usr/bin:/bin"},
        stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.PIPE,
    )
    _, errors = await asyncio.wait_for(process.communicate(), timeout=600)
    ok = process.returncode == 0
    request.app.state.database.audit(
        actor, "backup.manual", details={"ok": ok, "stderr": errors.decode("utf-8", "replace")[:300]}
    )
    if not ok:
        fail(500, "backup_failed", "Резервное копирование не удалось. Подробности в журнале.")
    return {"ok": True, "message": "Резервная копия создана."}


@router.post("/api/v6/admin/broadcast")
async def admin_broadcast(request: Request):
    """Рассылка писем игрокам: только подтверждённые адреса, порциями по 200.

    Письма попадают в ту же очередь, что и коды подтверждения, — отдельного
    транспорта нет. Неподтверждённые адреса пропускаем: туда писать бессмысленно
    и так легко получить жалобы на спам.
    """
    actor = current_user(request, "players.view", fresh=True)
    data = await request.json()
    subject = str(data.get("subject", "")).strip()
    body = str(data.get("body", "")).strip()
    test_to = str(data.get("test", "")).strip().lower()
    if not subject or not body:
        fail(400, "invalid_broadcast", "Нужны тема и текст письма.")
    if len(subject) > 140:
        fail(400, "invalid_broadcast", "Тема длиннее 140 символов.")
    if len(body) > 8000:
        fail(400, "invalid_broadcast", "Текст письма длиннее 8000 символов.")
    if re.search(r"(?i)<\s*/?\s*(script|iframe|object|embed)", body):
        fail(400, "invalid_broadcast", "Исполняемые вставки в письме запрещены.")

    from . import mail_render
    markup = mail_render.render_notice(
        title=subject,
        lines=[line.strip() for line in body.split("\n") if line.strip()],
        badge="Сообщение",
    )
    now = int(time.time())
    with request.app.state.database.transaction() as db:
        rows = db.execute(
            "SELECT email FROM cm_site_users WHERE email_verified=1 AND enabled=1 AND email<>''"
        ).fetchall()
    targets = [test_to] if test_to else [row["email"] for row in rows]
    queued = 0
    with request.app.state.database.transaction() as db:
        for address in targets[:200]:
            db.execute(
                "INSERT INTO cm_site_mail_outbox(id,recipient,subject,body,html,created_s,expires_s) "
                "VALUES(%s,%s,%s,%s,%s,%s,%s)",
                (uuid.uuid4().hex, address, subject + " — CopiMine", body, markup, now, now + 7 * 86400),
            )
            queued += 1
    request.app.state.database.audit(
        actor, "broadcast.queued" if not test_to else "broadcast.test",
        details={"queued": queued, "subject": subject[:120], "test": bool(test_to)},
    )
    return {
        "ok": True, "queued": queued,
        "total": len(targets),
        "remaining": max(0, len(targets) - queued),
        "message": "Тестовое письмо поставлено в очередь." if test_to else f"В очередь поставлено писем: {queued}.",
    }


@router.post("/api/v6/admin/accounts")
async def admin_create_account(request: Request):
    actor = current_user(request, "accounts.manage", fresh=True)
    data = await request.json()
    reason = safe_reason(data.get("reason"))
    role = data.get("role", "player")
    if role not in RANK or RANK[role] >= RANK[actor["role"]]:
        fail(403, "hierarchy", "Нельзя создать аккаунт с равными или более высокими правами.")
    user = create_user(request.app.state.database, data.get("name", ""), data.get("password", ""), role=role)
    request.app.state.database.audit(actor, "account.created", user["id"], reason, {"role": role})
    return {"ok": True, "user": public_user(user)}


@router.patch("/api/v6/admin/accounts/{identifier}")
async def admin_update_account(identifier: str, request: Request):
    actor = current_user(request, "accounts.manage", fresh=True)
    target = target_user(request.app.state.database, identifier)
    check_hierarchy(actor, target)
    data = await request.json()
    reason = safe_reason(data.get("reason"))
    role = data.get("role", target["role"])
    if role not in RANK or RANK[role] >= RANK[actor["role"]]:
        fail(403, "hierarchy", "Нельзя назначить равные или более высокие права.")
    enabled=data.get('enabled',bool(target['enabled']))
    if type(enabled) is not bool:
        fail(400,'invalid_access','Проверьте переключатель доступа.')
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_users SET role=%s,enabled=%s,blocked_reason=%s,blocked_until_s=0,updated_s=%s WHERE id=%s", (role,int(enabled),'' if enabled else reason,int(time.time()),target['id']))
        db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s", (int(time.time()), target["id"]))
    request.app.state.database.audit(actor, "account.access_changed", target["id"], reason, {"role": role,'enabled':enabled})
    return {"ok": True}


@router.get("/api/v7/recovery-accounts")
def recovery_accounts(request: Request):
    current_user(request, "recovery.manage")
    with request.app.state.database.transaction() as db:
        rows = db.execute("SELECT * FROM cm_site_users ORDER BY name_norm LIMIT 500").fetchall()
    return {"accounts": [review_user(dict(row)) for row in rows]}


@router.post("/api/v7/recovery")
async def recover_account(request: Request):
    actor = current_user(request, "recovery.manage", fresh=True)
    data = await request.json()
    target = target_user(request.app.state.database, data.get("player", ""))
    check_hierarchy(actor, target)
    reason = safe_reason(data.get("reason"))
    action = data.get("action")
    now = int(time.time())
    if action not in {"password.reset", "sessions.revoke", "login.unlock", "mfa.reset", "pin.reset", "minecraft.relink"}:
        fail(400, "unsupported_action", "Неизвестное действие восстановления.")
    if action in {"pin.reset", "minecraft.relink"}:
        fail(409, "identity_proof_required", "Это действие требует отдельного подтверждения игровой личности. Обратитесь к владельцу сервера.")
    with request.app.state.database.transaction() as db:
        if action == "password.reset":
            new_password = data.get("newPassword", "")
            encoded_password = hash_password(new_password)
            db.execute("UPDATE cm_site_users SET password_hash=%s,updated_s=%s WHERE id=%s", (encoded_password, now, target["id"]))
        if action == "mfa.reset":
            fail(409, "identity_proof_required", "Для второго фактора нужен отдельный безопасный сценарий. Действие не выполнено.")
        if action == "login.unlock":
            db.execute("DELETE FROM cm_site_attempts WHERE key LIKE %s", ("%:" + target["name_norm"],))
        if action in {"sessions.revoke", "password.reset"}:
            db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s", (now, target["id"]))
    request.app.state.database.audit(actor, "recovery." + action, target["id"], reason)
    return {"ok": True, "status": "completed", "action": action, "message": "Пароль обновлён." if action == "password.reset" else "Операция выполнена."}


@router.post("/api/v7/ban")
async def web_ban(request: Request):
    actor = current_user(request, "accounts.manage", fresh=True)
    data = await request.json()
    target = target_user(request.app.state.database, data.get("id", ""))
    check_hierarchy(actor, target)
    reason = safe_reason(data.get("reason"))
    blocked = data.get("blocked") is True
    from .owner_policy_107 import protected_site_row
    if blocked and protected_site_row(target):
        fail(403, "supreme_admin_protected", "Высшего администратора CopiMine невозможно заблокировать.")
    # Срок приходит из формы: строка, список или None не должны ронять обработчик.
    try:
        until = int(data.get("until") or 0)
    except (TypeError, ValueError):
        fail(400, "invalid_duration", "Проверьте срок блокировки.")
    if until and not int(time.time()) < until <= int(time.time()) + 366 * 86400:
        fail(400, "invalid_duration", "Проверьте срок блокировки.")
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_users SET enabled=%s,blocked_reason=%s,blocked_until_s=%s WHERE id=%s", (int(not blocked), reason if blocked else "", until if blocked else 0, target["id"]))
        if blocked:
            db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s", (int(time.time()), target["id"]))
    request.app.state.database.audit(actor, "account.blocked" if blocked else "account.unblocked", target["id"], reason)
    return {"ok": True, "user": review_user(target_user(request.app.state.database, target["id"]))}


@router.get("/api/v6/admin/health")
def admin_health(request: Request):
    current_user(request, "server.manage")
    settings = request.app.state.settings
    with request.app.state.database.transaction() as db:
        pending = db.execute("SELECT count(*) AS n FROM cm_site_mail_outbox WHERE sent_s=0 AND expires_s>%s", (int(time.time()),)).fetchone()["n"]
    return {"website": "ok", "database": "postgresql" if not request.app.state.database.sqlite else "sqlite-test", "game": request.app.state.game.health(detailed=True), "mail": {"configured": bool(settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()), "ready": settings.mail_domain_ready, "pending": pending}, "payments": {"configured": False}}


# Фильтр журнала живёт на сервере: на 5000+ записей клиентская фильтрация тормозит.
# Группы совпадают с AUDIT_BUCKETS в admin-v6.js, приоритет — сверху вниз.
AUDIT_BUCKET_SQL = {
    "moderation": ("(action LIKE 'game.%%' AND action NOT LIKE 'game.money%%')"
                   " OR action LIKE 'inventory.%%' OR action IN ('account.blocked','account.unblocked')"),
    "account": ("(action LIKE 'auth.%%' OR action LIKE 'account.%%' OR action LIKE 'password.%%'"
                " OR action LIKE 'session%%' OR action LIKE 'mfa.%%' OR action LIKE 'email.%%'"
                " OR action LIKE 'minecraft.%%' OR action LIKE 'recovery.%%')"
                " AND action NOT IN ('account.blocked','account.unblocked')"),
    "economy": ("action LIKE 'shop.%%' OR action LIKE 'catalog.%%' OR action LIKE 'bank.%%'"
                " OR action LIKE 'game.money%%'"),
    "content": ("action LIKE 'ticket.%%' OR action LIKE 'site.%%' OR action LIKE 'content.%%'"
                " OR action LIKE 'cms.%%'"),
    "server": ("action LIKE 'map.%%' OR action LIKE 'monitor.%%' OR action LIKE 'release.%%'"
               " OR action LIKE 'db.%%'"),
}


def _audit_where(params, target_values=None, target_actor=None):
    """Собирает WHERE и аргументы из строковых параметров запроса."""
    clauses, args = [], []
    bucket = params.get("bucket", "")
    if bucket in AUDIT_BUCKET_SQL:
        clauses.append("(" + AUDIT_BUCKET_SQL[bucket] + ")")
    actor = str(params.get("actor", "")).strip()
    if actor:
        clauses.append("actor_id=%s")
        args.append(actor[:128])
    target = str(params.get("target", "")).strip()
    if target_values:
        # Цель ищется по id, нику и игровому нику: игровые действия пишут ник Minecraft.
        # Действия самого игрока тоже входят в его историю.
        clause = "target IN (" + ",".join(["%s"] * len(target_values)) + ")"
        args.extend(target_values)
        if target_actor:
            clause = "(" + clause + " OR actor_id=%s)"
            args.append(target_actor)
        clauses.append(clause)
    elif target:
        clauses.append("target=%s")
        args.append(target[:128])
    query = str(params.get("q", "")).strip()[:120]
    if query:
        pattern = "%" + query.replace("%", "").replace("_", "") + "%"
        clauses.append("(action LIKE %s OR actor_name LIKE %s OR target LIKE %s OR reason LIKE %s)")
        args.extend([pattern] * 4)
    return (" WHERE " + " AND ".join(clauses)) if clauses else "", args


@router.get("/api/v6/admin/audit")
def admin_audit(request: Request):
    current_user(request, "logs.view")
    params = request.query_params
    try:
        limit = min(max(int(params.get("limit", "100")), 1), 500)
        offset = max(int(params.get("offset", "0")), 0)
    except ValueError:
        fail(400, "invalid_paging", "Проверьте размер страницы журнала.")
    target_values, target_actor = None, None
    target = str(params.get("target", "")).strip()
    if target:
        with request.app.state.database.transaction() as db:
            row = db.execute("SELECT id,name,minecraft_name FROM cm_site_users WHERE id=%s OR name_norm=%s",
                             (target, target.lower())).fetchone()
        if row:
            target_values = sorted({target, row["id"], row["name"], row["minecraft_name"] or row["name"]})
            target_actor = row["id"]
    where, args = _audit_where(params, target_values, target_actor)
    with request.app.state.database.transaction() as db:
        total = db.execute("SELECT count(*) AS n FROM cm_site_audit" + where, tuple(args)).fetchone()["n"]
        rows = db.execute("SELECT * FROM cm_site_audit" + where +
                          " ORDER BY created_s DESC, id DESC LIMIT %s OFFSET %s",
                          (*args, limit, offset)).fetchall()
    entries = []
    for row in rows:
        item = dict(row)
        entries.append({
            "id": item["id"],
            "kind": item["action"],
            "action": item["action"],
            "actor_id": item["actor_id"],
            "actor": item["actor_name"],
            "target_id": item["target"],
            "target": item["target"],
            "reason": item["reason"],
            "detail": item["reason"],
            "at": item["created_s"] * 1000,
        })
    return {"entries": entries, "total": int(total), "hasMore": offset + len(entries) < int(total)}


@router.patch("/api/v6/admin/catalog/{identifier}")
async def update_catalog_item(request: Request, identifier: str):
    user = current_user(request, "catalog.manage", fresh=True)
    data = await request.json()
    allowed = {"version", "name", "description", "category", "price", "limit", "video", "image", "reason"}
    if set(data) - allowed:
        fail(400, "invalid_catalog_update", "В форме есть поля, которые нельзя менять здесь.")
    reason = safe_reason(data.get("reason"))
    database = request.app.state.database
    with database.transaction() as db:
        if not db.sqlite:
            db.execute("SELECT pg_advisory_xact_lock(hashtext(%s))", ("copimine-catalog:" + str(identifier),))
        items = request.app.state.game.catalog(private=True)
        item = next((row for row in items if row.get("id") == identifier), None)
        if not item:
            fail(404, "catalog_item_not_found", "Предмет не найден в игровом каталоге.")
        if item.get("visibility") != "public" or item.get("sourceType") not in {"AR_SHOP", "DONATION_SHOP"}:
            fail(403, "catalog_item_protected", "Этот предмет нельзя менять через магазин.")
        expected = data.get("version")
        if not isinstance(expected, str) or not hmac.compare_digest(catalog_version(item), expected):
            fail(409, "catalog_item_changed", "Каталог изменился. Обнови список и повтори правку.")
        name = str(data.get("name", item.get("name", ""))).strip()
        description = str(data.get("description", item.get("description", ""))).strip()
        category = str(data.get("category", item.get("category", ""))).strip()
        video = str(data.get("video", item.get("video", ""))).strip()
        image = str(data.get("image", item.get("image", ""))).strip()
        if image and len(image) > 300:
            fail(400, "invalid_catalog_image", "Ссылка на изображение слишком длинная.")
        if image and not (_CATALOG_IMAGE.fullmatch(image) or _CATALOG_MEDIA.fullmatch(image)):
            fail(400, "invalid_catalog_image", "Изображение — файл с сайта: assets/... или загруженный через карточку товара.")
        if not 1 <= len(name) <= 120 or not 1 <= len(description) <= 3000 or not 1 <= len(category) <= 80:
            fail(400, "invalid_catalog_update", "Проверь название, описание и категорию товара.")
        parsed_video = urlparse(video) if video else None
        # Загруженный файл живёт на сайте, поэтому относительный /api/v6/media/ тоже допустим.
        uploaded = bool(_CATALOG_MEDIA.fullmatch(video)) and video.endswith((".mp4", ".webm"))
        if video and not uploaded and (len(video) > 500 or parsed_video.scheme != "https" or not parsed_video.netloc or any(c in video for c in "\"'<> \r\n\t")):
            fail(400, "invalid_catalog_video", "Ссылка на видео должна начинаться с https:// и вести на YouTube, Rutube или файл mp4/webm.")
        if re.search(r"(?i)<\s*/?\s*[a-z!][^>]*>|javascript\s*:|data\s*:\s*text/html", name + "\n" + description + "\n" + category):
            fail(400, "invalid_catalog_update", "HTML и активные ссылки в карточках товара запрещены.")
        price, limit = data.get("price"), data.get("limit")
        if type(price) is not int or not 1 <= price <= 1_000_000_000:
            fail(400, "invalid_catalog_update", "Цена должна быть целым числом от 1 до 1 000 000 000.")
        if type(limit) is not int or not 0 <= limit <= 1000:
            fail(400, "invalid_catalog_update", "Лимит на игрока должен быть от 0 до 1000; 0 снимает лимит.")
        currency = item.get("currency")
        bucket = "AR" if currency == "AR" else "DONATION" if currency == "CM" else ""
        if not bucket:
            fail(409, "catalog_currency_unknown", "Валюта товара не распознана. Покупка не изменена.")
        applied = []
        if price != item.get("price") or limit != item.get("limit", 0):
            legacy = request.app.state.game.legacy()
            try:
                if price != item.get("price"):
                    await run_in_threadpool(legacy.update_shop_price_sync, identifier, bucket, price, user["name"], uuid.uuid4().hex)
                    applied.append(("price", int(item.get("price", 0))))
                if limit != item.get("limit", 0):
                    await run_in_threadpool(legacy.update_shop_limit_sync, identifier, bucket, limit, user["name"], uuid.uuid4().hex)
                    applied.append(("limit", int(item.get("limit", 0))))
            except Exception:
                rollback_failed = False
                for field, old_value in reversed(applied):
                    try:
                        function = legacy.update_shop_price_sync if field == "price" else legacy.update_shop_limit_sync
                        await run_in_threadpool(function, identifier, bucket, old_value, user["name"], uuid.uuid4().hex)
                    except Exception:
                        rollback_failed = True
                if rollback_failed:
                    fail(503, "catalog_partial_update", "Не удалось завершить правку. Проверь цену и лимит товара в игре.")
                raise
        row = db.execute("SELECT value FROM cm_site_settings WHERE key=%s", ("catalog_overrides",)).fetchone()
        overlays = json.loads(row["value"]) if row else {}
        if not isinstance(overlays, dict):
            overlays = {}
        overlays[identifier] = {"name": name, "description": description, "category": category, "video": video, "image": image}
        now = int(time.time())
        db.execute("INSERT INTO cm_site_settings(key,value,updated_s,actor) VALUES(%s,%s,%s,%s) ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_s=excluded.updated_s,actor=excluded.actor", ("catalog_overrides", json.dumps(overlays, ensure_ascii=False), now, user["name"]))
        db.execute("INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)", (uuid.uuid4().hex, user["id"], user["name"], "catalog.updated", identifier, reason, json.dumps({"price": price, "limit": limit, "currency": currency}, ensure_ascii=False), now))
    return {"ok": True, "id": identifier}


def _safe_int(value) -> int:
    """Число из тела запроса: мусор превращается в 0, а не в 500."""
    try:
        return int(value or 0)
    except (TypeError, ValueError):
        return 0


@router.post("/api/v6/admin/economy/credit")
async def admin_economy_credit(request: Request):
    """Начислить или списать деньги игроку от имени владельца проекта.

    Права проверяются дважды: здесь — на доступ к экономике, а в самом слое
    денег — на то, что действующий администратор действительно владелец.
    """
    actor = current_user(request, "economy.manage", fresh=True)
    data = await request.json()
    legacy = request.app.state.game.legacy()
    from .ledger_guard import extract_idempotency_key, ordered_transfer_guard, mark_receipt_failed, is_deterministic_rejection
    idem_key = extract_idempotency_key(request, data, required=True)
    credit_val = _safe_int(data.get("credit"))
    debit_val = _safe_int(data.get("debit"))
    if (credit_val > 0 and debit_val > 0) or (credit_val <= 0 and debit_val <= 0):
        fail(400, "invalid_amount", "Укажите либо положительное начисление, либо списание.")
    cur_val = str(data.get("currency") or "AR").upper()
    mc_uuid = str(data.get("minecraft_uuid") or "")
    mc_name = str(data.get("minecraft_name") or "")
    reason_val = safe_reason(data.get("reason"))
    fp, replay = receipt_lookup(request.app.state.database, actor, idem_key, "admin_economy_credit", {"uuid": mc_uuid, "name": mc_name, "currency": cur_val, "credit": credit_val, "debit": debit_val, "reason": reason_val})
    if replay:
        return replay
    payload = legacy.AdminEconomyCreditIn(
        minecraft_uuid=mc_uuid,
        minecraft_name=mc_name,
        currency=cur_val,
        credit=credit_val,
        debit=debit_val,
        reason=reason_val,
        visible_to_player=bool(data.get("visible_to_player")),
        idempotency_key=idem_key,
    )
    try:
        with ordered_transfer_guard(request.app.state.database, [mc_uuid or mc_name.lower()]):
            result = await run_in_threadpool(legacy.admin_economy_credit_sync, actor["name"], payload)
    except HTTPException as error:
        mark_receipt_failed(request.app.state.database, actor["id"], idem_key, "admin_economy_credit", fp, str(error.detail))
        fail(error.status_code, "economy_credit_rejected", str(error.detail))
    except Exception as exc:
        if is_deterministic_rejection(exc):
            mark_receipt_failed(request.app.state.database, actor["id"], idem_key, "admin_economy_credit", fp, str(exc))
        raise
    save_receipt(request.app.state.database, actor, idem_key, "admin_economy_credit", fp, result)
    request.app.state.database.audit(actor, "admin.economy.credit", mc_uuid or mc_name, reason_val, details={"currency": cur_val, "credit": credit_val, "debit": debit_val})
    return result


@router.get("/api/v6/admin/actions")
def admin_actions(request: Request):
    current_user(request, "players.view")
    path = request.app.state.settings.private / "admin-actions.json"
    definitions = json.loads(path.read_text(encoding="utf-8"))["actions"]
    game = request.app.state.game
    capabilities = game.health() if game.native else {}
    supported = set(capabilities.get("actions", [])) if game.native else SUPPORTED_ACTIONS
    return {"actions": [row for row in definitions if row["id"] in supported],
            "inventoryView": bool(capabilities.get("inventoryView", not game.native)),
            "inventoryMutation": not game.native,
            "platform": capabilities.get("platform", "Paper"),
            "unsupportedReason": "В игровом адаптере нет подтверждённого обработчика этой операции."}


@router.get("/api/v6/game/status")
def game_status(request: Request):
    value = request.app.state.game.health()
    keys = ("online", "ready", "players", "maxPlayers", "version", "platform", "build", "event", "linkReady", "gameSkinSync")
    return {key: value[key] for key in keys if key in value}


@router.post("/api/v6/account/minecraft/request")
async def link_start(request: Request):
    user = current_user(request)
    throttle(request.app.state.database, "link:" + user["id"], 6, 600)
    data = await request.json()
    return await run_in_threadpool(request.app.state.game.link_start, user, str(data.get("name", "")))


@router.post("/api/v6/account/minecraft/confirm")
async def link_confirm(request: Request):
    user = current_user(request)
    throttle(request.app.state.database, "link-confirm:" + user["id"], 8, 600)
    data = await request.json()
    result = await run_in_threadpool(request.app.state.game.link_confirm, user, str(data.get("code", "")))
    updated = target_user(request.app.state.database, user["id"])
    add_notification(request.app.state.database, user["id"], "Minecraft привязан", f"К аккаунту CopiMine привязан профиль {updated['minecraft_name']}.", f"minecraft-link:{user['id']}:{updated['minecraft_uuid']}", "#settings/security")
    return {**result, "user": review_user(updated)}


@router.get("/api/v7/shop/ar")
def ar_catalog(request: Request):
    items = request.app.state.game.catalog()
    fields = ("id", "name", "price", "currency", "description", "image", "category", "limit")
    return {"items": [{key: item[key] for key in fields if key in item}
                      for item in items if item.get("currency") == "AR" and item.get("enabled")
                      and type(item.get("price")) is int and item["price"] > 0],
            "pickupCommand": "/cmshop"}


@router.get("/api/v7/shop/orders")
def my_orders(request: Request, response: Response):
    user = current_user(request)
    if not user.get("minecraft_uuid"):
        fail(409, "game_link_required", "Привяжите Minecraft в настройках.")
    response.headers["Cache-Control"] = "private, no-store"
    data = dict(request.app.state.game.shop_account(user))
    cm_balance = 0
    cm_orders = []
    grant_orders = []
    if not request.app.state.database.sqlite:
        with request.app.state.database.transaction() as db:
            row = db.execute("SELECT balance FROM donation_accounts WHERE player_uuid=%s", (str(user["minecraft_uuid"]),)).fetchone()
            cm_balance = int(row["balance"] or 0) if row else 0
            cm_orders = cm_orders_for_uuid(db, user["minecraft_uuid"])
            try:
                grows = db.execute(
                    """SELECT grant_id, item_id, qty, delivery_mode, status, created_at, updated_at
                       FROM cm_admin_item_grants WHERE player_uuid=%s
                       ORDER BY created_at DESC LIMIT 60""",
                    (str(user["minecraft_uuid"]),),
                ).fetchall()
                for g in grows:
                    st = str(g["status"] or "PENDING")
                    mode = str(g["delivery_mode"] or "LAVKA")
                    grant_orders.append({
                        "id": str(g["grant_id"]),
                        "itemId": str(g["item_id"]),
                        "qty": int(g["qty"] or 1),
                        "total": 0,
                        "currency": "GIFT",
                        "status": "delivered" if st == "DELIVERED" else "pending",
                        "rawStatus": st,
                        "deliveryStatus": mode,
                        "at": int(g["created_at"] or 0),
                        "updatedAt": int(g["updated_at"] or 0),
                        "claimable": st == "PENDING" and mode == "LAVKA",
                        "pickupCommand": "/cmshop" if mode == "LAVKA" else "Авто при входе",
                    })
            except Exception:
                pass
    ar_orders = list(data.get("orders") or [])
    for row in ar_orders:
        row.setdefault("pickupCommand", "/cmshop")
        row["rawStatus"] = row.get("rawStatus") or row.get("status")
        row["status"] = _normalize_order_status(row.get("status"), row.get("deliveryStatus"))
    combined = sorted(ar_orders + cm_orders + grant_orders, key=lambda o: int(o.get("at") or 0), reverse=True)
    data.update({
        "cmBalance": cm_balance,
        "cmOrders": cm_orders,
        "orders": combined,
        "cmShopEnabled": os.environ.get("COPIMINE_CM_SHOP_ENABLED", "1").strip() == "1",
        "topupEnabled": False,
    })
    return data


@router.get("/api/v7/economy")
def wallet(request: Request):
    user = current_user(request)
    value = request.app.state.game.wallet(user)
    cm_balance = 0
    pin_set = False
    with request.app.state.database.transaction() as db:
        recipients = db.execute(
            "SELECT id,display_name,name,minecraft_name FROM cm_site_users "
            "WHERE minecraft_uuid<>'' AND id<>%s AND enabled=1 "
            "ORDER BY LOWER(COALESCE(NULLIF(minecraft_name,''),display_name,name)) LIMIT 200",
            (user["id"],),
        ).fetchall()
        if user.get("minecraft_uuid") and not request.app.state.database.sqlite:
            cm_row = db.execute("SELECT balance FROM donation_accounts WHERE player_uuid=%s", (str(user["minecraft_uuid"]),)).fetchone()
            cm_balance = int(cm_row["balance"] or 0) if cm_row else 0
            pin_row = db.execute("SELECT pin_hash FROM bank_pin_hashes WHERE minecraft_uuid=%s", (str(user["minecraft_uuid"]),)).fetchone()
            pin_set = bool(pin_row and str(pin_row["pin_hash"] or "").strip())
    sync_incoming_transfer_notifications(request.app.state.database, user["id"], value)
    feed = notification_feed(request.app.state.database, user["id"])
    transfers = transfer_history(request.app.state.database, user, value)
    recipient_list = [
        {
            "id": r["id"],
            "name": r["name"],
            "displayName": r["display_name"] or r["minecraft_name"] or r["name"],
            "minecraftName": r["minecraft_name"] or r["name"],
        }
        for r in recipients
    ]
    valid_ids = {r["id"] for r in recipient_list}
    recent_ids = []
    for t in transfers:
        peer_id = t.get("sender") if t.get("incoming") else t.get("recipient")
        if peer_id in valid_ids and peer_id not in recent_ids:
            recent_ids.append(peer_id)
            if len(recent_ids) >= 6:
                break
    return {
        "balance": value["account"]["balance"],
        "cmBalance": cm_balance,
        "currency": "AR",
        "feePercent": 0,
        "transferFeePercent": 0,
        "recipients": recipient_list,
        "recentRecipients": recent_ids,
        "transfers": transfers,
        "notifications": feed["notifications"],
        "unread": feed["unread"],
        "pin": value["pin"],
        "pinSet": pin_set,
        "ledger": value["ledger"],
    }


@router.get("/api/v7/notifications")
@router.get("/api/v6/account/notifications")
def account_notifications(request: Request):
    user = current_user(request)
    return notification_feed(request.app.state.database, user["id"])


@router.post("/api/v7/notifications/{identifier}/read")
def read_notification(identifier: str, request: Request):
    user = current_user(request)
    with request.app.state.database.transaction() as db:
        updated = db.execute(
            "UPDATE cm_site_notifications SET read_s=%s WHERE id=%s AND user_id=%s AND read_s=0",
            (int(time.time()), identifier, user["id"]),
        )
    return {"ok": True, "updated": updated.rowcount == 1}


def receipt_lookup(database, actor, key, operation, data):
    from .ledger_guard import reserve_receipt
    return reserve_receipt(database, actor["id"], key, operation, data)


def save_receipt(database, user, key, operation, fingerprint, result):
    from .ledger_guard import commit_receipt
    commit_receipt(database, user["id"], key, operation, fingerprint, result)


@router.get("/api/v7/bank/pin")
def bank_pin_state(request: Request):
    """Есть ли у игрока банковский PIN: привязка ника ведёт к нему третьим шагом."""
    user = current_user(request)
    if not user["minecraft_uuid"]:
        return {"minecraft": False, "pin": False}
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT pin_hash FROM bank_pin_hashes WHERE minecraft_uuid=%s", (user["minecraft_uuid"],)).fetchone()
    return {"minecraft": True, "pin": bool(row and str(row["pin_hash"] or "").strip())}


@router.post("/api/v7/bank/pin")
async def bank_pin_set(request: Request):
    """Первый PIN создаётся без старого: его ещё нет. Смена — только со старым."""
    user = current_user(request)
    if not user["minecraft_uuid"]:
        fail(409, "game_link_required", "Сначала привяжите ник Minecraft.")
    data = await request.json()
    new_pin = str(data.get("pin") or "").strip()
    if not re.fullmatch(r"[0-9]{4,8}", new_pin):
        fail(400, "pin_required", "PIN состоит из 4–8 цифр.")
    if len(set(new_pin)) == 1:
        fail(400, "pin_weak", "PIN из одинаковых цифр слишком простой.")
    legacy = request.app.state.game.legacy()
    old_pin = str(data.get("oldPin") or "").strip()
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT pin_hash FROM bank_pin_hashes WHERE minecraft_uuid=%s", (user["minecraft_uuid"],)).fetchone()
    has_pin = bool(row and str(row["pin_hash"] or "").strip())
    if has_pin and not old_pin:
        fail(400, "old_pin_required", "Введите текущий PIN, чтобы задать новый.")
    payload = legacy.PlayerPinSetIn(new_pin=new_pin, old_pin=old_pin or None, account_scope="PERSONAL")
    account = {"minecraft_uuid": user["minecraft_uuid"], "minecraft_name": user.get("minecraft_name") or user["name"], "id": user["id"], "name": user["name"]}
    try:
        await run_in_threadpool(legacy.set_player_pin_sync, account, payload)
    except HTTPException:
        raise
    except Exception as error:
        fail(400, "pin_rejected", str(getattr(error, "detail", error)) or "PIN не принят.")
    request.app.state.database.audit(user, "bank.pin_set", details={"changed": has_pin})
    return {"ok": True, "pin": True, "changed": has_pin}


@router.post("/api/v7/transfer")
@router.post("/api/v6/account/transfer")
async def transfer(request: Request):
    user = current_user(request)
    if not user["minecraft_uuid"]:
        fail(409, "game_link_required", "Сначала подтвердите привязку Minecraft в настройках.")
    data = await request.json()
    amount = data.get("amount")
    if isinstance(amount, bool) or not isinstance(amount, int) or not 1 <= amount <= 1000000000:
        fail(400, "invalid_amount", "Укажите целое положительное количество АР.")
    from .ledger_guard import extract_idempotency_key, ordered_transfer_guard, mark_receipt_failed, is_deterministic_rejection
    key = extract_idempotency_key(request, data, required=True)
    recipient = target_user(request.app.state.database, data.get("to", ""))
    if recipient["id"] == user["id"] or not recipient["minecraft_uuid"]:
        fail(400, "invalid_recipient", "Выберите другого игрока с подтверждённым Minecraft.")
    note = str(data.get("note", ""))[:140]
    if type(data.get("expectedFee", 0)) is not int or data.get("expectedFee", 0) != 0:
        fail(409, "quote_changed", "Комиссия изменилась. Обновите условия перевода.")
    pin = data.get("pin", "")
    if not isinstance(pin, str) or not re.fullmatch(r"[0-9]{4,8}", pin):
        fail(400, "pin_required", "Введите банковский PIN из 4–8 цифр.")
    fingerprint, replay = receipt_lookup(request.app.state.database, user, key, "transfer", {"to": recipient["id"], "amount": amount, "note": note})
    if replay:
        return replay
    try:
        with ordered_transfer_guard(request.app.state.database, [user["minecraft_uuid"], recipient["minecraft_uuid"]]):
            result = await run_in_threadpool(request.app.state.game.transfer, user, recipient["minecraft_name"], amount, pin, note, "site-" + hashlib.sha256((user["id"] + key).encode()).hexdigest())
    except Exception as exc:
        if is_deterministic_rejection(exc):
            mark_receipt_failed(request.app.state.database, user["id"], key, "transfer", fingerprint, str(getattr(exc, "detail", exc)))
        raise
    value = {"ok": True, "transfer": {"id": result["txId"], "sender": user["id"], "recipient": recipient["id"], "fromName": user["name"], "toName": recipient["name"], "amount": amount, "fee": 0, "fee_percent": 0, "created": time.time(), "note": note, "status": "COMMITTED"}}
    save_receipt(request.app.state.database, user, key, "transfer", fingerprint, value)
    body = f"{user.get('display_name') or user['name']} перевёл {amount} АР."
    if note:
        body += f" Сообщение: {note}"
    add_notification(request.app.state.database, recipient["id"], "Входящий перевод", body, f"transfer:{result['txId']}", f"#account/transfers?history=1&transfer={quote(str(result['txId']), safe='')}")
    request.app.state.database.audit(user, "bank.transfer", recipient["id"], details={"amount": amount, "txId": result["txId"]})
    return value


@router.post("/api/v7/transfers-read")
def read_transfers(request: Request):
    user = current_user(request)
    with request.app.state.database.transaction() as db:
        db.execute("UPDATE cm_site_notifications SET read_s=%s WHERE user_id=%s AND read_s=0", (int(time.time()), user["id"]))
    return {"ok": True}


@router.post("/api/v7/shop/ar/checkout")
async def checkout_ar(request: Request):
    user = current_user(request)
    if not user.get("minecraft_uuid"):
        fail(409, "game_link_required", "Привяжите Minecraft в настройках.")
    data = await request.json()
    if not isinstance(data, dict):
        fail(400, "invalid_cart", "Неверная корзина.")
    rows, total, key, pin = (data.get(key) for key in ("items", "expectedTotal", "idempotencyKey", "pin"))
    if (not isinstance(rows, list) or not 1 <= len(rows) <= 12
            or type(total) is not int or not 1 <= total <= 1_000_000_000):
        fail(400, "invalid_cart", "Неверная корзина или сумма.")
    items = []
    for row in rows:
        item = row.get("id") if isinstance(row, dict) else None
        if not isinstance(item, str) or not re.fullmatch(r"[a-z0-9_-]{1,100}", item):
            fail(400, "invalid_cart", "Неверный предмет.")
        if type(row.get("qty", 1)) is not int or row.get("qty", 1) != 1 or item in items:
            fail(400, "invalid_cart", "Выберите по одному экземпляру разных предметов.")
        items.append(item)
    if not isinstance(pin, str) or not re.fullmatch(r"[0-9]{4,8}", pin):
        fail(400, "pin_required", "Введите банковский PIN из 4–8 цифр.")
    if not isinstance(key, str) or not re.fullmatch(r"[A-Za-z0-9:_-]{8,120}", key):
        fail(400, "idempotency_required", "Отсутствует идентификатор покупки.")
    value = await run_in_threadpool(request.app.state.game.checkout, user, items, pin, total,
                                    "site-ar-" + hashlib.sha256((user["id"] + ":" + key).encode()).hexdigest(), "AR")
    return {"ok": True, "receipt": value, "pickupCommand": "/cmshop",
            "message": "Оплата подтверждена. Предметы и статус выдачи доступны в кабинете и в /cmshop."}


@router.post("/api/v7/shop/checkout")
@router.post("/api/v6/checkout")
async def checkout(request: Request):
    user = current_user(request)
    if not user["minecraft_uuid"]:
        fail(409, "game_link_required", "Сначала подтвердите привязку Minecraft в настройках.")
    data = await request.json()
    rows = data.get("items", data.get("cart", []))
    if not isinstance(rows, list) or not 1 <= len(rows) <= 12:
        fail(400, "invalid_cart", "Корзина должна содержать от 1 до 12 разных товаров.")
    catalog = {x["id"]: x for x in request.app.state.game.catalog() if x.get("enabled", True)}
    items, currencies, total = [], set(), 0
    for row in rows:
        if not isinstance(row, dict):
            fail(400, "invalid_cart", "Каждая позиция корзины должна содержать идентификатор товара.")
        identifier = row.get("id", row.get("itemId", ""))
        quantity = row.get("qty", row.get("quantity", 1))
        if not isinstance(identifier, str) or type(quantity) is not int or quantity != 1:
            fail(400, "invalid_cart", "Игровая выдача принимает по одному экземпляру каждого товара за заказ.")
        item = catalog.get(identifier)
        if not item or item["id"] in items:
            fail(400, "invalid_cart", "Игровая выдача принимает по одному экземпляру каждого товара за заказ.")
        if item.get("currency") not in {"AR", "CM"} or type(item.get("price")) is not int or item["price"] <= 0:
            fail(503, "catalog_unavailable", "Цена или валюта товара недоступна. Покупка не выполнена.")
        items.append(item["id"]); currencies.add(item["currency"]); total += item["price"]
    if len(currencies) != 1:
        fail(400, "mixed_currencies", "Оформите покупки за АР и CM отдельными заказами.")
    if "CM" in currencies and os.environ.get("COPIMINE_CM_SHOP_ENABLED", "1").strip() != "1":
        fail(503, "cm_shop_disabled", "Покупки за CM временно приостановлены администрацией. Списание не выполнялось.")
    if total > 1_000_000_000 or type(data.get("expectedTotal", total)) is not int or data.get("expectedTotal", total) != total:
        fail(409, "quote_changed", "Цена изменилась. Обновите корзину перед оплатой.")
    pin = data.get("pin", "")
    if not isinstance(pin, str) or not re.fullmatch(r"[0-9]{4,8}", pin):
        fail(400, "pin_required", "Введите банковский PIN из 4–8 цифр.")
    from .ledger_guard import extract_idempotency_key, ordered_transfer_guard, mark_receipt_failed, is_deterministic_rejection
    key = extract_idempotency_key(request, data, required=True)
    fingerprint, replay = receipt_lookup(request.app.state.database, user, key, "checkout", {"items": items, "total": total, "currency": sorted(currencies)})
    if replay:
        return replay
    currency = next(iter(currencies))
    try:
        with ordered_transfer_guard(request.app.state.database, [user["minecraft_uuid"]]):
            value = await run_in_threadpool(request.app.state.game.checkout, user, items, pin, total, "site-" + hashlib.sha256((user["id"] + key).encode()).hexdigest(), currency)
    except Exception as exc:
        if is_deterministic_rejection(exc):
            mark_receipt_failed(request.app.state.database, user["id"], key, "checkout", fingerprint, str(getattr(exc, "detail", exc)))
        raise
    orders = [
        {
            "id": row["purchaseId"],
            "playerId": user["id"],
            "itemId": row["itemId"],
            "qty": 1,
            "status": _normalize_order_status(row.get("status"), row.get("claimStatus") or row.get("deliveryStatus")),
            "rawStatus": row.get("status"),
            "deliveryStatus": row.get("claimStatus") or row.get("deliveryStatus") or ("UNCLAIMED" if currency == "CM" else "PENDING"),
            "total": int(row.get("priceAr") if "priceAr" in row else row.get("priceDonation", catalog[row["itemId"]]["price"])),
            "currency": currency,
            "pickupCommand": "/cmshop",
            "at": int(time.time() * 1000),
        }
        for row in value["items"]
    ]
    result = {"ok": True, "currency": currency, "orders": orders, "receipt": value, "pickupCommand": "/cmshop", "message": value.get("pickupHint", "Покупка записана. Получите предмет в игре.")}
    if currency == "AR":
        result["message"] = "Оплачено за АР. Забери предмет в игре через /cmshop."
    elif currency == "CM":
        result["message"] = "Оплачено с баланса CM. Предмет ждёт выдачи в игре — открой /cmshop."
    save_receipt(request.app.state.database, user, key, "checkout", fingerprint, result)
    request.app.state.database.audit(user, "shop.checkout", details={"items": items, "total": total, "currency": currency})
    return result


@router.post("/api/v7/maintenance")
async def maintenance(request: Request):
    user = current_user(request, "settings.manage", fresh=True)
    data = await request.json()
    reason = safe_reason(data.get("reason"))
    value = {"enabled": data.get("enabled") is True, "message": str(data.get("message", ""))[:500], "until": str(data.get("until", ""))[:32]}
    request.app.state.database.set_setting("maintenance", value, user["name"])
    request.app.state.database.audit(user, "site.maintenance", reason=reason, details={"enabled": value["enabled"]})
    return {"ok": True, "maintenance": value}


async def save_content(request, data):
    current_user(request, "content.manage", fresh=True)
    fail(409, "versioned_editor_required", "Открой редактор контента: он проверяет версию перед сохранением.")


@router.post("/api/v6/admin/content")
async def update_content(request: Request):
    return await save_content(request, await request.json())


def game_target(request, identifier, mutation=False):
    actor = current_user(request, "players.moderate" if mutation else "players.view", fresh=mutation)
    # Пустой идентификатор иначе совпал бы с аккаунтом без привязки Minecraft
    # (minecraft_uuid = ''), и действие ушло бы не тому игроку.
    identifier = str(identifier or "").strip()
    if not identifier:
        fail(400, "invalid_player", "Выберите игрока или укажите его UUID.")
    with request.app.state.database.transaction() as db:
        row = db.execute("SELECT * FROM cm_site_users WHERE id=%s OR name_norm=%s OR minecraft_uuid=%s OR lower(minecraft_name)=%s", (identifier, str(identifier).lower(), identifier, str(identifier).lower())).fetchone()
    if row:
        target = dict(row)
        if mutation:
            check_hierarchy(actor, target)
        if not target["minecraft_uuid"]:
            fail(409, "game_link_required", "У аккаунта ещё нет подтверждённой привязки Minecraft.")
        return {"uuid": target["minecraft_uuid"], "player": target["minecraft_name"]}
    if not re.fullmatch(r"[A-Za-z0-9_]{1,32}|[a-fA-F0-9-]{36}", str(identifier)):
        fail(400, "invalid_player", "Проверьте игровой профиль.")
    return {"uuid": identifier} if len(identifier) == 36 else {"player": identifier}


@router.get("/api/v6/admin/players/{identifier}/inventory")
def inventory(identifier: str, request: Request):
    user = current_user(request, "inventory.view")
    target = game_target(request, identifier)
    value = request.app.state.game.rpc("inventory.snapshot", user, target)
    return {"ok": True, "snapshot": value["data"], "source": "minecraft-main-thread"}


@router.post("/api/v6/admin/players/{identifier}/inventory/remove")
async def remove_inventory(identifier: str, request: Request):
    user = current_user(request, "inventory.manage", fresh=True)
    data = await request.json()
    if not re.fullmatch(r"[a-f0-9]{64}", str(data.get("expectedVersion", ""))):
        fail(400, "snapshot_required", "Обновите инвентарь: нужен актуальный снимок игрового сервера.")
    kind, slot, quantity = data.get("kind"), data.get("slot"), data.get("quantity")
    if kind not in {"inventory", "ender"} or isinstance(slot, bool) or not isinstance(slot, int) or not 0 <= slot < (41 if kind == "inventory" else 27):
        fail(400, "invalid_slot", "Выберите ячейку в инвентаре.")
    if isinstance(quantity, bool) or not isinstance(quantity, int) or not 1 <= quantity <= 99:
        fail(400, "invalid_quantity", "Проверьте количество предметов.")
    reason = safe_reason(data.get("reason"))
    target = game_target(request, identifier, mutation=True)
    key = data.get("key", "")
    params = {**target, "kind": kind, "slot": slot, "quantity": quantity, "expectedVersion": data["expectedVersion"], "reason": reason}
    fingerprint, replay = receipt_lookup(request.app.state.database, user, key, "inventory.remove", params)
    if replay:
        return replay
    value = await run_in_threadpool(request.app.state.game.rpc, "inventory.remove", user, params, key)
    save_receipt(request.app.state.database, user, key, "inventory.remove", fingerprint, value)
    request.app.state.database.audit(user, "inventory.remove", identifier, reason, {"slot": slot, "kind": kind, "quantity": quantity, "requestId": key})
    return value


# Массово осмысленны только действия без собственных координат и снимков.
BULK_ACTIONS = {"kick", "ban", "unban", "freeze", "unfreeze", "heal", "feed", "kill", "gamemode"}


@router.post("/api/v6/admin/actions/bulk")
async def execute_bulk_action(request: Request):
    """Одно и то же действие над списком игроков.

    Каждая цель проверяется отдельно: неподходящие (нет привязки Minecraft, равные
    права) попадают в отчёт как ошибка, но не отменяют остальные.
    """
    data = await request.json()
    action = data.get("action")
    if action not in BULK_ACTIONS:
        current_user(request, "players.view")
        fail(400, "unsupported_action", "Это действие нельзя выполнить сразу для нескольких игроков.")
    user = current_user(request, "players.moderate", fresh=True)
    reason = safe_reason(data.get("reason"))
    players = data.get("players")
    if not isinstance(players, list) or not 1 <= len(players) <= 100:
        fail(400, "invalid_players", "Выберите от 1 до 100 игроков.")
    identifiers = []
    for value in players:
        identifier = str(value or "").strip()[:64]
        if not identifier:
            fail(400, "invalid_players", "В списке есть пустой игрок.")
        if identifier not in identifiers:
            identifiers.append(identifier)
    params = data.get("params", {})
    if not isinstance(params, dict):
        fail(400, "invalid_parameters", "Проверьте параметры действия.")
    allowed = {"mode", "durationMs"}
    params = {key: value for key, value in params.items() if key in allowed}
    results = []
    for identifier in identifiers:
        try:
            target = game_target(request, identifier, mutation=True)
            body = {**params, **target, "reason": reason}
            value = await run_in_threadpool(request.app.state.game.rpc, action, user, body, "")
            from .launcher import clear_game_ban, record_game_ban
            if action in ("ban", "ban.ip"):
                dur_ms = int(params.get("durationMs") or 0)
                exp_s = (int(time.time()) + dur_ms // 1000) if dur_ms > 0 else 0
                record_game_ban(request.app.state.database, target_uuid=str(body.get("uuid") or ""), target_name=str(body.get("player") or identifier), reason=reason, actor=user["name"], expires_s=exp_s)
            elif action == "unban":
                clear_game_ban(request.app.state.database, target_uuid=str(body.get("uuid") or ""), target_name=str(body.get("player") or identifier))
            request.app.state.database.audit(user, "game." + action, str(body.get("player", identifier)), reason,
                                             {"bulk": True, "target": identifier})
            results.append({"player": identifier, "ok": True, "result": value})
        except HTTPException as error:
            detail = error.detail if isinstance(error.detail, dict) else {}
            results.append({"player": identifier, "ok": False,
                            "error": detail.get("message") or "Не удалось выполнить действие."})
        except Exception as error:  # noqa: BLE001 — один игрок не должен ронять весь список
            results.append({"player": identifier, "ok": False, "error": str(error)[:200]})
    done = sum(1 for row in results if row["ok"])
    return {"ok": True, "total": len(results), "done": done, "failed": len(results) - done, "results": results}


@router.post("/api/v6/admin/actions")
async def execute_action(request: Request):
    data = await request.json()
    action = data.get("action")
    if action not in SUPPORTED_ACTIONS or action.startswith("inventory."):
        current_user(request, "players.view")
        fail(400, "unsupported_action", "Это действие не поддерживается защищённым игровым адаптером.")
    server = action.startswith(("time.", "weather.")) or action == "save"
    permission = "server.manage" if server or action.startswith("whitelist.") else "players.moderate"
    user = current_user(request, permission, fresh=True)
    reason = safe_reason(data.get("reason"))
    params = data.get("params", {})
    if not isinstance(params, dict):
        fail(400, "invalid_parameters", "Проверьте параметры действия.")
    allowed = {
        "player", "uuid", "target", "mode", "x", "y", "z", "world", "durationMs", "expiresAt",
        "itemId", "quantity", "title", "subtitle", "enabled", "ip",
    }
    params = {key: value for key, value in params.items() if key in allowed}
    if not server:
        identifier = str(data.get("player", params.get("player", params.get("uuid", ""))))
        params.update(game_target(request, identifier, mutation=True))
    params["reason"] = reason
    key = data.get("idempotencyKey", data.get("key", ""))
    fingerprint, replay = receipt_lookup(request.app.state.database, user, key, action, params)
    if replay:
        return replay
    value = await run_in_threadpool(request.app.state.game.rpc, action, user, params, key)
    from .launcher import clear_game_ban, record_game_ban
    if action in ("ban", "ban.ip"):
        dur_ms = int(params.get("durationMs") or 0)
        exp_s = int(params.get("expiresAt") or 0) // 1000 if params.get("expiresAt") else ((int(time.time()) + dur_ms // 1000) if dur_ms > 0 else 0)
        record_game_ban(request.app.state.database, target_uuid=str(params.get("uuid") or ""), target_name=str(params.get("player") or ""), reason=reason, actor=user["name"], expires_s=exp_s)
    elif action == "unban":
        clear_game_ban(request.app.state.database, target_uuid=str(params.get("uuid") or ""), target_name=str(params.get("player") or ""))
    save_receipt(request.app.state.database, user, key, action, fingerprint, value)
    request.app.state.database.audit(user, "game." + action, str(params.get("player", "server")), reason, {"requestId": key})
    return value
