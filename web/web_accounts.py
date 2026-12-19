"""Manage access to the site without touching game bans, profiles or balances."""
import json
import re

from .account import ROLES
from .admin import guard
from .core import audit, digest, fail, seconds

_BLOCK_REASON = 'black.website.manual'
_OPERATION = 'site-account-access'
_SITE_ID = re.compile(r'[a-f0-9]{32}\Z')
_TOKEN_ID = re.compile(r'[a-f0-9]{64}\Z')
_SEARCH = re.compile(r'[A-Za-z0-9_]{0,32}\Z')


def _higher(actor, target):
    return (actor['id'] != target['id'] and
            ROLES.get(actor['role'], -1) > ROLES.get(target['role'], 100))


def search(cfg, user, q=''):
    actor = guard(user)
    q = q.strip().lower() if isinstance(q, str) else None
    if q is None or not _SEARCH.fullmatch(q):
        fail(400, 'Ищите по логину сайта или нику Minecraft, до 32 знаков.')
    with cfg.db() as db:
        records = db.execute('''SELECT id,name,minecraft_name,role,enabled,blocked_until_s,blocked_reason
            FROM cm_site_users WHERE (%s='' OR position(%s in name_norm)>0 OR position(%s in lower(minecraft_name))>0)
            ORDER BY CASE WHEN name_norm=%s THEN 0 WHEN lower(minecraft_name)=%s THEN 1 ELSE 2 END,name_norm,id
            LIMIT 60''',(q,q,q,q,q)).fetchall()
    now = seconds()
    answer = []
    for row in records:
        access = (row['enabled'] == 1 and not row['blocked_until_s'] > now and row['blocked_reason'] != 'account.deleted')
        can_edit = _higher(actor,row) and row['blocked_reason'] != 'account.deleted'
        answer.append({'id':row['id'],'name':row['name'],'minecraft_name':row['minecraft_name'],'role':row['role'],
                       'enabled':access,'blocked_until_s':row['blocked_until_s'],
                       'can_disable':can_edit and access, 'can_enable':can_edit and row['enabled']==0 and row['blocked_reason']==_BLOCK_REASON})
    return answer


def change_block(cfg, user, target_id, enabled, reason, key):
    actor = guard(user,mutable=True)
    tok = actor.get('token_hash')
    if not isinstance(tok,str) or not _TOKEN_ID.fullmatch(tok):
        fail(403,'Войдите заново перед изменением доступа.')
    if (type(enabled) is not bool or not isinstance(target_id,str) or not _SITE_ID.fullmatch(target_id)
        or not isinstance(key,str) or not _SITE_ID.fullmatch(key)):
        fail(400,'Недопустимый запрос изменения веб-доступа.')
    if not isinstance(reason,str):fail(400,'Укажите причину от 4 до 160 символов.')
    reason = reason.strip()
    if not 4<=len(reason)<=160 or any(ord(c)<32 or 127<=ord(c)<160 for c in reason):
        fail(400,'Укажите причину от 4 до 160 символов.')
    if target_id == actor['id']:fail(403,'Нельзя изменить собственный доступ.')
    signature = digest(json.dumps([target_id,enabled,reason],ensure_ascii=False,separators=(',',':')))
    now = seconds()
    with cfg.db() as db:
        fresh = db.execute('''SELECT u.id,u.name,u.role,u.enabled,u.blocked_until_s,u.totp_secret,s.reauth_s
            FROM cm_site_users u JOIN cm_site_sessions s ON s.user_id=u.id
            WHERE u.id=%s AND s.token_hash=%s AND s.revoked_s=0 AND s.expires_s>%s FOR SHARE OF u,s''',
            (actor['id'],tok,now)).fetchone()
        if not fresh or fresh['enabled']!=1 or fresh['blocked_until_s']>now:
            fail(403,'Сессия администратора больше не действует.')
        guard(fresh,mutable=True)
        old = db.execute('''SELECT operation,fingerprint,status,result FROM cm_site_receipts
            WHERE actor_id=%s AND key=%s''',(fresh['id'],key)).fetchone()
        if old:
            return _repeat(old,signature)
        # Reject lower operators up-front; mutually protected accounts must never form a lock cycle.
        pre = db.execute('SELECT id,role FROM cm_site_users WHERE id=%s',(target_id,)).fetchone()
        if not pre:fail(404,'Учётная запись не найдена.')
        if not _higher(fresh,pre):fail(403,'Эта учётная запись защищена.')
        row = db.execute('''SELECT id,name,role,enabled,blocked_until_s,blocked_reason FROM cm_site_users
            WHERE id=%s FOR UPDATE''',(target_id,)).fetchone()
        if not row:fail(404,'Учётная запись не найдена.')
        if not _higher(fresh,row) or row['blocked_reason']=='account.deleted':fail(403,'Эта учётная запись защищена.')
        payload={'name':row['name'],'enabled':enabled,'scope':'website','changed':True}
        claim = db.execute('''INSERT INTO cm_site_receipts(actor_id,key,operation,fingerprint,status,result,created_s)
            VALUES(%s,%s,%s,%s,'COMMITTED',%s,%s) ON CONFLICT DO NOTHING RETURNING actor_id''',
            (fresh['id'],key,_OPERATION,signature,json.dumps(payload,ensure_ascii=False),now)).fetchone()
        if not claim:
            old = db.execute('''SELECT operation,fingerprint,status,result FROM cm_site_receipts
                WHERE actor_id=%s AND key=%s''',(fresh['id'],key)).fetchone()
            return _repeat(old,signature)
        if enabled and (row['enabled']!=0 or row['blocked_reason']!=_BLOCK_REASON):
            fail(409,'Можно снять только блокировку, установленную в этой админке.')
        if not enabled and (row['enabled']!=1 or row['blocked_until_s']>now):
            fail(409,'Учётная запись уже заблокирована. Текущая блокировка не заменена.')
        db.execute('''UPDATE cm_site_users SET enabled=%s,blocked_reason=%s,blocked_until_s=0,updated_s=%s WHERE id=%s''',
                   (int(enabled),'' if enabled else _BLOCK_REASON,now,target_id))
        # Revoke while changing either way: a login racing the block must not resume after unblocking.
        db.execute('UPDATE cm_site_sessions SET revoked_s=%s WHERE user_id=%s AND revoked_s=0',(now,target_id))
        audit(db,fresh,'black.account.enable' if enabled else 'black.account.disable',target_id,reason,
              {'account':row['name'],'scope':'website','request':key})
        return payload


def _repeat(old, signature):
    if not old or old['operation']!=_OPERATION or old['fingerprint']!=signature or old['status']!='COMMITTED':
        fail(409,'Ключ уже использован для другого запроса.')
    answer=json.loads(old['result']);answer['changed']=False
    return answer
