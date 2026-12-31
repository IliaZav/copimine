"""Expiring verification challenges and a durable SMTP outbox; no public inbox."""
from email.message import EmailMessage
from email.utils import formatdate
import hashlib
import hmac
import json
import logging
import re
import secrets
import smtplib
import ssl
import threading
import time
import os
import uuid

from fastapi import APIRouter, Request, Response
from . import mail_render
from .auth import create_user, issue_session
from .security import current_user, fail, hash_password, normalize_email, throttle, valid_name

router = APIRouter(prefix="/api/v7")

# Приветственный бонус донат-валюты за подтверждённую регистрацию.
SIGNUP_BONUS = 50


def _grant_signup_bonus(request: Request, user_id: str) -> None:
    """Отметить приветственный бонус на аккаунте.

    Донат-валюта живёт на игровом счёте, а на момент регистрации Minecraft ещё не
    привязан. Поэтому бонус фиксируется на аккаунте и перечисляется в игру при
    привязке (см. game.Game.link_confirm). Сбой не должен ломать регистрацию.
    """
    try:
        now = int(time.time())
        with request.app.state.database.transaction() as db:
            db.execute(
                "INSERT INTO cm_site_signup_bonus(id, amount, granted_s, dedup_player) VALUES(%s,%s,%s,'') "
                "ON CONFLICT (id) DO NOTHING",
                (user_id, SIGNUP_BONUS, now),
            )
    except Exception as error:  # noqa: BLE001 - регистрация важнее бонуса
        logging.getLogger("copimine.site").warning(
            "signup bonus failed user=%s error=%s", user_id, type(error).__name__
        )


def code_digest(settings, identifier, purpose, code):
    return hmac.new(settings.secret_key.encode(), (identifier + ":" + purpose + ":" + code).encode(), "sha256").hexdigest()


def _kick_outbox_async(database, settings) -> None:
    """Trigger immediate delivery of queued transactional email without blocking HTTP response.
    Safe alongside copimine-registration-outbox.timer thanks to FOR UPDATE SKIP LOCKED.
    """
    if getattr(database, "sqlite", False):
        return
    if not (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) or not settings.mail_domain_ready:
        return

    def _run():
        try:
            pump_outbox(database, settings, limit=2)
        except Exception as error:  # noqa: BLE001
            logging.getLogger("copimine.site").warning("async outbox kick failed: %s", type(error).__name__)

    threading.Thread(target=_run, name="cm-mail-kick", daemon=True).start()


def _check_mc_nick_taken(database, nick: str) -> tuple[bool, str]:
    """Check whether a Minecraft nickname is already claimed in PostgreSQL or live game auth/whitelist."""
    from .game_identity import MC_NAME_RE, _run_helper, offline_mc_uuid, reservation_schema

    if not MC_NAME_RE.fullmatch(nick):
        return True, "Ник Minecraft: от 3 до 16 латинских букв, цифр или _."
    ident = offline_mc_uuid(nick)
    nick_low = nick.lower()
    now = int(time.time())
    with database.transaction() as db:
        reservation_schema(db)
        res_row = db.execute(
            "SELECT status, expires_s FROM cm_site_game_reservations WHERE mc_name_norm=%s OR mc_uuid=%s",
            (nick_low, ident),
        ).fetchone()
        if res_row and (res_row["status"] in ("LINKED_TEMP", "COMPLETE") or (res_row["status"] == "PENDING" and int(res_row["expires_s"] or 0) > now)):
            return True, "Этот игровой ник уже зарезервирован или занят."
        for query, col in (
            ("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "id"),
            ("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s", "site_account_id"),
            ("SELECT site_account_id FROM whitelist_account_links WHERE minecraft_uuid=%s", "site_account_id"),
        ):
            try:
                sp = "sp_chk_mc"
                if not getattr(database, "sqlite", False):
                    db.execute(f"SAVEPOINT {sp}")
                hit = db.execute(query, (ident, nick_low) if query.count("%s") == 2 else (ident,)).fetchone()
                if not getattr(database, "sqlite", False):
                    db.execute(f"RELEASE SAVEPOINT {sp}")
                if hit and hit[col]:
                    return True, "Этот игровой ник уже привязан к другому аккаунту."
            except Exception:
                if not getattr(database, "sqlite", False):
                    try:
                        db.execute("ROLLBACK TO SAVEPOINT sp_chk_mc")
                        db.execute("RELEASE SAVEPOINT sp_chk_mc")
                    except Exception:
                        pass
    # Also inspect live Minecraft server authme.db / whitelist.json (fail-open on temporary helper outage)
    if not getattr(database, "sqlite", False):
        try:
            got = _run_helper({"op": "inspect", "mcName": nick, "mcUuid": ident})
            if got.get("authmeExists") is True or got.get("whitelisted") is True:
                return True, "Этот игровой ник уже занят на сервере Minecraft."
        except Exception:
            pass
    return False, ""


@router.get("/register/availability")
def register_availability(request: Request, username: str = "", mcName: str = ""):
    """Real-time availability check for site login and Minecraft nickname (never checks or leaks emails)."""
    database = request.app.state.database
    ip = request.client.host if request.client else "unknown"
    throttle(database, "reg-avail:" + ip, 60, 600)

    from .game_identity import MC_NAME_RE
    from .native_game_setup import enabled as native_setup_enabled

    out: dict = {
        "ok": True,
        "gameReservationsEnabled": os.getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "") == "1",
        "nativeSetup": native_setup_enabled(),
    }

    u = str(username or "").strip()
    if u:
        if not valid_name(u):
            out["username"] = {
                "valid": False,
                "available": False,
                "message": "От 3 до 32 символов: латиница, цифры и _.",
            }
        else:
            with database.transaction() as db:
                taken = db.execute("SELECT id FROM cm_site_users WHERE name_norm=%s", (u.lower(),)).fetchone() is not None
            out["username"] = {
                "valid": True,
                "available": not taken,
                "message": "Этот логин уже занят." if taken else "Логин свободен.",
            }

    mc = str(mcName or "").strip()
    if mc:
        if not MC_NAME_RE.fullmatch(mc):
            out["mcName"] = {
                "valid": False,
                "available": False,
                "message": "От 3 до 16 символов: латиница, цифры и _.",
            }
        else:
            taken, msg = _check_mc_nick_taken(database, mc)
            out["mcName"] = {
                "valid": True,
                "available": not taken,
                "message": msg if taken else "Ник Minecraft свободен.",
            }

    return out


def request_challenge(request, purpose, data):
    settings, database = request.app.state.settings, request.app.state.database
    import os as _os_chk
    if (not settings.smtp_host and not _os_chk.getenv("MAILOPOST_API_TOKEN", "").strip()) or not settings.mail_domain_ready:
        fail(503, "mail_not_configured", "Почта ещё не подключена. Войдите с паролем или обратитесь к владельцу проекта.")
    if purpose not in {"register", "login", "reset", "link_email"}:
        fail(400, "invalid_purpose", "Неизвестная операция подтверждения.")
    email = normalize_email(data.get("email"))
    ip = request.client.host if request.client else "unknown"
    throttle(database, "mail-ip:" + ip, 20, 3600)
    throttle(database, "mail-address:" + email, 3, 600)
    user_id, payload, deliver = None, {}, True
    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_site_users WHERE email_norm=%s", (email,)).fetchone()
    if purpose == "register":
        # Согласие на обработку персональных данных — обязательное условие, а не
        # украшение формы: проверяем на сервере, а не только галочкой в браузере.
        if data.get("consent") is not True or data.get("terms") is not True:
            fail(400, "consent_required", "Для создания аккаунта нужно принять правила и согласие на обработку данных.")
        name = str(data.get("username", data.get("name", ""))).strip()
        if not valid_name(name):
            fail(400, "invalid_name", "Логин: 3–32 латинских буквы, цифры или символ подчёркивания.")
        from .game_identity import MC_NAME_RE
        mc_name=str(data.get("mcName") or "").strip()
        if os.getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "") == "1" and not MC_NAME_RE.fullmatch(mc_name):
            fail(400,"invalid_nick","Укажите игровой ник: 3–16 латинских букв, цифры или _.")
        if mc_name and not MC_NAME_RE.fullmatch(mc_name):fail(400,"invalid_nick","Проверьте ник Minecraft.")
        payload = {"name": name, "password_hash": hash_password(data.get("password", "")),"mc_name":mc_name}
        with database.transaction() as db:
            name_taken = db.execute("SELECT id FROM cm_site_users WHERE name_norm=%s", (name.lower(),)).fetchone() is not None
        if name_taken:
            fail(409, "account_exists", "Этот логин на сайте уже занят. Выберите другой.")
        if mc_name and os.getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "") == "1":
            nick_taken, nick_msg = _check_mc_nick_taken(database, mc_name)
            if nick_taken:
                fail(409, "nick_taken", nick_msg or "Игровой ник уже занят. Выберите другой ник Minecraft.")
        if row:
            fail(409, "account_exists", "Аккаунт с такими данными уже существует. Попробуйте войти или восстановить пароль.")
    elif purpose == "link_email":
        user = current_user(request, fresh=True)
        user_id = user["id"]
        if row and row["id"] != user_id:
            fail(409, "account_exists", "Этот адрес уже используется другим аккаунтом.")
    else:
        deliver = bool(row and row["enabled"] and row["email_verified"])
        user_id = row["id"] if deliver else None
        if purpose == "reset":
            payload["password_hash"] = hash_password(data.get("password", ""))
    identifier, code, now = uuid.uuid4().hex, str(secrets.randbelow(1000000)).zfill(6), int(time.time())
    with database.transaction() as db:
        db.execute("UPDATE cm_site_mail_outbox SET expires_s=%s,body='',html='' WHERE sent_s=0 AND id IN (SELECT id FROM cm_site_challenges WHERE email=%s AND purpose=%s AND consumed_s=0)", (now, email, purpose))
        db.execute("UPDATE cm_site_challenges SET consumed_s=%s WHERE email=%s AND purpose=%s AND consumed_s=0", (now, email, purpose))
        db.execute("INSERT INTO cm_site_challenges(id,purpose,email,user_id,code_hash,payload,created_s,expires_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)", (identifier, purpose, email, user_id, code_digest(settings, identifier, purpose, code), json.dumps(payload), now, now + 600))
        if deliver:
            link = f"{settings.public_url.rstrip('/')}/#/confirm?challenge={identifier}"
            label = {"reset": "Задать новый пароль", "link_email": "Подтвердить почту"}.get(purpose, "Открыть CopiMine")
            body = mail_render.text_version(purpose=purpose, code=code, action_url=link)
            markup = mail_render.render(purpose=purpose, code=code, action_url=link, action_label=label, recipient=email)
            subject = mail_render.PURPOSE_COPY.get(purpose, ("Код подтверждения CopiMine",))[0] + " — CopiMine"
            db.execute("INSERT INTO cm_site_mail_outbox(id,recipient,subject,body,html,created_s,expires_s) VALUES(%s,%s,%s,%s,%s,%s,%s)", (identifier, email, subject, body, markup, now, now + 600))
    if deliver:
        _kick_outbox_async(database, settings)
    return {"ok": True, "challenge": identifier, "email": email, "expiresAt": now + 600, "ttlSeconds": 600, "resendAfter": 45, "queued": True, "message": "Код отправлен на почту. Если письма нет, проверьте папку «Спам»."}


@router.post("/request-code")
async def request_code(request: Request):
    data = await request.json()
    return request_challenge(request, data.get("purpose"), data)


@router.post("/confirm-code")
async def confirm_code(request: Request, response: Response):
    data = await request.json()
    identifier, code = str(data.get("challenge", "")), str(data.get("code", ""))
    if not re.fullmatch(r"[a-f0-9]{32}", identifier) or not re.fullmatch(r"[0-9]{6}", code):
        fail(400, "invalid_code", "Код неверный или истёк.")
    settings, database, now = request.app.state.settings, request.app.state.database, int(time.time())
    accepted, challenge, attempts_left = False, None, 0
    with database.transaction() as db:
        row = db.execute("SELECT * FROM cm_site_challenges WHERE id=%s FOR UPDATE", (identifier,)).fetchone()
        if row and row["consumed_s"] == 0 and row["expires_s"] > now and row["attempts"] < 5:
            challenge = dict(row)
            accepted = hmac.compare_digest(row["code_hash"], code_digest(settings, identifier, row["purpose"], code))
            if row["purpose"] == "link_email" and (not request.state.user or request.state.user["id"] != row["user_id"]):
                accepted = False
            new_attempts = int(row["attempts"]) + 1
            attempts_left = max(0, 5 - new_attempts)
            db.execute("UPDATE cm_site_challenges SET attempts=%s,consumed_s=%s WHERE id=%s", (new_attempts, now if accepted else 0, identifier))
    if not accepted:
        if challenge is not None and attempts_left > 0:
            fail(400, "invalid_code", f"Неверный код. Осталось попыток: {attempts_left}.")
        fail(400, "invalid_code", "Код неверный, истёк или исчерпаны попытки. Запросите новый код.")
    payload, purpose = json.loads(challenge["payload"]), challenge["purpose"]
    game_reservation = None
    if purpose == "register":
        user = create_user(database, payload["name"], None, email=challenge["email"], email_verified=True, encoded=payload["password_hash"])
        _grant_signup_bonus(request, user["id"])
        if payload.get("mc_name") and os.getenv("COPIMINE_GAME_RESERVATIONS_ENABLED", "") == "1":
            from .game_identity import reserve_game_identity
            from fastapi import HTTPException
            try: game_reservation=reserve_game_identity(database,user,payload["mc_name"])
            except HTTPException as error:
                game_reservation={"ok":False,"message":error.detail.get("message","Ник не удалось зарезервировать. Откройте настройки игрового профиля.")}
            except Exception as error:
                logging.getLogger("copimine.site").warning("Signup game reservation deferred: %s",type(error).__name__)
                game_reservation={"ok":False,"message":"Аккаунт создан. Получите игровой пароль в разделе привязки Minecraft."}
    else:
        with database.transaction() as db:
            row = db.execute("SELECT * FROM cm_site_users WHERE id=%s AND enabled=1", (challenge["user_id"],)).fetchone()
        if not row or (purpose in {"reset", "login"} and (not row["email_verified"] or row["email_norm"] != challenge["email"])) or (row["blocked_until_s"] and row["blocked_until_s"] > now):
            fail(400, "invalid_code", "Подтверждение недоступно. Проверьте данные и повторите запрос.")
        user = dict(row)
        with database.transaction() as db:
            locked = db.execute("SELECT * FROM cm_site_users WHERE id=%s FOR UPDATE", (user["id"],)).fetchone()
            if not locked or not locked["enabled"] or (purpose in {"reset", "login"} and (not locked["email_verified"] or locked["email_norm"] != challenge["email"])):
                fail(400, "invalid_code", "Запрос уже недействителен.")
            if purpose == "reset":
                db.execute("UPDATE cm_site_users SET password_hash=%s,updated_s=%s WHERE id=%s", (payload["password_hash"], now, user["id"]))
                db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s", (now, user["id"]))
                db.execute("UPDATE cm_launcher_sessions SET revoked_s=%s WHERE user_id=%s", (now, user["id"]))
                db.execute("UPDATE cm_site_challenges SET consumed_s=%s WHERE user_id=%s AND consumed_s=0", (now, user["id"]))
            elif purpose == "link_email":
                db.execute("UPDATE cm_site_users SET email=%s,email_norm=%s,email_verified=1,updated_s=%s WHERE id=%s", (challenge["email"], challenge["email"], now, user["id"]))
    with database.transaction() as db:
        user = dict(db.execute("SELECT * FROM cm_site_users WHERE id=%s", (user["id"],)).fetchone())
    database.audit(user, "email." + purpose, user["id"])
    if purpose == "reset":
        from .security import COOKIE
        response.delete_cookie(COOKIE,path="/",secure=settings.secure_cookies,httponly=True,samesite="lax")
        return {"ok":True,"requiresLogin":True,"message":"Пароль изменён. Войдите с новым паролем."}
    if purpose == "login" and user.get("totp_secret"):
        # An email challenge must not bypass configured MFA. Require the normal password + MFA login.
        return {"ok":True,"requiresLogin":True,"message":"Почта подтверждена. Войдите с паролем и кодом двухфакторной защиты."}
    from . import promo as _promo
    _promo.try_claim_teapot_from_cookie(database, settings, request, response, user)
    result = issue_session(request, response, user)
    from .domain import review_user
    if game_reservation is not None:
        response.headers["Cache-Control"]="no-store, private"
        result["gameReservation"]=game_reservation
    if purpose == "register":
        result["welcomeBonus"] = SIGNUP_BONUS
        result["downloadActivationReady"] = True
    return {**result, "user": review_user(user)}



def _parse_sender(raw: str) -> tuple[str, str]:
    from email.utils import parseaddr
    name, addr = parseaddr(str(raw or "").strip())
    return (addr or "noreply@copimine.ru", name or "CopiMine")


def _send_via_mailopost_api(token: str, sender_raw: str, recipient: str, subject: str, text_body: str, html_body: str = "", msg_id: str = "") -> dict:
    import json as _json
    import urllib.request as _ureq
    import urllib.error as _uerr
    from_email, from_name = _parse_sender(sender_raw)
    payload = {
        "from_email": from_email,
        "from_name": from_name,
        "to": recipient,
        "subject": subject,
        "text": text_body or "",
        "payment": "subscriber",
    }
    if html_body:
        payload["html"] = html_body
    if msg_id:
        payload["smtp_headers"] = {"X-CopiMine-Message-ID": msg_id}
    raw_body = _json.dumps(payload, ensure_ascii=False).encode("utf-8")
    last_err = None
    for url in ("https://api.mailopost.ru/v1/email/messages", "https://api-reserve.msndr.net/v1/email/messages"):
        req = _ureq.Request(
            url,
            data=raw_body,
            headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
            method="POST",
        )
        try:
            with _ureq.urlopen(req, timeout=15) as resp:
                if 200 <= resp.status < 300:
                    return {"ok": True, "url": url, "status": resp.status, "body": resp.read(512).decode("utf-8", errors="replace")}
                last_err = RuntimeError(f"MailoPostHTTP{resp.status}")
        except _uerr.HTTPError as exc:
            exc.read(512)
            # 422 Unpermitted sender etc. -> don't retry reserve unnecessarily, fail clearly
            err = RuntimeError(f"MailoPostHTTP{exc.code}")
            if 400 <= exc.code < 500 and exc.code != 429:
                raise err from exc
            last_err = err
        except (OSError, TimeoutError) as exc:
            last_err = exc
    raise last_err or RuntimeError("MailoPostUnavailable")


def pump_outbox(database, settings, limit=20):
    if not (settings.smtp_host or os.getenv("MAILOPOST_API_TOKEN", "").strip()) or not settings.mail_domain_ready:
        return {"sent": 0, "ready": False}
    sent = 0
    for _ in range(limit):
        now = int(time.time())
        with database.transaction() as db:
            lock = "" if database.sqlite else " FOR UPDATE SKIP LOCKED"
            row = db.execute("SELECT * FROM cm_site_mail_outbox WHERE sent_s=0 AND attempts<5 AND expires_s>%s AND next_attempt_s<=%s ORDER BY created_s LIMIT 1" + lock, (now, now)).fetchone()
            if not row:
                break
            message = dict(row)
            db.execute("UPDATE cm_site_mail_outbox SET attempts=attempts+1,next_attempt_s=%s WHERE id=%s", (now + 120, message["id"]))
        try:
            import os as _os
            _mp_token = _os.getenv("MAILOPOST_API_TOKEN", "").strip()
            if _mp_token:
                _send_via_mailopost_api(
                    _mp_token,
                    settings.smtp_from,
                    message["recipient"],
                    message["subject"],
                    message["body"],
                    message.get("html") or "",
                    f"<{message['id']}@copimine.ru>",
                )
            else:
                value = EmailMessage()
                value["From"], value["To"], value["Subject"] = settings.smtp_from, message["recipient"], message["subject"]
                value["Date"], value["Message-ID"] = formatdate(localtime=False), f"<{message['id']}@copimine.ru>"
                # Транзакционное письмо, а не рассылка: эти заголовки снимают у Gmail
                # вопросы о согласии и о том, куда писать в ответ.
                value["Reply-To"] = settings.smtp_from
                value["X-Auto-Response-Suppress"] = "All"
                value.set_content(message["body"])
                if message.get("html"):
                    value.add_alternative(message["html"], subtype="html")
                with smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=10) as smtp:
                    smtp.ehlo()
                    if settings.smtp_starttls:
                        smtp.starttls(context=ssl.create_default_context()); smtp.ehlo()
                    elif settings.smtp_host not in {"127.0.0.1", "localhost", "::1"}:
                        raise RuntimeError("Remote SMTP requires STARTTLS")
                    if settings.smtp_username:
                        smtp.login(settings.smtp_username, settings.smtp_password)
                    smtp.send_message(value)
            with database.transaction() as db:
                db.execute("UPDATE cm_site_mail_outbox SET sent_s=%s,body='',html='',last_error='' WHERE id=%s", (int(time.time()), message["id"]))
            sent += 1
        except (OSError, smtplib.SMTPException, RuntimeError) as error:
            with database.transaction() as db:
                db.execute("UPDATE cm_site_mail_outbox SET last_error=%s,next_attempt_s=%s WHERE id=%s", (type(error).__name__, int(time.time()) + min(300, 15 * 2 ** message["attempts"]), message["id"]))
    return {"sent": sent, "ready": True}


if __name__ == "__main__":
    from .config import Settings
    from .db import Database
    settings = Settings.from_env()
    print(json.dumps(pump_outbox(Database(settings.database_url), settings)))
