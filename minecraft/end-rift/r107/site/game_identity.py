"""Site <-> Minecraft AuthMe/Whitelist/Playerdata Identity Management.

Endpoints:
  GET  /api/v7/account/game-identity  — linked nick/UUID, AuthMe & whitelist status, rename cooldown
  POST /api/v7/account/game-link      — claim a free MC nick + initial /login password (for unlinked accounts)
  POST /api/v7/account/game-password  — change AuthMe /login password right from the site (confirms site password)
  POST /api/v7/account/game-rename    — migrate MC nick -> new nick (offline-only, backup, authme + whitelist + playerdata + PG)
"""
from __future__ import annotations

import hashlib
import json
import re
import secrets
import subprocess
import time
import uuid

from fastapi import APIRouter, Request

from . import native
from .security import current_user, fail, throttle, verify_password

router = APIRouter(prefix="/api/v7/account")

HELPER = "/usr/local/sbin/copimine-identity-helper"
MC_NAME_RE = re.compile(r"^[A-Za-z0-9_]{3,16}$")
RENAME_COOLDOWN_S = 86400  # 24 hours


def offline_mc_uuid(name: str) -> str:
    """Standard Minecraft offline-mode UUID v3: UUID.nameUUIDFromBytes('OfflinePlayer:' + name)."""
    raw = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode("utf-8")).digest())
    raw[6] = (raw[6] & 0x0F) | 0x30
    raw[8] = (raw[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(raw)))


def authme_sha_hash(password: str) -> str:
    """Exact AuthMeSha format verified from CopiMine.jar AuthMeSha.class:
    $SHA$<16-hex-salt>$<sha256(hex(sha256(password_utf8)) + salt)>
    """
    salt = secrets.token_hex(8)  # 16 lowercase hex chars
    first = hashlib.sha256(password.encode("utf-8")).hexdigest()
    final = hashlib.sha256((first + salt).encode("utf-8")).hexdigest()
    return f"$SHA${salt}${final}"


def _run_helper(payload: dict) -> dict:
    try:
        proc = subprocess.run(
            ["sudo", "-n", HELPER],
            input=json.dumps(payload, ensure_ascii=False),
            text=True,
            capture_output=True,
            timeout=20,
            check=False,
        )
    except (OSError, subprocess.TimeoutExpired):
        fail(503, "identity_helper_unavailable", "Сервис синхронизации с игровым сервером недоступен.")
    try:
        data = json.loads((proc.stdout or "").strip().splitlines()[-1])
    except Exception:
        fail(503, "identity_helper_error", "Не удалось получить ответ от сервиса синхронизации.")
    if not data.get("ok"):
        fail(int(data.get("status") or 400), str(data.get("code") or "identity_error"), str(data.get("message") or "Ошибка операции."))
    return data


def _require_offline(mc_name: str) -> None:
    try:
        st = native.call("status")
        players = st.get("data", {}).get("onlinePlayers") or []
        if any(str(p).lower() == mc_name.lower() for p in players):
            fail(409, "player_online", "Выйди с сервера Minecraft перед сменой ника, чтобы не потерять вещи.")
    except Exception as exc:
        # Re-raise explicit 409 player_online HTTPException
        if getattr(exc, "status_code", 0) == 409:
            raise
        # If bridge is briefly unreachable, fail safe!
        fail(503, "server_status_unavailable", "Не удалось проверить онлайн на сервере. Повтори позже.")


def _validate_game_password(pw: str) -> str:
    if not isinstance(pw, str) or len(pw) < 8 or len(pw) > 64:
        fail(400, "game_password_policy", "Пароль для входа в игру должен быть от 8 до 64 символов.")
    return pw


@router.get("/game-identity")
def get_game_identity(request: Request):
    user = current_user(request)
    mc_name = str(user.get("minecraft_name") or "")
    mc_uuid = str(user.get("minecraft_uuid") or "")
    # Distinguish a confirmed absent password from a failed helper request.
    info = {"authmeExists": None, "whitelisted": None}
    if mc_name and mc_uuid:
        try:
            got = _run_helper({"op": "inspect", "mcName": mc_name, "mcUuid": mc_uuid})
            for key in info:
                if isinstance(got.get(key), bool):
                    info[key] = got[key]
        except Exception:
            pass
    last_rename_s = 0
    try:
        with request.app.state.database.transaction() as db:
            row = db.execute(
                "SELECT created_s FROM cm_site_audit WHERE actor_id=%s AND action='minecraft.rename' ORDER BY created_s DESC LIMIT 1",
                (user["id"],),
            ).fetchone()
            if row:
                last_rename_s = int(row["created_s"] or 0)
    except Exception:
        pass
    next_rename_at = (last_rename_s + RENAME_COOLDOWN_S) * 1000 if last_rename_s and (time.time() - last_rename_s < RENAME_COOLDOWN_S) else 0
    return {
        "ok": True,
        "linked": bool(mc_uuid and mc_name),
        "mcName": mc_name,
        "mcUuid": mc_uuid,
        "authmeExists": info["authmeExists"],
        "passwordStatusKnown": info["authmeExists"] is not None,
        "whitelisted": info["whitelisted"],
        "nextRenameAt": next_rename_at,
    }


@router.post("/game-link")
async def game_link(request: Request):
    user = current_user(request)
    database = request.app.state.database
    throttle(database, "game-link:" + user["id"], 10, 600)
    if user.get("minecraft_uuid"):
        fail(409, "already_linked", "У этого аккаунта уже привязан ник. Используй смену ника.")
    data = await request.json()
    nick = str(data.get("mcName") or "").strip()
    game_pw = _validate_game_password(str(data.get("gamePassword") or ""))
    if not MC_NAME_RE.fullmatch(nick):
        fail(400, "invalid_nick", "Ник: от 3 до 16 символов (латиница, цифры и _).")
    mc_uuid = offline_mc_uuid(nick)
    now_ms = int(time.time() * 1000)

    # Check PostgreSQL uniqueness first before touching disk!
    with database.transaction() as db:
        for q, col in (
            ("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "site_account_id"),
        ):
            hit = db.execute(q, (mc_uuid, nick.lower())).fetchone()
            if hit and hit[col] and hit[col] != user["id"]:
                fail(409, "nick_taken", "Этот ник уже занят другим аккаунтом.")

    # Write whitelist + AuthMe on disk (checks authme.db & whitelist.json uniqueness too!)
    pwh = authme_sha_hash(game_pw)
    hres = _run_helper({"op": "register_nick", "mcName": nick, "mcUuid": mc_uuid, "passwordHash": pwh})

    with database.transaction() as db:
        db.execute(
            "UPDATE cm_site_users SET minecraft_uuid=%s, minecraft_name=%s, updated_s=%s WHERE id=%s",
            (mc_uuid, nick, now_ms // 1000, user["id"]),
        )
        db.execute(
            "INSERT INTO site_accounts(id,username,username_norm,password_hash,role,enabled,minecraft_uuid,minecraft_name,created_at,updated_at,last_login_at) "
            "VALUES(%s,%s,%s,'external-website-session','player',1,%s,%s,%s,%s,0) "
            "ON CONFLICT(id) DO UPDATE SET minecraft_uuid=excluded.minecraft_uuid, minecraft_name=excluded.minecraft_name, updated_at=excluded.updated_at",
            (user["id"], user["name"], user["name"].lower(), mc_uuid, nick, now_ms, now_ms),
        )
        db.execute(
            "INSERT INTO minecraft_account_links(minecraft_uuid,minecraft_name,site_account_id,status,linked_at,updated_at) "
            "VALUES(%s,%s,%s,'ACTIVE',%s,%s) "
            "ON CONFLICT(minecraft_uuid) DO UPDATE SET site_account_id=excluded.site_account_id, minecraft_name=excluded.minecraft_name, status='ACTIVE', updated_at=excluded.updated_at",
            (mc_uuid, nick, user["id"], now_ms, now_ms),
        )
        db.execute(
            "INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at) "
            "VALUES(%s,%s,%s,'PLAYER','AR',0,'ACTIVE',0,%s,%s) ON CONFLICT(account_id) DO NOTHING",
            ("ar:" + mc_uuid, mc_uuid, nick, now_ms, now_ms),
        )
    database.audit(user, "minecraft.link_site", nick, details={"uuid": mc_uuid})
    return {
        "ok": True,
        "mcName": nick,
        "mcUuid": mc_uuid,
        "whitelistReloadPending": bool(hres.get("whitelistReloadPending", True)),
    }


@router.post("/game-password")
async def game_password(request: Request):
    user = current_user(request)
    database = request.app.state.database
    throttle(database, "game-pw:" + user["id"], 10, 600)
    mc_name = str(user.get("minecraft_name") or "")
    if not mc_name:
        fail(400, "not_linked", "Сначала привяжи ник Minecraft.")
    data = await request.json()
    site_pw = str(data.get("sitePassword") or "")
    if not verify_password(site_pw, user["password_hash"]):
        fail(403, "invalid_password", "Неверный текущий пароль от сайта.")
    new_game_pw = _validate_game_password(str(data.get("newGamePassword") or ""))
    pwh = authme_sha_hash(new_game_pw)
    hres = _run_helper({"op": "set_password", "mcName": mc_name, "passwordHash": pwh})
    database.audit(user, "minecraft.password_changed", mc_name, details={"created": bool(hres.get("created"))})
    return {"ok": True, "mcName": mc_name, "created": bool(hres.get("created"))}


@router.post("/game-rename")
async def game_rename(request: Request):
    user = current_user(request)
    database = request.app.state.database
    throttle(database, "game-ren:" + user["id"], 6, 900)
    old_name = str(user.get("minecraft_name") or "")
    old_uuid = str(user.get("minecraft_uuid") or "")
    if not old_name or not old_uuid:
        fail(400, "not_linked", "Сначала привяжи ник Minecraft.")
    data = await request.json()
    site_pw = str(data.get("sitePassword") or "")
    if not verify_password(site_pw, user["password_hash"]):
        fail(403, "invalid_password", "Неверный текущий пароль от сайта.")
    new_name = str(data.get("newMcName") or "").strip()
    if not MC_NAME_RE.fullmatch(new_name):
        fail(400, "invalid_nick", "Ник: от 3 до 16 символов (латиница, цифры и _).")
    if new_name.lower() == old_name.lower():
        fail(400, "same_nick", "Новый ник совпадает с текущим.")

    now_s = int(time.time())
    with database.transaction() as db:
        last = db.execute(
            "SELECT created_s FROM cm_site_audit WHERE actor_id=%s AND action='minecraft.rename' ORDER BY created_s DESC LIMIT 1",
            (user["id"],),
        ).fetchone()
        if last and (now_s - int(last["created_s"] or 0)) < RENAME_COOLDOWN_S:
            left_h = max(1, int((RENAME_COOLDOWN_S - (now_s - int(last["created_s"]))) // 3600) + 1)
            fail(429, "rename_cooldown", f"Смена ника доступна раз в 24 часа. Осталось примерно {left_h} ч.")

    new_uuid = offline_mc_uuid(new_name)
    _require_offline(old_name)

    # Verify target nick/UUID is free in PostgreSQL first!
    with database.transaction() as db:
        for q, col in (
            ("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "site_account_id"),
        ):
            hit = db.execute(q, (new_uuid, new_name.lower())).fetchone()
            if hit and hit[col] and hit[col] != user["id"]:
                fail(409, "nick_taken", "Этот ник уже занят другим игроком.")
        bank_hit = db.execute("SELECT owner_uuid FROM cmv4_bank_accounts WHERE account_id=%s", ("ar:" + new_uuid,)).fetchone()
        if bank_hit and bank_hit["owner_uuid"] != old_uuid:
            fail(409, "nick_taken", "Для нового ника уже существует игровой банковский счёт.")

    # Backup + migrate AuthMe, whitelist.json, players/data, stats, advancements on disk!
    hres = _run_helper({
        "op": "rename_nick",
        "oldName": old_name,
        "oldUuid": old_uuid,
        "newName": new_name,
        "newUuid": new_uuid,
    })

    # Migrate core PostgreSQL identity, economy, skins, photos, promos, wrapped, bans in ONE transaction!
    migrations = [
        ("UPDATE cm_site_users SET minecraft_uuid=%s, minecraft_name=%s, updated_s=%s WHERE id=%s", (new_uuid, new_name, now_s, user["id"])),
        ("UPDATE site_accounts SET minecraft_uuid=%s, minecraft_name=%s, updated_at=%s WHERE id=%s", (new_uuid, new_name, now_s * 1000, user["id"])),
        ("UPDATE minecraft_account_links SET minecraft_uuid=%s, minecraft_name=%s, updated_at=%s WHERE minecraft_uuid=%s", (new_uuid, new_name, now_s * 1000, old_uuid)),
        ("UPDATE whitelist_account_links SET minecraft_uuid=%s, minecraft_name=%s WHERE minecraft_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE cmv4_bank_accounts SET owner_uuid=%s, owner_name=%s, account_id=%s WHERE owner_uuid=%s", (new_uuid, new_name, "ar:" + new_uuid, old_uuid)),
        ("UPDATE cmv4_players SET uuid=%s WHERE uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cmv4_account_links SET minecraft_uuid=%s WHERE minecraft_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cmv7_ar_balances SET uuid=%s WHERE uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cmv7_ar_assets SET owner_uuid=%s, owner_name=%s WHERE owner_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE cm_site_skins SET player_uuid=%s WHERE player_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_photo_limits SET owner_uuid=%s WHERE owner_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_photo_maps SET owner_uuid=%s WHERE owner_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_photo_printable SET owner_uuid=%s WHERE owner_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_photo_projects SET owner_uuid=%s WHERE owner_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_promo_redemptions SET player_uuid=%s, player_name=%s WHERE player_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE cm_wrapped_stats SET player_uuid=%s WHERE player_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE donation_accounts SET player_uuid=%s, player_name=%s WHERE player_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE donation_balance_ledger SET player_uuid=%s WHERE player_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE donation_purchases SET player_uuid=%s, player_name=%s WHERE player_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE donation_item_claims SET player_uuid=%s WHERE player_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_launcher_bans SET mc_uuid=%s, mc_name=%s WHERE mc_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE cm_launcher_events SET mc_uuid=%s, mc_name=%s WHERE mc_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE cm_launcher_crashes SET mc_name=%s WHERE lower(mc_name)=%s", (new_name, old_name.lower())),
        ("UPDATE cm_web_black_links SET minecraft_uuid=%s, minecraft_name=%s WHERE minecraft_uuid=%s", (new_uuid, new_name, old_uuid)),
        ("UPDATE bank_pin_hashes SET minecraft_uuid=%s WHERE minecraft_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE player_settings SET minecraft_uuid=%s WHERE minecraft_uuid=%s", (new_uuid, old_uuid)),
        ("UPDATE cm_admin_users SET minecraft_uuid=%s, minecraft_name=%s WHERE minecraft_uuid=%s", (new_uuid, new_name, old_uuid)),
    ]
    with database.transaction() as db:
        # Critical identity tables MUST succeed atomically (never swallow errors)
        db.execute(
            "UPDATE cm_site_users SET minecraft_uuid=%s, minecraft_name=%s, updated_s=%s WHERE id=%s",
            (new_uuid, new_name, now_s, user["id"]),
        )
        db.execute(
            "UPDATE site_accounts SET minecraft_uuid=%s, minecraft_name=%s, updated_at=%s WHERE id=%s",
            (new_uuid, new_name, now_s * 1000, user["id"]),
        )
        db.execute(
            "UPDATE minecraft_account_links SET minecraft_uuid=%s, minecraft_name=%s, updated_at=%s WHERE minecraft_uuid=%s",
            (new_uuid, new_name, now_s * 1000, old_uuid),
        )
        for i, (sql, params) in enumerate(migrations[3:]):
            sp = f"sp_ren_{i}"
            db.execute(f"SAVEPOINT {sp}")
            try:
                db.execute(sql, params)
                db.execute(f"RELEASE SAVEPOINT {sp}")
            except Exception:
                db.execute(f"ROLLBACK TO SAVEPOINT {sp}")
                db.execute(f"RELEASE SAVEPOINT {sp}")

    database.audit(
        user,
        "minecraft.rename",
        f"{old_name}->{new_name}",
        details={"oldUuid": old_uuid, "newUuid": new_uuid, "movedFiles": hres.get("movedFiles", [])},
    )
    return {
        "ok": True,
        "oldName": old_name,
        "mcName": new_name,
        "mcUuid": new_uuid,
        "movedFiles": hres.get("movedFiles", []),
        "whitelistReloadPending": bool(hres.get("whitelistReloadPending", True)),
    }
