"""Consume a native in-game proof and update both existing identity stores atomically."""
import hashlib
import hmac
import re
import secrets
import time
import uuid

from . import native
from .security import fail

TTL_MS = 5 * 60 * 1000
CODE = re.compile("[" + native.ALPHABET + "]{8}")


def _hash(secret, actor_id, code):
    return hmac.new(secret.encode(), f"fabric-link:{actor_id}:{code}".encode(), hashlib.sha256).hexdigest()


def start(game, user, name):
    from .native_game_setup import enabled
    if enabled():fail(409,"native_setup_required","Войдите в Minecraft и задайте игровой пароль в форме.")
    if not native.MC_NAME.fullmatch(str(name)):
        fail(400, "invalid_player", "Проверьте ник Minecraft.")
    if user.get("minecraft_uuid"):
        fail(409, "already_linked", "У этого аккаунта уже есть привязанный игровой профиль.")
    if game.database.sqlite:
        fail(503, "site_bridge_unavailable", "Для привязки нужна основная база игры.")
    if not user.get("email_verified"):fail(403,"email_unverified","Сначала подтвердите почту.")
    from .game_identity import pending_profile,reservation_schema
    with game.database.transaction() as db:
        reservation_schema(db)
        pending=pending_profile(db,user)
        reserved=db.execute("SELECT user_id,status,expires_s,ready FROM cm_site_game_reservations WHERE mc_name_norm=%s",(name.lower(),)).fetchone()
        if (pending and pending["mc_name"]!=name) or (reserved and (reserved["user_id"]!=user["id"] or reserved["status"]!="PENDING" or not reserved["ready"] or reserved["expires_s"]<=int(time.time()))):fail(409,"identity_conflict","Подтвердите свой действующий зарезервированный игровой ник.")
    code = "".join(secrets.choice(native.ALPHABET) for _ in range(8))
    proof = native.call("link", {"player": name, "code": code})["data"]
    identity = native.canonical_uuid(proof.get("uuid"))
    confirmed_name = str(proof.get("name", ""))
    if not identity or not native.MC_NAME.fullmatch(confirmed_name) or name.lower() != confirmed_name.lower():
        fail(503, "site_bridge_unavailable", "Игра не подтвердила профиль.")
    now = int(time.time() * 1000)
    with game.database.transaction() as db:
        current = db.execute("SELECT minecraft_uuid FROM cm_site_users WHERE id=%s AND enabled=1 FOR UPDATE", (user["id"],)).fetchone()
        if not current or current["minecraft_uuid"]:
            fail(409, "already_linked", "Привязка аккаунта уже изменилась.")
        db.execute(
            "INSERT INTO one_time_link_codes(id,site_account_id,minecraft_name,minecraft_uuid,code_hash,status,created_at,expires_at)"
            " VALUES(%s,%s,%s,%s,%s,'PENDING',%s,%s)",
            ("fabric-" + uuid.uuid4().hex, user["id"], confirmed_name, identity,
             _hash(game.settings.secret_key, user["id"], code), now, now + TTL_MS),
        )
    return {"ok": True, "deliveredInGame": True, "expiresAt": now + TTL_MS, "minecraftName": confirmed_name}


def confirm(game, user, incoming):
    from .native_game_setup import enabled
    if enabled():fail(409,"native_setup_required","Привязка завершается в Minecraft после задания пароля.")
    code = str(incoming or "").strip().upper()
    if not CODE.fullmatch(code) or game.database.sqlite:
        fail(403, "invalid_code", "Код неверный или истёк.")
    now = int(time.time() * 1000)
    expected = _hash(game.settings.secret_key, user["id"], code)
    with game.database.transaction() as db:
        owner = db.execute("SELECT * FROM cm_site_users WHERE id=%s AND enabled=1 FOR UPDATE", (user["id"],)).fetchone()
        if not owner or owner["minecraft_uuid"]:
            fail(409, "already_linked", "У аккаунта уже есть игровой профиль.")
        codes = db.execute(
            "SELECT id,minecraft_uuid,minecraft_name,code_hash FROM one_time_link_codes"
            " WHERE site_account_id=%s AND left(id,7)='fabric-' AND status='PENDING' AND expires_at>%s"
            " ORDER BY created_at DESC LIMIT 8 FOR UPDATE",
            (user["id"], now),
        ).fetchall()
        found = next((row for row in codes if hmac.compare_digest(str(row["code_hash"]), expected)), None)
        if not found:
            fail(403, "invalid_code", "Код неверный или истёк.")
        identity, name = native.canonical_uuid(found["minecraft_uuid"]), str(found["minecraft_name"])
        if not identity or not native.MC_NAME.fullmatch(name):
            fail(409, "identity_conflict", "Игра не подтвердила профиль.")
        from .game_identity import reservation_schema,_approval_for
        reservation_schema(db)
        res=db.execute("SELECT * FROM cm_site_game_reservations WHERE user_id=%s OR mc_uuid=%s OR mc_name_norm=%s FOR UPDATE",(user["id"],identity,name.lower())).fetchall()
        if any(r["user_id"]!=user["id"] or r["mc_uuid"]!=identity or r["status"]!="PENDING" or not r["ready"] or r["expires_s"]<=now//1000 for r in res):fail(409,"identity_conflict","Временная привязка истекла или принадлежит другому аккаунту.")
        # Serialize two independent site accounts trying to link the same UUID or display name.
        for value in sorted(("mc-uuid:" + identity, "mc-name:" + name.lower())):
            db.execute("SELECT pg_advisory_xact_lock(hashtextextended(%s, 735398))", (value,))
        probes = (
            ("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "site_account_id"),
            ("SELECT site_account_id FROM whitelist_account_links WHERE minecraft_uuid=%s", "site_account_id"),
        )
        for query, column in probes:
            for claimed in db.execute(query, (identity, name.lower()) if query.count("%s") == 2 else (identity,)).fetchall():
                if claimed[column] and claimed[column] != user["id"]:
                    fail(409, "identity_conflict", "Этот игровой профиль уже привязан. Восстановите доступ к своему аккаунту.")
        legacy = db.execute("SELECT minecraft_uuid FROM site_accounts WHERE id=%s FOR UPDATE", (user["id"],)).fetchone()
        if legacy and legacy["minecraft_uuid"] and legacy["minecraft_uuid"] != identity:
            fail(409, "identity_conflict", "Существующая привязка требует ручной сверки. Обратитесь в поддержку.")
        db.execute(
            "INSERT INTO site_accounts(id,username,username_norm,password_hash,role,enabled,minecraft_uuid,minecraft_name,"
            "created_at,updated_at,last_login_at) VALUES(%s,%s,%s,%s,'player',1,%s,%s,%s,%s,0)"
            " ON CONFLICT(id) DO UPDATE SET minecraft_uuid=excluded.minecraft_uuid,minecraft_name=excluded.minecraft_name,"
            " updated_at=excluded.updated_at",
            (user["id"], owner["name"], owner["name_norm"], "external-website-session", identity, name, now, now),
        )
        db.execute(
            "INSERT INTO minecraft_account_links(minecraft_uuid,minecraft_name,site_account_id,status,linked_at,updated_at)"
            " VALUES(%s,%s,%s,'ACTIVE',%s,%s) ON CONFLICT(minecraft_uuid) DO UPDATE SET"
            " site_account_id=excluded.site_account_id,minecraft_name=excluded.minecraft_name,status='ACTIVE',updated_at=excluded.updated_at",
            (identity, name, user["id"], now, now),
        )
        db.execute(
            "INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at)"
            " VALUES(%s,%s,%s,'PLAYER','AR',0,'ACTIVE',0,%s,%s) ON CONFLICT(account_id) DO NOTHING",
            ("ar:" + identity, identity, name, now, now),
        )
        approval=_approval_for(user["id"]) or {}
        permanent=approval.get("permanent") is True and approval.get("name")==name and approval.get("uuid")==identity
        if permanent:
            db.execute("UPDATE cm_site_game_reservations SET status='COMPLETE',password_hash='',previous_hash='' WHERE user_id=%s AND status='PENDING'",(user["id"],))
        else:
            db.execute("UPDATE cm_site_game_reservations SET status='LINKED_TEMP' WHERE user_id=%s AND status='PENDING'",(user["id"],))
        db.execute("UPDATE cm_site_users SET minecraft_uuid=%s,minecraft_name=%s,updated_s=%s WHERE id=%s",
                   (identity, name, now // 1000, user["id"]))
        db.execute("UPDATE one_time_link_codes SET status='EXPIRED' WHERE site_account_id=%s AND left(id,7)='fabric-' AND status='PENDING'", (user["id"],))
        db.execute("UPDATE one_time_link_codes SET status='USED',used_at=%s WHERE id=%s", (now, found["id"]))
    game.database.audit(user, "minecraft.link", name)
    # Keep the existing idempotent welcome credit when one was previously earned.
    # A provider outage must not undo the already committed link.
    try:
        game._deliver_signup_bonus(user, {"minecraftUuid": identity, "minecraftName": name})
    except Exception as error:
        import logging
        logging.getLogger("copimine.site").warning("Post-link welcome delivery deferred: %s", type(error).__name__)
    return {"ok": True}
