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

from fastapi import APIRouter, Request, Response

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


HELPER_SOCK = "/run/copimine-identity/helper.sock"


def _run_helper(payload: dict) -> dict:
    import socket
    raw_req = json.dumps(payload, ensure_ascii=False).encode("utf-8") + b"\n"
    raw_resp = b""
    try:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as s:
            s.settimeout(20.0)
            s.connect(HELPER_SOCK)
            s.sendall(raw_req)
            s.shutdown(socket.SHUT_WR)
            chunks = []
            while True:
                buf = s.recv(4096)
                if not buf:
                    break
                chunks.append(buf)
            raw_resp = b"".join(chunks)
    except OSError:
        # Fallback for direct non-NoNewPrivileges CLI invocation
        try:
            proc = subprocess.run(
                ["sudo", "-n", HELPER],
                input=json.dumps(payload, ensure_ascii=False),
                text=True,
                capture_output=True,
                timeout=20,
                check=False,
            )
            raw_resp = (proc.stdout or "").encode("utf-8")
        except (OSError, subprocess.TimeoutExpired):
            fail(503, "identity_helper_unavailable", "Сервис синхронизации с игровым сервером недоступен.")
    try:
        lines = [ln for ln in raw_resp.decode("utf-8", errors="replace").splitlines() if ln.strip()]
        data = json.loads(lines[-1])
    except Exception:
        fail(503, "identity_helper_error", "Не удалось получить ответ от сервиса синхронизации.")
    if not data.get("ok"):
        fail(int(data.get("status") or 400), str(data.get("code") or "identity_error"), str(data.get("message") or "Ошибка операции."))
    return data


def _require_offline(mc_name: str) -> None:
    try:
        st = native.call("status")
        players = st.get("data", {}).get("onlinePlayers") or []
        if any(str(p.get("name", "") if isinstance(p,dict) else p).lower() == mc_name.lower() for p in players):
            fail(409, "player_online", "Выйдите с сервера Minecraft перед изменением игровых данных.")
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
    with request.app.state.database.transaction() as db:
        pending=pending_profile(db,user)
        reserved=db.execute("SELECT mc_name,mc_uuid,status,expires_s,ready FROM cm_site_game_reservations WHERE user_id=%s",(user["id"],)).fetchone()
        password_request_schema(db)
        reset_request=db.execute("SELECT status,created_s FROM cm_site_game_password_requests WHERE user_id=%s AND mc_uuid=%s",(user["id"],mc_uuid)).fetchone()
    if reserved and not mc_uuid:
        try:
            got=_run_helper({"op":"inspect","mcName":reserved["mc_name"],"mcUuid":reserved["mc_uuid"]})
            info={k:got.get(k) if isinstance(got.get(k),bool) else None for k in info}
        except Exception:pass
    from .native_game_setup import enabled as native_setup_enabled
    return {
        "ok": True,
        "reservationMode":"approved" if _approval_for(user["id"]) else ("general" if __import__("os").getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "")=="1" else "unavailable"),
        "approvedName":(_approval_for(user["id"]) or {}).get("name", ""),
        "approvedPermanent":(_approval_for(user["id"]) or {}).get("permanent") is True,
        "pending":bool(pending),
        "pendingName":reserved["mc_name"] if reserved else "",
        "reservationStatus":reserved["status"] if reserved else "",
        "nativeSetup":native_setup_enabled(),
        "canEnter":bool(pending and info["whitelisted"] is True and info["authmeExists"] is True),
        "pendingExpiresAt":pending["expires_s"] if pending else 0,
        "passwordChangeRequestPending": bool(reset_request and reset_request["status"]=="PENDING"),
        "linked": bool(mc_uuid and mc_name),
        "mcName": mc_name,
        "mcUuid": mc_uuid,
        "authmeExists": info["authmeExists"],
        "passwordStatusKnown": info["authmeExists"] is not None,
        "whitelisted": info["whitelisted"],
        "nextRenameAt": next_rename_at,
    }


def _approval_for(user_id):
    import os
    path=os.getenv("COPIMINE_PREWHITELIST_APPROVALS","")
    if not path:return None
    try:
        with open(path,encoding="utf8") as f: approved=json.load(f)
        entry=approved.get(user_id)
        return entry if isinstance(entry,dict) and set(entry)<={"name","uuid","permanent"} and {"name","uuid"}<=set(entry) else None
    except (OSError,ValueError,TypeError):return None


def _prewhitelist_approved(user_id,nick,ident):
    entry=_approval_for(user_id)
    return bool(entry and entry.get("name")==nick and entry.get("uuid")==ident)


def _provision_request(user_id,nick,ident,new,previous=""):
    if _prewhitelist_approved(user_id,nick,ident):return {"op":"adopt_prewhitelisted","siteId":user_id,"mcName":nick,"mcUuid":ident,"passwordHash":new,"expectedHash":previous}
    return {"op":"ensure_pending","mcName":nick,"mcUuid":ident,"passwordHash":new,"expectedHash":previous}


def reservation_schema(db):
    db.execute("""CREATE TABLE IF NOT EXISTS cm_site_game_reservations(user_id TEXT PRIMARY KEY,mc_name TEXT NOT NULL,mc_name_norm TEXT UNIQUE NOT NULL,mc_uuid TEXT UNIQUE NOT NULL,password_hash TEXT NOT NULL,previous_hash TEXT NOT NULL DEFAULT '',ready INTEGER NOT NULL DEFAULT 0,updated_s BIGINT NOT NULL DEFAULT 0,expires_s BIGINT NOT NULL,status TEXT NOT NULL CHECK(status IN ('PENDING','LINKED_TEMP','EXPIRED','COMPLETE')))""")


def pending_profile(db,user):
    reservation_schema(db)
    if not user["email_verified"]:return None
    from .native_game_setup import schema as setup_schema
    setup_schema(db)
    return db.execute("SELECT mc_name,mc_uuid,expires_s FROM cm_site_game_reservations r WHERE user_id=%s AND status='PENDING' AND ready=1 AND (expires_s>%s OR EXISTS(SELECT 1 FROM cm_site_game_setup_intents i WHERE i.user_id=r.user_id AND i.status='PREPARED'))",(user["id"],int(time.time()))).fetchone()


@router.post("/game-link")
async def game_link(request: Request, response: Response):
    user=current_user(request,fresh=True);database=request.app.state.database
    throttle(database,"game-link:"+user["id"],5,600)
    data=await request.json();nick=str(data.get("mcName") or "").strip()
    result=reserve_game_identity(database,user,nick)
    response.headers["Cache-Control"]="no-store, private"
    return result


def reserve_game_identity(database,user,nick):
    if not user.get("email_verified"):fail(403,"email_unverified","Сначала подтвердите почту.")
    if user.get("minecraft_uuid"):fail(409,"already_linked","Игровой профиль уже привязан.")
    if not MC_NAME_RE.fullmatch(nick):fail(400,"invalid_nick","Ник: от 3 до 16 символов (латиница, цифры и _).")
    ident=offline_mc_uuid(nick)
    if __import__("os").getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "")!="1" and not _prewhitelist_approved(user["id"],nick,ident):
        fail(503,"whitelist_unavailable","Автоматическая привязка станет доступна после обновления игрового сервера.")
    if (_approval_for(user["id"]) or {}).get("permanent") is True:
        fail(409,"password_set_by_admin","Пароль этого ника задал администратор. Войдите с ним в игру и запросите код подтверждения.")
    now=int(time.time());expires=now+1800
    password="".join(secrets.choice(native.ALPHABET) for _ in range(8));hashed=authme_sha_hash(password)
    with database.transaction() as db:
        reservation_schema(db);db.execute("SELECT id FROM cm_site_users WHERE id=%s FOR UPDATE",(user["id"],)).fetchone()
        for value in sorted(("mc-uuid:"+ident,"mc-name:"+nick.lower())):db.execute("SELECT pg_advisory_xact_lock(hashtextextended(%s,735398))",(value,))
        owner=db.execute("SELECT * FROM cm_site_game_reservations WHERE user_id=%s OR mc_name_norm=%s OR mc_uuid=%s FOR UPDATE",(user["id"],nick.lower(),ident)).fetchall()
        if any(r["user_id"]!=user["id"] or r["mc_uuid"]!=ident for r in owner):fail(409,"nick_taken","Ник занят или ранее зарезервирован другой профиль.")
        for query,col in (("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s","id"),("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s","id"),("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s","site_account_id"),("SELECT site_account_id FROM whitelist_account_links WHERE minecraft_uuid=%s","site_account_id")):
            if any(r[col] for r in db.execute(query,(ident,nick.lower()) if query.count("%s")==2 else (ident,)).fetchall()):fail(409,"nick_taken","Этот ник уже привязан.")
        from .native_game_setup import schema as setup_schema
        setup_schema(db)
        if db.execute("SELECT 1 FROM cm_site_game_setup_intents WHERE user_id=%s AND status='PREPARED'",(user["id"],)).fetchone():fail(409,"setup_in_progress","Настройка пароля уже начата. Войдите в игру с новым паролем, чтобы завершить её.")
        old=owner[0] if owner else None
        if old and old["status"] not in ("PENDING","EXPIRED"):fail(409,"already_linked","Профиль уже изменился.")
        if old and old["ready"] and old["status"]=="PENDING" and old["expires_s"]>now:fail(409,"password_active","Временный пароль ещё действует. Повторный выпуск возможен после истечения срока.")
        if old and not old["ready"] and old["updated_s"]>now-30:fail(409,"provisioning","Синхронизация ещё идёт. Повторите через полминуты.")
        if old and not old["ready"]:
            # Reconcile a previously interrupted provisioning attempt before generating another hash.
            _run_helper(_provision_request(user["id"],nick,ident,old["password_hash"],old["previous_hash"]))
        prior=old["password_hash"] if old else ""
        alternate=""
        # Durable reservation before any disk write. A timeout/crash cannot transfer the nickname to someone else.
        db.execute("INSERT INTO cm_site_game_reservations(user_id,mc_name,mc_name_norm,mc_uuid,password_hash,previous_hash,ready,updated_s,expires_s,status) VALUES(%s,%s,%s,%s,%s,%s,0,%s,%s,'PENDING') ON CONFLICT(user_id) DO UPDATE SET password_hash=excluded.password_hash,previous_hash=excluded.previous_hash,ready=0,updated_s=excluded.updated_s,expires_s=excluded.expires_s,status='PENDING'",(user["id"],nick,nick.lower(),ident,hashed,prior,now,expires))
    # Idempotent compare-and-swap accepts only hashes from this durable reservation; never accepts an unrelated player.
    req=_provision_request(user["id"],nick,ident,hashed,prior)
    _run_helper(req)
    with database.transaction() as db:
        changed=db.execute("UPDATE cm_site_game_reservations SET ready=1,previous_hash='',updated_s=%s WHERE user_id=%s AND password_hash=%s AND ready=0 AND status='PENDING'",(int(time.time()),user["id"],hashed)).rowcount
        if changed!=1:fail(409,"identity_changed","Игровой профиль изменился. Запросите новый пароль.")
    database.audit(user,"minecraft.reserved",nick)
    return {"ok":True,"pending":True,"mcName":nick,"temporaryPassword":password,"expiresAt":expires,"whitelistReloadPending":False,"whitelisted":True,"nativeSetup":__import__("backend.native_game_setup",fromlist=["enabled"]).enabled()}


def expire_pending(database):
    now=int(time.time());expired=0
    with database.transaction() as db:
        reservation_schema(db)
        from .native_game_setup import schema as setup_schema,enabled as setup_enabled
        setup_schema(db)
        for row in db.execute("SELECT * FROM cm_site_game_reservations r WHERE ready=1 AND status IN ('PENDING','LINKED_TEMP') AND expires_s<=%s AND NOT EXISTS(SELECT 1 FROM cm_site_game_setup_intents i WHERE i.user_id=r.user_id AND i.status='PREPARED') FOR UPDATE SKIP LOCKED LIMIT 4",(now,)).fetchall():
            approved=_approval_for(row["user_id"]) or {}
            if setup_enabled() and approved.get("permanent") is True and approved.get("name")==row["mc_name"] and approved.get("uuid")==row["mc_uuid"]:
                db.execute("UPDATE cm_site_game_reservations SET expires_s=%s WHERE user_id=%s",(now+86400,row["user_id"]));continue
            hashed=authme_sha_hash(secrets.token_urlsafe(32))
            req={"op":"refresh_pending" if setup_enabled() or row["status"]!="PENDING" else "revoke_pending","mcName":row["mc_name"],"mcUuid":row["mc_uuid"],"passwordHash":hashed,"expectedHash":row["password_hash"]}
            if _prewhitelist_approved(row["user_id"],row["mc_name"],row["mc_uuid"]):req=_provision_request(row["user_id"],row["mc_name"],row["mc_uuid"],hashed,row["password_hash"])
            try:_run_helper(req)
            except Exception:
                __import__("logging").getLogger("copimine.site").warning("Temporary game password expiry deferred: game sync unavailable")
                continue
            db.execute("UPDATE cm_site_game_reservations SET password_hash=%s,previous_hash='',status=%s WHERE user_id=%s",(hashed,"EXPIRED" if row["status"]=="PENDING" else "COMPLETE",row["user_id"]));expired+=1
    return expired


def password_request_schema(db):
    db.execute("""CREATE TABLE IF NOT EXISTS cm_site_game_password_requests(user_id TEXT PRIMARY KEY,request_id TEXT NOT NULL,mc_uuid TEXT NOT NULL,mc_name TEXT NOT NULL,status TEXT NOT NULL CHECK(status IN ('PENDING','COMPLETED')),created_s BIGINT NOT NULL,handled_s BIGINT NOT NULL DEFAULT 0,handled_by TEXT NOT NULL DEFAULT '')""")


@router.post("/game-password-request")
async def request_game_password(request: Request):
    user=current_user(request,fresh=True);database=request.app.state.database
    throttle(database,"game-pw-request:"+user["id"],5,3600)
    try:data=await request.json()
    except (ValueError,TypeError):fail(400,"invalid_parameters","Некорректный запрос.")
    if data!={}:fail(400,"invalid_parameters","Не указывайте пароли. Запрос не требует дополнительных данных.")
    now=int(time.time());created=False
    with database.transaction() as db:
        password_request_schema(db)
        owner=db.execute("SELECT id,minecraft_uuid,minecraft_name,enabled FROM cm_site_users WHERE id=%s FOR UPDATE",(user["id"],)).fetchone()
        if not owner or not owner["enabled"] or not owner["minecraft_uuid"] or not owner["minecraft_name"]:fail(409,"not_linked","Сначала подтвердите игровой профиль.")
        existing=db.execute("SELECT * FROM cm_site_game_password_requests WHERE user_id=%s FOR UPDATE",(user["id"],)).fetchone()
        if not existing or existing["status"]!="PENDING" or existing["mc_uuid"]!=owner["minecraft_uuid"]:
            request_id=uuid.uuid4().hex;db.execute("INSERT INTO cm_site_game_password_requests(user_id,request_id,mc_uuid,mc_name,status,created_s,handled_s,handled_by) VALUES(%s,%s,%s,%s,'PENDING',%s,0,'') ON CONFLICT(user_id) DO UPDATE SET request_id=excluded.request_id,mc_uuid=excluded.mc_uuid,mc_name=excluded.mc_name,status='PENDING',created_s=excluded.created_s,handled_s=0,handled_by=''",(user["id"],request_id,owner["minecraft_uuid"],owner["minecraft_name"],now));created=True
    if created:database.audit(user,"minecraft.password_change_requested",user["id"])
    return {"ok":True,"pending":True,"message":"Запрос отправлен администратору. Игровой пароль пока не изменён."}


@router.post("/game-password")
async def game_password(request: Request):
    current_user(request)
    fail(403,"admin_password_only","Игровой пароль меняет только администратор. Запросите смену пароля в личном кабинете.")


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
