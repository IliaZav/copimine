"""Owner-scoped manual player accounts, account card contacts and outbound mail."""
from __future__ import annotations

import hashlib
import hmac
import json
import re
import secrets
import time
import uuid
from fastapi import APIRouter, Request, Response
from .security import current_user, check_hierarchy, fail, hash_password, normalize_email, public_user, throttle, valid_name
from .auth import create_user
from .domain import target_user, safe_reason

router = APIRouter(prefix="/api/v6/admin/accounts")


def _actor(request, fresh=True):
    return current_user(request, "accounts.manage", fresh=fresh)


def _confirmed(data):
    if data.get("confirmed") is not True:
        fail(400, "confirmation_required", "Подтвердите выбранное действие.")


@router.post("/manual")
async def manual(request: Request, response: Response):
    actor = _actor(request)
    database = request.app.state.database
    throttle(database, "admin-create-player:" + actor["id"], 10, 600)
    data = await request.json(); _confirmed(data)
    if not set(data) <= {"name", "email", "password", "reason", "confirmed"}:
        fail(400, "invalid_parameters", "Допустимы только данные обычного игрока.")
    reason = safe_reason(data.get("reason"))
    name = str(data.get("name", "")).strip(); email = normalize_email(data.get("email"))
    user = create_user(database,name,data.get("password", ""),email=email,role="player",email_verified=False)
    database.audit(actor, "account.manual_player_created", user["id"], reason, {"role":"player", "emailVerified":False})
    response.headers["Cache-Control"] = "no-store, private"
    return {"ok":True,"user":public_user(user),"message":"Аккаунт игрока создан. Почту игрок подтвердит в кабинете. Игровой ник привязывается только после доказательства входа в Minecraft."}


@router.patch("/{identifier}/contact")
async def contact(identifier: str, request: Request):
    actor = _actor(request); database = request.app.state.database
    target = target_user(database,identifier); check_hierarchy(actor,target)
    data = await request.json(); _confirmed(data)
    if not set(data) <= {"email","displayName","reason","confirmed"}:
        fail(400,"invalid_parameters","Разрешено изменить почту и имя профиля.")
    reason = safe_reason(data.get("reason")); name = str(data.get("displayName",target["display_name"])).strip()
    if not 2 <= len(name) <= 32 or any(ord(c)<32 for c in name):
        fail(400,"invalid_display_name","Имя профиля: 2–32 символа.")
    email = normalize_email(data.get("email")) if "email" in data else target["email"]
    changed = email != target["email"]
    now = int(time.time())
    with database.transaction() as db:
        locked = db.execute("SELECT * FROM cm_site_users WHERE id=%s FOR UPDATE",(target["id"],)).fetchone()
        if not locked: fail(404,"not_found","Аккаунт не найден.")
        check_hierarchy(actor,locked)
        if locked["email"] != target["email"]: fail(409,"account_changed","Данные аккаунта изменились. Обновите карточку.")
        if changed:
            if db.execute("SELECT id FROM cm_site_users WHERE email_norm=%s AND id<>%s",(email,target["id"])).fetchone():
                fail(409,"account_exists","Почта уже используется другим аккаунтом.")
            db.execute("UPDATE cm_site_users SET email=%s,email_norm=%s,email_verified=0,display_name=%s,updated_s=%s WHERE id=%s",(email,email,name,now,target["id"]))
            db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s",(now,target["id"]))
            db.execute("UPDATE cm_launcher_sessions SET revoked_s=%s WHERE user_id=%s",(now,target["id"]))
            db.execute("UPDATE cm_site_challenges SET consumed_s=%s WHERE user_id=%s AND consumed_s=0",(now,target["id"]))
        else:
            db.execute("UPDATE cm_site_users SET display_name=%s,updated_s=%s WHERE id=%s",(name,now,target["id"]))
    database.audit(actor,"account.contact_changed",target["id"],reason,{"emailChanged":changed,"emailVerified":False if changed else bool(target["email_verified"])})
    return {"ok":True,"user":public_user(target_user(database,target["id"]))}


def _letter(data):
    subject=str(data.get("subject", "")).strip(); body=str(data.get("body", "")).strip();reason=safe_reason(data.get("reason"))
    if not 1<=len(subject)<=160 or any(ord(c)<32 or ord(c)==127 for c in subject): fail(400,"invalid_subject","Тема письма: от 1 до 160 символов без переносов.")
    if not 1<=len(body)<=8000 or any(ord(c)<32 and c not in '\n\r\t' for c in body): fail(400,"invalid_body","Текст письма: от 1 до 8000 символов.")
    return subject, body, reason


def _recipient(database, actor, identifier):
    target=target_user(database,identifier);check_hierarchy(actor,target)
    if not target["email_verified"] or not target["email"]:fail(409,"email_unverified","У игрока нет подтверждённой почты.")
    return target,normalize_email(target["email"])


def _sign(settings,actor,identifier,recipient,subject,body,reason,nonce,expires):
    payload=json.dumps([actor,identifier,recipient,subject,body,reason,nonce,expires],ensure_ascii=False,separators=(',',':'))
    return hmac.new(settings.secret_key.encode(),payload.encode(),hashlib.sha256).hexdigest()


@router.post("/{identifier}/mail/preview")
async def mail_preview(identifier: str, request: Request):
    actor=_actor(request);database=request.app.state.database;settings=request.app.state.settings
    throttle(database,"admin-mail-preview:"+actor["id"],20,600)
    data=await request.json();subject,body,reason=_letter(data);target,recipient=_recipient(database,actor,identifier)
    nonce=uuid.uuid4().hex;expires=int(time.time())+300
    signature=_sign(settings,actor["id"],target["id"],recipient,subject,body,reason,nonce,expires)
    return {"ok":True,"message":"Письмо пока не отправлено. Проверьте адрес, тему и текст. Входящие ответы не обслуживаются.","recipient":recipient,"sender":settings.smtp_from,"subject":subject,"body":body,"confirmation":f"{nonce}.{expires}.{signature}","expiresAt":expires}


@router.post("/{identifier}/mail/send")
async def mail_send(identifier:str,request:Request):
    actor=_actor(request);database=request.app.state.database;settings=request.app.state.settings
    throttle(database,"admin-mail-send:"+actor["id"],10,600)
    data=await request.json();_confirmed(data);subject,body,reason=_letter(data);target,recipient=_recipient(database,actor,identifier)
    raw=str(data.get("confirmation", ""));m=re.fullmatch(r"([0-9a-f]{32})\.([0-9]{10})\.([0-9a-f]{64})",raw)
    if not m:fail(400,"invalid_confirmation","Сначала просмотрите письмо.")
    nonce,expiry,sig=m.groups();expires=int(expiry); now=int(time.time());expected=_sign(settings,actor["id"],target["id"],recipient,subject,body,reason,nonce,expires)
    if expires<now or expires>now+300 or not hmac.compare_digest(sig,expected):fail(409,"confirmation_expired","Письмо или адрес изменились. Повторите предпросмотр.")
    if not settings.mail_domain_ready or not (settings.smtp_host or __import__('os').getenv('MAILOPOST_API_TOKEN','').strip()):fail(503,"mail_not_configured","Почта временно недоступна.")
    msg_id="admin-mail-"+nonce
    with database.transaction() as db:
        locked=db.execute("SELECT * FROM cm_site_users WHERE id=%s FOR UPDATE",(target["id"],)).fetchone()
        if not locked or not locked["email_verified"] or locked["email"].lower()!=recipient:fail(409,"account_changed","Почта игрока изменилась.")
        check_hierarchy(actor,locked)
        made=db.execute("INSERT INTO cm_site_mail_outbox(id,recipient,subject,body,html,created_s,expires_s) VALUES(%s,%s,%s,%s,'',%s,%s) ON CONFLICT(id) DO NOTHING",(msg_id,recipient,subject,body+"\n\n— CopiMine. На это письмо нельзя ответить.",now,now+86400)).rowcount==1
        if made:
            db.execute("INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",(uuid.uuid4().hex,actor["id"],actor["name"],"account.mail_queued",target["id"],reason,json.dumps({"messageId":msg_id,"subjectLength":len(subject),"bodyLength":len(body)},ensure_ascii=False),now))
        row=db.execute("SELECT sent_s,attempts,last_error FROM cm_site_mail_outbox WHERE id=%s",(msg_id,)).fetchone()
    return {"ok":True,"id":msg_id,"status":"provider_accepted" if row["sent_s"] else "queued","attempts":row["attempts"],"message":"Письмо поставлено в очередь." if made else "Это письмо уже поставлено в очередь; повтор не отправлен."}

@router.get("/{identifier}/contact")
def contact_view(identifier: str, request: Request, response: Response):
    actor = _actor(request, fresh=False)
    target = target_user(request.app.state.database, identifier)
    check_hierarchy(actor, target)
    response.headers["Cache-Control"] = "no-store, private"
    return {"ok":True,"displayName":target["display_name"],"email":target["email"],"emailVerified":bool(target["email_verified"]),"minecraftName":target.get("minecraft_name") or ""}

@router.get("/game-password-requests")
def list_game_password_requests(request: Request, response: Response):
    actor=_actor(request,fresh=False);database=request.app.state.database
    from .game_identity import password_request_schema
    from .security import RANK
    with database.transaction() as db:
        password_request_schema(db)
        rows=db.execute("SELECT r.request_id,r.user_id,r.mc_name,r.created_s,u.role,u.enabled FROM cm_site_game_password_requests r JOIN cm_site_users u ON u.id=r.user_id AND u.minecraft_uuid=r.mc_uuid WHERE r.status='PENDING' ORDER BY r.created_s LIMIT 100").fetchall()
    response.headers["Cache-Control"]="no-store, private"
    return {"ok":True,"requests":[{"id":r["request_id"],"userId":r["user_id"],"minecraftName":r["mc_name"],"createdAt":r["created_s"]} for r in rows if r["enabled"] and r["user_id"]!=actor["id"] and RANK.get(actor["role"],0)>RANK.get(r["role"],0)]}


@router.post("/{identifier}/game-password")
async def admin_game_password(identifier: str, request: Request):
    actor = _actor(request); database=request.app.state.database
    throttle(database,"admin-game-password:"+actor["id"],10,600)
    target=target_user(database,identifier);check_hierarchy(actor,target)
    data=await request.json();_confirmed(data)
    if not set(data)<={"newGamePassword","reason","confirmed"}:fail(400,"invalid_parameters","Некорректные данные.")
    reason=safe_reason(data.get("reason"));name=str(target.get("minecraft_name") or "")
    if not name or not target.get("minecraft_uuid"):fail(409,"not_linked","Игровой профиль не подтверждён.")
    from .game_identity import _require_offline,_validate_game_password,_run_helper,authme_sha_hash,reservation_schema,password_request_schema
    _require_offline(name)
    hashed=authme_sha_hash(_validate_game_password(data.get("newGamePassword","")))
    _run_helper({"op":"set_password","mcName":name,"passwordHash":hashed})
    with database.transaction() as db:
        reservation_schema(db);password_request_schema(db)
        db.execute("UPDATE cm_site_game_password_requests SET status='COMPLETED',handled_s=%s,handled_by=%s WHERE user_id=%s AND mc_uuid=%s AND status='PENDING'",(int(time.time()),actor["id"],target["id"],target["minecraft_uuid"]))
        db.execute("UPDATE cm_site_game_reservations SET status='COMPLETE',password_hash='',previous_hash='' WHERE user_id=%s AND status='LINKED_TEMP'",(target["id"],))
        db.execute("UPDATE cm_launcher_sessions SET revoked_s=%s WHERE user_id=%s",(int(time.time()),target["id"]))
    database.audit(actor,"minecraft.admin_password_changed",target["id"],reason)
    return {"ok":True,"message":"Игровой пароль изменён. Сессии лаунчера завершены."}
