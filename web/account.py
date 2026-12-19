"""Site auth with established CopiMine credential and email confirmation formats."""
import base64,hashlib,hmac,json,re,secrets
from cryptography.fernet import Fernet,InvalidToken
import pyotp
from psycopg.errors import UniqueViolation
from .core import audit,bounded,digest,fail,ident,seconds
COOKIE="cm_site_session"
ANON="cm_black_visitor"
NAME=re.compile(r"[A-Za-z0-9_]{3,32}\Z")
MAIL=re.compile(r"[^\s@\x00-\x1f]+@[^\s@\x00-\x1f]+\.[^\s@\x00-\x1f]+\Z")
ROLES={"owner":100,"admin":70,"moderator":40,"junior_admin":30,"helper":10,"player":0}
def mac(cfg,value):return hmac.new(cfg.secret.encode(),value.encode(),"sha256").hexdigest()
def kdf(password,salt):return hashlib.scrypt(password.encode(),salt=salt,n=32768,r=8,p=1,maxmem=64*1024*1024)
def encode(password):
    if not 10<=len(password)<=256:fail(400,"Пароль должен содержать от 10 до 256 символов.")
    salt=secrets.token_bytes(16)
    return "scrypt$"+base64.b64encode(salt).decode()+"$"+base64.b64encode(kdf(password,salt)).decode()
def password_ok(password,stored):
    if len(password)>256:return False
    try:
        method,salt,expected=stored.split("$"); salt=base64.b64decode(salt,validate=True); expected=base64.b64decode(expected,validate=True)
        return method=="scrypt" and len(salt)==16 and len(expected)==64 and hmac.compare_digest(kdf(password,salt),expected)
    except (ValueError,TypeError):return False
def verify_mfa(db,cfg,user,code):
    if not user["totp_secret"]:return True
    if re.fullmatch(r"[0-9]{6}",code):
        try:
            key=base64.urlsafe_b64encode(hmac.new(cfg.secret.encode(),b"copimine-totp-encryption","sha256").digest())
            otp=pyotp.TOTP(Fernet(key).decrypt(user["totp_secret"].encode()).decode())
            clock=seconds()//30
            for period in (clock,clock-1,clock+1):
                if otp.verify(code,for_time=period*30):
                    used=mac(cfg,"mfa-period:"+user["id"]+":"+str(period))
                    return bool(db.execute("INSERT INTO cm_site_receipts(actor_id,key,operation,fingerprint,status,created_s) VALUES(%s,%s,'mfa','period','COMMITTED',%s) ON CONFLICT DO NOTHING RETURNING actor_id",(user["id"],used,seconds())).fetchone())
        except (InvalidToken,ValueError,TypeError):pass
    if re.fullmatch(r"[a-fA-F0-9]{8}-[a-fA-F0-9]{8}",code):
        return bool(db.execute("UPDATE cm_site_backup_codes SET consumed_s=%s WHERE user_id=%s AND code_hash=%s AND consumed_s=0 RETURNING id",(seconds(),user["id"],mac(cfg,user["id"]+":backup:"+code.lower()))).fetchone())
    return False
def current(cfg,token):
    if not isinstance(token,str) or not re.fullmatch(r"[A-Za-z0-9_-]{32,100}",token):return None
    with cfg.db() as db:
        return db.execute("""SELECT u.*,s.csrf,s.token_hash,s.reauth_s FROM cm_site_users u JOIN cm_site_sessions s ON s.user_id=u.id
            WHERE s.token_hash=%s AND s.revoked_s=0 AND s.expires_s>%s
            AND (u.enabled=1 OR (u.blocked_until_s>0 AND u.blocked_until_s<=%s AND u.blocked_reason<>'account.deleted'))
            AND (u.blocked_until_s=0 OR u.blocked_until_s<=%s)""",(digest(token),seconds(),seconds(),seconds())).fetchone()
def anonymous(cfg,value):
    prefix,sep,tag=(value or "").partition(".");stamp,mark,salt=prefix.partition(":")
    if sep and mark and stamp.isascii() and stamp.isdecimal() and len(stamp)<=12 and 0<=seconds()-int(stamp)<86400 and re.fullmatch(r"[a-f0-9]{32}",salt) and hmac.compare_digest(tag,mac(cfg,"anon:"+prefix)):return value
    prefix=f"{seconds()}:{ident()}";return prefix+"."+mac(cfg,"anon:"+prefix)
def csrf_anonymous(cfg,value):return mac(cfg,"form:"+value)
def issue(db,user,request,response,remember=False,reauth=False):
    cfg=request.app.state.cfg; now=seconds();token,csrf=secrets.token_urlsafe(32),secrets.token_urlsafe(32);ttl=30*86400 if remember else 43200
    prior=request.state.user
    if prior:db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE token_hash=%s",(now,prior["token_hash"]))
    db.execute("INSERT INTO cm_site_sessions(token_hash,user_id,csrf,created_s,expires_s,reauth_s,ip,user_agent) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",
        (digest(token),user["id"],csrf,now,now+ttl,now if reauth else 0,request.client.host if request.client else "",request.headers.get("user-agent","")[:250]))
    db.execute("UPDATE cm_site_users SET last_login_s=%s WHERE id=%s",(now,user["id"]))
    response.set_cookie(COOKIE,token,max_age=ttl if remember else None,httponly=True,secure=not cfg.insecure,samesite="lax")
def login(cfg,request,response,login,password,code,remember=False):
    norm=login.strip().lower()[:254]
    bounded(cfg,"black:li:addr:"+request.client.host,24,600);bounded(cfg,"black:li:acct:"+mac(cfg,"login:"+norm),8,600)
    with cfg.db() as db:
        user=db.execute("SELECT * FROM cm_site_users WHERE name_norm=%s OR email_norm=%s LIMIT 1",(norm,norm)).fetchone()
        dummy="scrypt$"+base64.b64encode(bytes(16)).decode()+"$"+base64.b64encode(bytes(64)).decode()
        if not password_ok(password,user["password_hash"] if user else dummy) or not user:fail(401,"Логин или пароль не подошёл.")
        now=seconds()
        if not user["enabled"] and 0<user["blocked_until_s"]<=now and user["blocked_reason"]!="account.deleted":
            db.execute("UPDATE cm_site_users SET enabled=1,blocked_until_s=0,blocked_reason='' WHERE id=%s",(user["id"],));user["enabled"],user["blocked_until_s"]=1,0
        if not user["enabled"] or user["blocked_until_s"]>now:fail(403,"Доступ к аккаунту ограничен.")
        if not verify_mfa(db,cfg,user,code):fail(401,"Нужен действующий код приложения или резервный код.")
        issue(db,user,request,response,remember,reauth=True);audit(db,user,"session.login")

def challenge(cfg,purpose,email,name,password,consent,remote,previous=""):
    if not cfg.smtp_host:fail(503,"Почтовая служба пока не подключена.")
    if purpose not in ("register","reset"):fail(400,"Запрос не распознан.")
    if previous:
        if not re.fullmatch(r"[a-f0-9]{32}",previous):fail(400,"Ссылка устарела.")
        with cfg.db() as db:
            prior=db.execute("SELECT * FROM cm_site_challenges WHERE id=%s AND created_s>%s AND purpose=%s AND consumed_s=0",(previous,seconds()-3600,purpose)).fetchone()
        if not prior:fail(400,"Запрос больше не активен. Начните заново.")
        if prior["created_s"]>seconds()-60:fail(429,"Повторный код можно запросить через минуту.")
        email,payload=prior["email"],json.loads(prior["payload"])
    else:
        email=email.strip().lower()
        if len(email)>254 or not MAIL.fullmatch(email):fail(400,"Проверьте адрес электронной почты.")
        if purpose=="register" and (not NAME.fullmatch(name) or not consent):fail(400,"Нужны логин 3–32 латинских символа и согласие с правилами и обработкой данных.")
        payload={"name":name}
    bounded(cfg,"black:mail-ip:"+remote,18,3600);bounded(cfg,"black:mail:"+mac(cfg,email),4,600)
    if not previous:payload["password_hash"]=encode(password)
    now=seconds();token=ident();code=str(secrets.randbelow(1_000_000)).zfill(6)
    with cfg.db() as db:
        db.execute("SELECT pg_advisory_xact_lock(hashtext(%s))",("black-mail:"+email,))
        if previous:
            active=db.execute("SELECT id FROM cm_site_challenges WHERE id=%s AND email=%s AND purpose=%s AND consumed_s=0 FOR UPDATE",(previous,email,purpose)).fetchone()
            if not active:fail(409,"Новый код уже запрошен. Используйте последнее письмо.")
        user=db.execute("SELECT id,enabled,email_verified FROM cm_site_users WHERE email_norm=%s",(email,)).fetchone()
        duplicate=purpose=="register" and db.execute("SELECT id FROM cm_site_users WHERE name_norm=%s",(payload["name"].lower(),)).fetchone()
        deliver=(not user and not duplicate) if purpose=="register" else bool(user and user["enabled"] and user["email_verified"])
        db.execute("UPDATE cm_site_challenges SET consumed_s=%s WHERE email=%s AND purpose=%s AND consumed_s=0",(now,email,purpose))
        db.execute("INSERT INTO cm_site_challenges(id,purpose,email,user_id,code_hash,payload,created_s,expires_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s)",
            (token,purpose,email,user["id"] if (user and deliver) else None,mac(cfg,f"{token}:{purpose}:{code}"),json.dumps(payload),now,now+600))
        if deliver:
            label="Сброс пароля" if purpose=="reset" else "Подтверждение регистрации"
            letter=f"{label} · CopiMine\n\nКод: {code}\n\nОткройте {cfg.origin}/confirm/{token} и введите код. Срок действия: 10 минут. Если вы ничего не запрашивали, не вводите его."
            db.execute("INSERT INTO cm_site_mail_outbox(id,recipient,subject,body,created_s,expires_s) VALUES(%s,%s,%s,%s,%s,%s)",(token,email,label+" · CopiMine",letter,now,now+600))
    return token
def confirm(cfg,request,response,token,code,factor):
    if not re.fullmatch(r"[a-f0-9]{32}",token) or not re.fullmatch(r"[0-9]{6}",code):fail(400,"Нужен шестизначный код из письма.")
    bounded(cfg,"black:confirm:"+request.client.host,30,600)
    now=seconds();confirmed=False
    try:
        with cfg.db() as db:
            row=db.execute("SELECT * FROM cm_site_challenges WHERE id=%s FOR UPDATE",(token,)).fetchone()
            if row and not row["consumed_s"] and row["expires_s"]>now and row["attempts"]<5:
                db.execute("UPDATE cm_site_challenges SET attempts=attempts+1 WHERE id=%s",(token,))
                action=row["purpose"]
                if action in ("register","reset") and hmac.compare_digest(row["code_hash"],mac(cfg,f"{token}:{action}:{code}")):
                    info=json.loads(row["payload"])
                    if action=="register":
                        user=db.execute("INSERT INTO cm_site_users(id,name,name_norm,display_name,email,email_norm,password_hash,email_verified,created_s,updated_s) VALUES(%s,%s,%s,%s,%s,%s,%s,1,%s,%s) RETURNING *",(ident(),info["name"],info["name"].lower(),info["name"],row["email"],row["email"],info["password_hash"],now,now)).fetchone()
                        confirmed=True
                    elif row["user_id"]:
                        user=db.execute("SELECT * FROM cm_site_users WHERE id=%s AND email_norm=%s AND enabled=1 AND email_verified=1 AND blocked_until_s<=%s FOR UPDATE",(row["user_id"],row["email"],now)).fetchone()
                        if user and verify_mfa(db,cfg,user,factor):
                            db.execute("UPDATE cm_site_users SET password_hash=%s,updated_s=%s WHERE id=%s",(info["password_hash"],now,user["id"]))
                            db.execute("UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s AND revoked_s=0",(now,user["id"]));confirmed=True
                    if confirmed:
                        db.execute("UPDATE cm_site_challenges SET consumed_s=%s,payload='{}' WHERE id=%s",(now,token))
                        issue(db,user,request,response,reauth=False);audit(db,user,"account."+action)
    except UniqueViolation:fail(409,"Этот адрес или логин уже зарегистрирован. Войдите или восстановите доступ.")
    if not confirmed:fail(400,"Код не подошёл, истёк или необходим второй фактор. Запросите новый при необходимости.")
