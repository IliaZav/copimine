"""Authenticated Black operator adapter for opaque network quota policies."""
import re
from psycopg import Error as DatabaseError
from . import admin, quota
from .core import fail, seconds

def _fresh_operator(db,user):
    now=seconds()
    row=db.execute("""SELECT u.id FROM cm_site_users AS u JOIN cm_site_sessions AS s
       ON u.id=s.user_id WHERE u.id=%s AND s.token_hash=%s AND u.enabled=1 AND
       u.role IN ('owner','admin') AND u.totp_secret<>'' AND u.blocked_until_s<=%s AND
       s.revoked_s=0 AND s.expires_s>%s AND s.reauth_s BETWEEN %s AND %s
       FOR SHARE OF u,s""",(user['id'],user['token_hash'],now,now,now-600,now)).fetchone()
    if not row: fail(403,'Для этого действия заново войдите с кодом второго фактора.')

def display(cfg,user,reference=""):
    if not (user['totp_secret'] and 0<=seconds()-user['reauth_s']<=600):
        return {'mode':'locked','rows':[],'audit':[]}
    try:policy=quota.Policy.from_environ()
    except quota.QuotaUnavailable:return {'mode':'unbound','rows':[],'audit':[]}
    if not policy.source_verified or not policy.key or policy.mode=='disabled':
        return {'mode':'unbound','rows':[],'audit':[]}
    try:
        with cfg.db() as db:
            _fresh_operator(db,user)
            if reference:
                if not isinstance(reference,str) or not re.fullmatch(r'[0-9a-f]{16}',reference):fail(400,'Код из сообщения о лимите должен содержать 16 символов.')
                rows=db.execute("""SELECT b.bucket,b.base_override,b.revision,b.last_seen_s,
                    (SELECT count(*) FROM cm_net_quota_claims AS c WHERE c.bucket=b.bucket) AS occupied,
                    least(100,coalesce(b.base_override,3)+(SELECT count(*) FROM cm_net_quota_entitlements AS e WHERE e.bucket=b.bucket)) AS capacity
                    FROM cm_net_quota_buckets AS b JOIN cm_net_quota_audit AS a ON a.bucket=b.bucket
                    WHERE a.action='quota.denied' AND (a.details->>'reference')=%s LIMIT 1""",(reference,)).fetchall()
                return {'mode':policy.mode,'rows':rows,'audit':[],'reference':reference}
            return {'mode':policy.mode,'rows':quota.visible_buckets(db), 'audit':db.execute("""SELECT created_s,action,actor_id,bucket,details FROM cm_net_quota_audit
                ORDER BY created_s DESC,id DESC LIMIT 20""").fetchall()}
    except DatabaseError:return {'mode':'unbound','rows':[],'audit':[]}

def change(cfg,user,bucket,desired,revision,ticket,confirmed):
    admin.guard(user,mutable=True)
    try:policy=quota.Policy.from_environ()
    except quota.QuotaUnavailable:fail(503,'Учёт сетей ещё не подключён.')
    if not policy.source_verified or not policy.key or policy.mode=='disabled':fail(503,'Учёт сетей ещё не подключён.')
    if confirmed!='1' or not re.fullmatch(r'\d{1,15}',revision) or not re.fullmatch(r'[0-9]{0,3}',desired):
        fail(400,'Проверьте значение и подтвердите изменение только для новых регистраций.')
    try:
        with cfg.db() as db:
            _fresh_operator(db,user)
            return quota.set_override(db,actor_id=user['id'],bucket=bucket,desired=int(desired) if desired else None,
                                      expected_revision=int(revision),ticket=ticket,now=seconds())
    except quota.RevisionConflict:fail(409,'Лимит уже изменился. Обновите страницу.')
    except ValueError:fail(400,'Проверьте лимит, идентификатор сети и номер заявки.')
