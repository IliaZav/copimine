"""Server-only first-login password setup. The accepted launcher ticket proves the exact site principal.
No raw login/temporary password or new plaintext password crosses this endpoint.
"""
from __future__ import annotations
import hashlib,hmac,json,os,re,secrets,time,uuid
from fastapi import APIRouter,Request
router=APIRouter()
from .security import fail
from . import native

HASH=re.compile(r"\$SHA\$[0-9a-f]{16}\$[0-9a-f]{64}\Z")
HEX=re.compile(r"[0-9a-f]{64}\Z")

def enabled():return os.getenv('COPIMINE_GAME_SETUP_ENABLED')=='1'

def schema(db):
    db.execute("""CREATE TABLE IF NOT EXISTS cm_site_game_setup_tickets(ticket_hash TEXT PRIMARY KEY,user_id TEXT NOT NULL,session_id TEXT NOT NULL,mc_name TEXT NOT NULL,expires_s BIGINT NOT NULL)""")
    db.execute("""CREATE TABLE IF NOT EXISTS cm_site_game_setup_intents(user_id TEXT PRIMARY KEY,ticket_hash TEXT NOT NULL,challenge_hash TEXT NOT NULL,salt TEXT NOT NULL,mc_name TEXT NOT NULL,mc_uuid TEXT NOT NULL,old_hash TEXT NOT NULL,new_hash TEXT NOT NULL DEFAULT '',status TEXT NOT NULL CHECK(status IN ('OPEN','PREPARED','DONE')),expires_s BIGINT NOT NULL,updated_s BIGINT NOT NULL)""")

def issue(database,user,session,name,ticket,issued):
    if not enabled():return
    from .game_identity import reservation_schema
    with database.transaction() as db:
        reservation_schema(db);schema(db)
        row=db.execute("SELECT mc_name FROM cm_site_game_reservations WHERE user_id=%s AND status='PENDING' AND ready=1 AND (expires_s>%s OR EXISTS(SELECT 1 FROM cm_site_game_setup_intents i WHERE i.user_id=cm_site_game_reservations.user_id AND i.status='PREPARED')) FOR UPDATE",(user['id'],issued)).fetchone()
        if not row or row['mc_name']!=name:fail(409,'identity_changed','Игровой профиль изменился. Обновите лаунчер.')
        db.execute("DELETE FROM cm_site_game_setup_tickets WHERE expires_s<%s",(issued-3600,))
        db.execute("INSERT INTO cm_site_game_setup_tickets(ticket_hash,user_id,session_id,mc_name,expires_s) VALUES(%s,%s,%s,%s,%s)",(hashlib.sha256(ticket.encode('ascii')).hexdigest(),user['id'],session['id'],name,issued+300))

def authorize(request):
    configured=os.getenv('COPIMINE_SITE_BRIDGE_TOKEN','')
    provided=request.headers.get('authorization','')
    if not enabled() or not native.native_enabled() or request.client is None or request.client.host not in ('127.0.0.1','::1') or len(configured)<32 or not hmac.compare_digest(provided,'Bearer '+configured):fail(403,'native_setup_denied','Недоступно.')

def identity_lock(db,uid,name,ident):
    for value in sorted(('mc-uuid:'+ident,'mc-name:'+name.lower())):db.execute('SELECT pg_advisory_xact_lock(hashtextextended(%s,735398))',(value,))
    probes=(("SELECT id FROM cm_site_users WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s",'id'),("SELECT id FROM site_accounts WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s",'id'),("SELECT site_account_id FROM minecraft_account_links WHERE minecraft_uuid=%s OR lower(minecraft_name)=%s",'site_account_id'),("SELECT site_account_id FROM whitelist_account_links WHERE minecraft_uuid=%s",'site_account_id'))
    for sql,col in probes:
        if any(r[col] and r[col]!=uid for r in db.execute(sql,(ident,name.lower()) if sql.count('%s')==2 else (ident,)).fetchall()):fail(409,'identity_conflict','Игровой ник принадлежит другому аккаунту.')

def reserve_for_ticket(db,ticket,name,ident,now):
    row=db.execute("SELECT t.user_id,t.session_id,t.expires_s,u.name,u.name_norm,u.email_verified,u.enabled,u.minecraft_uuid,s.revoked_s,s.access_expires_s FROM cm_site_game_setup_tickets t JOIN cm_site_users u ON u.id=t.user_id JOIN cm_launcher_sessions s ON s.id=t.session_id AND s.user_id=t.user_id WHERE t.ticket_hash=%s AND t.mc_name=%s FOR UPDATE OF t,u,s",(ticket,name)).fetchone()
    if not row or row['expires_s']<=now or not row['enabled'] or not row['email_verified'] or row['revoked_s'] or row['access_expires_s']<=now:fail(403,'setup_ticket_invalid','Допуск устарел. Переподключитесь через лаунчер.')
    uid=row['user_id'];res=db.execute('SELECT * FROM cm_site_game_reservations WHERE user_id=%s FOR UPDATE',(uid,)).fetchone()
    if not res or res['mc_name']!=name or res['mc_uuid']!=ident or not res['ready']:fail(409,'identity_conflict','Игровой профиль не совпадает.')
    intent=db.execute('SELECT * FROM cm_site_game_setup_intents WHERE user_id=%s FOR UPDATE',(uid,)).fetchone()
    if row['minecraft_uuid']:
        if row['minecraft_uuid']==ident and res['status']=='COMPLETE' and intent and intent['status']=='DONE':return row,res,intent
        fail(409,'already_linked','Игровой профиль уже привязан.')
    if res['status']!='PENDING' or (res['expires_s']<=now and not (intent and intent['status']=='PREPARED')):fail(409,'setup_expired','Временный код истёк. Получите новый в личном кабинете.')
    identity_lock(db,uid,name,ident)
    return row,res,intent

def finish(database,uid,name,ident):
    from .game_identity import _run_helper,reservation_schema
    from .game_identity import _approval_for
    now=int(time.time());now_ms=now*1000
    # PREPARED is committed before AuthMe is touched; retry after any interruption reuses the exact CAS values.
    with database.transaction() as db:
        reservation_schema(db);schema(db)
        res=db.execute('SELECT * FROM cm_site_game_reservations WHERE user_id=%s FOR UPDATE',(uid,)).fetchone();owner=db.execute('SELECT * FROM cm_site_users WHERE id=%s FOR UPDATE',(uid,)).fetchone();intent=db.execute('SELECT * FROM cm_site_game_setup_intents WHERE user_id=%s FOR UPDATE',(uid,)).fetchone()
        if not (res and owner and intent and res['mc_name']==name and res['mc_uuid']==ident and intent['mc_uuid']==ident and owner['enabled'] and owner['email_verified']):fail(409,'identity_conflict','Игровой профиль изменился.')
        if intent['status']=='DONE' and res['status']=='COMPLETE' and owner['minecraft_uuid']==ident:return {'ok':True,'complete':True}
        if intent['status']!='PREPARED' or res['status']!='PENDING' or owner['minecraft_uuid'] or res['password_hash']!=intent['old_hash']:fail(409,'identity_conflict','Игровой профиль изменился.')
        identity_lock(db,uid,name,ident)
        approval=_approval_for(uid) or {};permanent=approval.get('permanent') is True and approval.get('name')==name and approval.get('uuid')==ident
        if not permanent:
            _run_helper({'op':'complete_pending_password','mcName':name,'mcUuid':ident,'expectedHash':intent['old_hash'],'passwordHash':intent['new_hash']})
        elif intent['new_hash']!=intent['old_hash']:fail(409,'identity_conflict','Назначенный игровой пароль изменился.')
        legacy=db.execute('SELECT minecraft_uuid FROM site_accounts WHERE id=%s FOR UPDATE',(uid,)).fetchone()
        if legacy and legacy['minecraft_uuid'] and legacy['minecraft_uuid']!=ident:fail(409,'identity_conflict','Старая привязка требует помощи администратора.')
        db.execute("INSERT INTO site_accounts(id,username,username_norm,password_hash,role,enabled,minecraft_uuid,minecraft_name,created_at,updated_at,last_login_at) VALUES(%s,%s,%s,'external-website-session','player',1,%s,%s,%s,%s,0) ON CONFLICT(id) DO UPDATE SET minecraft_uuid=excluded.minecraft_uuid,minecraft_name=excluded.minecraft_name,updated_at=excluded.updated_at",(uid,owner['name'],owner['name_norm'],ident,name,now_ms,now_ms))
        db.execute("INSERT INTO minecraft_account_links(minecraft_uuid,minecraft_name,site_account_id,status,linked_at,updated_at) VALUES(%s,%s,%s,'ACTIVE',%s,%s) ON CONFLICT(minecraft_uuid) DO UPDATE SET minecraft_name=excluded.minecraft_name,status='ACTIVE',updated_at=excluded.updated_at WHERE minecraft_account_links.site_account_id=excluded.site_account_id",(ident,name,uid,now_ms,now_ms))
        db.execute("INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at) VALUES(%s,%s,%s,'PLAYER','AR',0,'ACTIVE',0,%s,%s) ON CONFLICT(account_id) DO NOTHING",('ar:'+ident,ident,name,now_ms,now_ms))
        db.execute("UPDATE cm_site_users SET minecraft_uuid=%s,minecraft_name=%s,updated_s=%s WHERE id=%s",(ident,name,now,uid))
        db.execute("UPDATE cm_site_game_reservations SET status='COMPLETE',password_hash='',previous_hash='',updated_s=%s WHERE user_id=%s",(now,uid))
        db.execute("UPDATE cm_site_game_setup_intents SET status='DONE',old_hash='',new_hash='',updated_s=%s WHERE user_id=%s",(now,uid))
        db.execute("UPDATE one_time_link_codes SET status='EXPIRED' WHERE site_account_id=%s AND status='PENDING'",(uid,))
        db.execute("INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,%s,%s,'minecraft.native_setup',%s,'','{}',%s)",(uuid.uuid4().hex,uid,owner['name'],name,now))
    return {'ok':True,'complete':True}

@router.post("/api/internal/native-game-setup/v1")
async def endpoint(request:Request):
    authorize(request)
    raw=await request.body()
    if len(raw)>4096:fail(400,'bad_setup','Некорректный запрос.')
    try:data=json.loads(raw)
    except (ValueError,TypeError):fail(400,'bad_setup','Некорректный запрос.')
    if not isinstance(data,dict):fail(400,'bad_setup','Некорректный запрос.')
    phase=data.get('phase');ticket=str(data.get('ticketHash',''));challenge=str(data.get('challenge',''));name=str(data.get('mcName',''));ident=str(data.get('mcUuid',''))
    from .game_identity import offline_mc_uuid,MC_NAME_RE,reservation_schema,_approval_for
    if phase not in ('start','complete') or not HEX.fullmatch(ticket) or not HEX.fullmatch(challenge) or not MC_NAME_RE.fullmatch(name) or ident!=offline_mc_uuid(name):fail(400,'bad_setup','Некорректный игровой профиль.')
    database=request.app.state.database
    if database.sqlite:fail(503,'setup_unavailable','Синхронизация пока недоступна.')
    now=int(time.time());challenge_hash=hashlib.sha256(challenge.encode('ascii')).hexdigest();run_finish=False
    with database.transaction() as db:
        reservation_schema(db);schema(db);owner,res,intent=reserve_for_ticket(db,ticket,name,ident,now);uid=owner['user_id']
        if intent and intent['status']=='DONE':
            if intent['ticket_hash']!=ticket or not hmac.compare_digest(intent['challenge_hash'],challenge_hash):fail(403,'setup_challenge_invalid','Допуск уже использован.')
            return {'ok':True,'complete':True}
        if intent and intent['status']=='PREPARED':
            # The same exact verified owner may resume after reconnect or crash, never a foreign account.
            if phase=='complete' and (intent['ticket_hash']!=ticket or not hmac.compare_digest(intent['challenge_hash'],challenge_hash)):fail(403,'setup_challenge_invalid','Допуск устарел.')
            if phase=='start' and intent['ticket_hash']!=ticket:
                db.execute("UPDATE cm_site_game_setup_intents SET ticket_hash=%s,challenge_hash=%s,updated_s=%s WHERE user_id=%s AND status='PREPARED'",(ticket,challenge_hash,now,uid))
            elif phase=='start' and not hmac.compare_digest(intent['challenge_hash'],challenge_hash):fail(403,'setup_challenge_invalid','Допуск уже используется.')
            run_finish=True
        elif phase=='start':
            approval=_approval_for(uid) or {};permanent=approval.get('permanent') is True and approval.get('name')==name and approval.get('uuid')==ident
            if intent and intent['ticket_hash']==ticket and hmac.compare_digest(intent['challenge_hash'],challenge_hash) and intent['expires_s']>now:return {'ok':True,'complete':False,'salt':intent['salt'],'expiresAt':intent['expires_s']}
            if intent and intent['ticket_hash']==ticket:fail(403,'setup_challenge_invalid','Допуск уже используется.')
            salt=secrets.token_hex(8);expires=min(res['expires_s'],now+300);status='PREPARED' if permanent else 'OPEN';new_hash=res['password_hash'] if permanent else ''
            db.execute("INSERT INTO cm_site_game_setup_intents(user_id,ticket_hash,challenge_hash,salt,mc_name,mc_uuid,old_hash,new_hash,status,expires_s,updated_s) VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(user_id) DO UPDATE SET ticket_hash=excluded.ticket_hash,challenge_hash=excluded.challenge_hash,salt=excluded.salt,mc_name=excluded.mc_name,mc_uuid=excluded.mc_uuid,old_hash=excluded.old_hash,new_hash=excluded.new_hash,status=excluded.status,expires_s=excluded.expires_s,updated_s=excluded.updated_s",(uid,ticket,challenge_hash,salt,name,ident,res['password_hash'],new_hash,status,expires,now))
            if permanent:run_finish=True
            else:return {'ok':True,'complete':False,'salt':salt,'expiresAt':expires}
        else:
            if not intent or intent['status']!='OPEN' or intent['ticket_hash']!=ticket or intent['expires_s']<=now or not hmac.compare_digest(intent['challenge_hash'],challenge_hash):fail(403,'setup_challenge_invalid','Допуск устарел.')
            ph=str(data.get('passwordHash',''));length=data.get('length')
            if not HASH.fullmatch(ph) or ph.split('$')[2]!=intent['salt'] or not isinstance(length,int) or isinstance(length,bool) or not 10<=length<=64 or ph==res['password_hash']:fail(400,'setup_password_invalid','Новый пароль должен быть от 10 до 64 символов.')
            assert db.execute("UPDATE cm_site_game_setup_intents SET status='PREPARED',new_hash=%s,updated_s=%s WHERE user_id=%s AND status='OPEN'",(ph,now,uid)).rowcount==1
            run_finish=True
    if run_finish:
        result=finish(database,uid,name,ident)
        # Preserve the existing one-time signup bonus pipeline; never roll back the completed identity for a later provider failure.
        try:request.app.state.game._deliver_signup_bonus({'id':uid,'name':owner['name']},{'minecraftUuid':ident,'minecraftName':name})
        except Exception as error:__import__('logging').getLogger('copimine.site').warning('Post-link bonus delivery deferred: %s',type(error).__name__)
        return result
    fail(409,'setup_unavailable','Синхронизация пока недоступна.')
