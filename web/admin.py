"""Authenticated operator dashboard over a strict Fabric action allow-list."""
import json,re
from fastapi import HTTPException
from .account import ROLES
from . import bridge
from .core import audit,bounded,digest,fail,seconds
ACTIONS={'heal':'Вылечить','feed':'Восполнить сытость','kick':'Отключить игрока'}
def guard(user,mutable=False,owner=False):
    if not user:fail(401,'Войдите в аккаунт.')
    if ROLES.get(user['role'],-1)<(100 if owner else 70):fail(403,'Недостаточно прав.')
    if mutable and (not user['totp_secret'] or not 0<=seconds()-user['reauth_s']<=600):fail(403,'Для этого действия войдите заново с кодом второго фактора.')
    return user
def live(cfg):
    try:return bridge.status(cfg,private=True)
    except HTTPException:return {'online':False,'players':None,'maxPlayers':None,'tps':None,'mspt':None,'version':'','build':'',
        'bank':False,'map':False,'skin':False,'event':{'active':False,'wave':None,'phase':''},'worlds':[],'actions':[],'onlinePlayers':[],'inventoryView':False}
def _trusted_target(cfg,user,uid):
    if uid==bridge.game_id(user.get('minecraft_uuid')):fail(403,'Нельзя выбрать себя.')
    with cfg.db() as db:
        role=db.execute('SELECT role FROM cm_site_users WHERE minecraft_uuid=%s ORDER BY id',(uid,)).fetchall()
    if any(ROLES.get(r['role'],100)>=ROLES.get(user['role'],0) for r in role):fail(403,'Этот оператор защищён.')
def target(cfg,user,uid,snapshot=None):
    if not bridge.game_id(uid):fail(404,'Игрок не найден.')
    _trusted_target(cfg,user,uid)
    snapshot=snapshot if snapshot is not None else live(cfg)
    match=next((x for x in snapshot['onlinePlayers'] if x['uuid']==uid),None)
    if not match:fail(409,'Игрок не подтверждён в актуальном списке онлайн.')
    return match,snapshot
def inventory(cfg,user,uid):
    p,now=target(cfg,user,uid)
    if not now['inventoryView']:fail(503,'Игровой сервер не поддерживает чтение инвентаря.')
    data=bridge.native(cfg,'inventory',{'uuid':uid,'player':p['name']})
    if data.get('uuid')!=uid or data.get('name')!=p['name'] or data.get('readOnly') is not True:fail(503,'Сервер не подтвердил владельца инвентаря.')
    out={}
    for section in ('inventory','equipment','ender'):
        rows=data.get(section)
        if not isinstance(rows,list):fail(503,'Неполный ответ по инвентарю.')
        out[section]=[{'slot':str(r['slot'])[:20],'name':bridge.text(r.get('name')) or bridge.text(r.get('itemId')),
                      'count':r['count']} for r in rows[:120] if isinstance(r,dict) and type(r.get('count')) is int
                      and 0<r['count']<=100000 and type(r.get('slot')) in (int,str)]
    with cfg.db() as db:audit(db,user,'black.game.inventory.read',uid)
    return p,out,now['actions']
def action(cfg,user,kind,uid,reason,confirmation,key):
    guard(user,mutable=True)
    if kind not in ACTIONS or not bridge.game_id(uid) or not re.fullmatch(r'[a-f0-9]{32}',key):fail(400,'Недопустимое игровое действие.')
    if not 4<=len(reason)<=160 or any(ord(c)<32 or 127<=ord(c)<160 for c in reason):fail(400,'Укажите причину от 4 до 160 символов.')
    _trusted_target(cfg,user,uid)
    signature=digest(json.dumps([kind,uid,reason,confirmation],ensure_ascii=False))
    def existing(db):
        old=db.execute('SELECT * FROM cm_site_receipts WHERE actor_id=%s AND key=%s',(user['id'],key)).fetchone()
        if not old:return False
        if old['fingerprint']!=signature or old['operation']!='moderation':fail(409,'Ключ уже относится к другому действию.')
        if old['status']=='COMMITTED':return True
        fail(409,'Нет подтверждения результата. Проверьте журнал и состояние игрока перед новой операцией.')
    with cfg.db() as db:
        if existing(db):return
    p,now=target(cfg,user,uid)
    if kind not in now['actions']:fail(409,'Сервер не поддерживает это действие.')
    if kind=='kick' and confirmation!=p['name']:fail(400,'Введите точный ник, чтобы подтвердить отключение.')
    bounded(cfg,'black:admin:'+user['id'],24,600)
    prefix='black.game.'+kind
    with cfg.db() as db:
        db.execute('SELECT pg_advisory_xact_lock(hashtext(%s))',('black:moderation:'+user['id']+':'+key,))
        if existing(db):return
        db.execute("""INSERT INTO cm_site_receipts(actor_id,key,operation,fingerprint,status,created_s)
            VALUES(%s,%s,'moderation',%s,'PENDING',%s)""",(user['id'],key,signature,seconds()))
        audit(db,user,prefix+'.requested',uid,reason,{'player':p['name'],'key':key})
    final='COMMITTED'; problem=None
    try:
        answer=bridge.native(cfg,'action',{'operation':kind,'uuid':uid,'player':p['name'],'reason':reason,'key':digest(user['id']+':'+key)})
        if answer.get('uuid')!=uid or answer.get('operation')!=kind:fail(503,'Сервер не подтвердил результат действия.')
    except HTTPException as e:
        final='REJECTED' if e.status_code in {400,403,404,409,429} else 'UNCERTAIN';problem=e
    with cfg.db() as db:
        record={'player':p['name'],'key':key,'status':final}
        db.execute('UPDATE cm_site_receipts SET status=%s,result=%s WHERE actor_id=%s AND key=%s',
            (final,json.dumps(record),user['id'],key))
        audit(db,user,prefix+'.'+final.lower(),uid,reason,record)
    if problem:raise problem
def maintenance(cfg):
    with cfg.db() as db:
        value=db.execute("SELECT value FROM cm_site_settings WHERE key='black_maintenance'").fetchone()
    if not value:return {'enabled':False,'message':''}
    raw=json.loads(value['value']);return {'enabled':raw.get('enabled') is True,'message':bridge.text(raw.get('message'),160)}
def change_maintenance(cfg,user,enabled,message,reason):
    guard(user,mutable=True,owner=True)
    if not 4<=len(reason)<=160 or len(message)>160:fail(400,'Укажите причину и сообщение до 160 знаков.')
    with cfg.db() as db:
        db.execute("""INSERT INTO cm_site_settings(key,value,updated_s,actor) VALUES('black_maintenance',%s,%s,%s)
            ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_s=excluded.updated_s,actor=excluded.actor""",
            (json.dumps({'enabled':enabled,'message':message},ensure_ascii=False),seconds(),user['id']))
        audit(db,user,'black.maintenance.enable' if enabled else 'black.maintenance.disable','website',reason)
def journal(cfg):
    with cfg.db() as db:return db.execute("""SELECT actor_name,action,target,reason,created_s
        FROM cm_site_audit WHERE action LIKE 'black.%%' OR action LIKE 'bank.%%' ORDER BY created_s DESC,id LIMIT 80""").fetchall()
