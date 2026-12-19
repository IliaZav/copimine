"""Small fixed-path server-to-Fabric boundary. No Internet, redirects, RCON or user bearer."""
from urllib import error,parse,request
import io,json,math,re,secrets,warnings
from hashlib import sha256
from uuid import UUID
from PIL import Image,UnidentifiedImageError
from psycopg import sql
from .account import mac
from .core import audit,bounded,fail,ident,millis,seconds

_NICK=re.compile(r'[A-Za-z0-9_]{1,32}\Z')
_ALPHABET='23456789ABCDEFGHJKLMNPQRSTUVWXYZ'
_NATIVE={'status','link','inventory','action'}
_BANK={'health','balance','history','catalog','claims','transfer'}
_ERRORS={'player_not_authenticated':'Войдите на сервер и авторизуйтесь в игре.','player_offline':'Игрок сейчас не в игре.',
'idempotency_conflict':'Этот запрос уже использован для другой операции.','operator_protected':'Этот игровой оператор защищён.',
'link_rate':'Подождите немного, прежде чем запросить ещё один код.','player_inactive':'Персонаж пока недоступен.',
'insufficient_funds':'На счёте недостаточно АР.','account_frozen':'Счёт заморожен.','invalid_player':'Проверьте ник Minecraft.'}
class NoRedirect(request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None
_client=request.build_opener(request.ProxyHandler({}),NoRedirect())
def game_id(value):
    try:
        if not isinstance(value,str):return None
        normalized=str(UUID(value))
        return normalized if value.lower()==normalized else None
    except (ValueError,TypeError):return None
def linked(user):
    value=game_id(user.get('minecraft_uuid'))
    if user.get('email_verified')!=1 or not value:fail(403,'Подтвердите почту и привяжите Minecraft.')
    return value
def _call(tag,port,token,path,body=None,query=None):
    if not token or type(port) is not int or not 1<=port<=65535:fail(503,'Игровой сервер пока не подключён к сайту.')
    url=f'http://127.0.0.1:{port}/api/v1/{tag}/{path}'
    if query:url+='?'+parse.urlencode(query)
    data=None if body is None else json.dumps(body,ensure_ascii=False,separators=(',',':')).encode()
    req=request.Request(url,data=data,headers={'Accept':'application/json','Authorization':'Bearer '+token,'Content-Type':'application/json'})
    code=200
    try:
        try:
            with _client.open(req,timeout=2.3) as reply:code=reply.status;raw=reply.read(262145)
        except error.HTTPError as ex:
            code=ex.code
            with ex:raw=ex.read(262145)
        if len(raw)>262144:raise ValueError()
        result=json.loads(raw)
        if not isinstance(result,dict):raise ValueError()
    except (OSError,ValueError,TypeError):fail(503,'Игровой сервер не подтвердил запрос. Проверьте состояние перед повтором.')
    if code in (400,403,404,409,429) and (result.get('code') in _ERRORS or (tag=='economy' and isinstance(result.get('error'),str))):
        safe=_ERRORS.get(result.get('code')) or _ERRORS.get(result.get('error')) or 'Игровой банк отклонил запрос.'
        fail(code,safe)
    if code!=200:fail(503,'Игровой сервер пока недоступен. Запрос не подтверждён.')
    return result
def native(cfg,path,body=None):
    if path not in _NATIVE:raise ValueError('unsupported bridge route')
    result=_call('site',cfg.bridge_port,cfg.bridge_token,path,body)
    if result.get('ok') is not True or not isinstance(result.get('data'),dict):fail(503,'Игровой сервер не подтвердил запрос.')
    return result['data']
def economy(cfg,path,body=None,query=None):
    if path not in _BANK:raise ValueError('unsupported economy route')
    data=_call('economy',cfg.economy_port,cfg.economy_token,path,body,query)
    if (path in {'health','transfer'} and data.get('ok') is not True) or data.get('ok') is False:fail(503,'Игровой банк не подтвердил запрос.')
    return data
def text(value,maxlen=150):return ' '.join(value.split())[:maxlen] if isinstance(value,str) else ''
def integer(v):return v if type(v) is int and v>=0 else None
def real(v):return round(v,1) if type(v) in (float,int) and math.isfinite(v) and v>=0 else None
def status(cfg,private=False):
    data=native(cfg,'status')
    players=integer(data.get('players'));capacity=integer(data.get('maxPlayers'))
    if players is None or capacity is None or not text(data.get('version'),24):fail(503,'Неполный ответ сервера.')
    event=data.get('event') if isinstance(data.get('event'),dict) else {}
    map_state=data.get('map')
    result={'online':True,'players':players,'maxPlayers':capacity,'version':text(data.get('version'),24),'build':text(data.get('build'),30),
        'map':map_state is True or (isinstance(map_state,dict) and map_state.get('available') is True),
        'bank':data.get('bank') is True,'skin':data.get('gameSkinSync') is True,'skinIntervalSeconds':integer(data.get('skinIntervalSeconds')),
        'event':{'active':event.get('active') is True,'wave':integer(event.get('wave')),'phase':text(event.get('phase'),40)}}
    if private:
        roster=data.get('onlinePlayers',[]); worlds=data.get('worlds',[]); actions=data.get('actions',[])
        result.update(tps=real(data.get('tps')),mspt=real(data.get('mspt')),inventoryView=data.get('inventoryView') is True,
            onlinePlayers=[{'uuid':game_id(r['uuid']),'name':r['name']} for r in roster[:200] if isinstance(r,dict) and game_id(r.get('uuid')) and isinstance(r.get('name'),str) and _NICK.fullmatch(r['name'])] if isinstance(roster,list) else [],
            worlds=[{'name':text(r.get('name'),40),'loadedChunks':integer(r.get('loadedChunks'))} for r in worlds[:40] if isinstance(r,dict)] if isinstance(worlds,list) else [],
            actions=[a for a in ('heal','feed','kick') if isinstance(actions,list) and a in actions])
    return result
def start_link(cfg,user,player):
    if user.get('email_verified')!=1:fail(403,'Сначала подтвердите почту.')
    if game_id(user.get('minecraft_uuid')):fail(409,'Minecraft уже привязан.')
    if not _NICK.fullmatch(player):fail(400,'Проверьте ник Minecraft.')
    bounded(cfg,'black:link:'+user['id'],5,300)
    code=''.join(secrets.choice(_ALPHABET) for _ in range(8))
    remote=native(cfg,'link',{'player':player,'code':code})
    uid=game_id(remote.get('uuid')); name=text(remote.get('name'),32)
    if not uid or not _NICK.fullmatch(name) or name.lower()!=player.lower():fail(503,'Сервер не подтвердил игровую личность.')
    with cfg.db() as db:
        db.execute('SELECT id FROM cm_site_users WHERE id=%s FOR UPDATE',(user['id'],))
        db.execute('UPDATE cm_web_black_links SET used_s=%s WHERE site_id=%s AND used_s=0',(seconds(),user['id']))
        db.execute("""INSERT INTO cm_web_black_links(id,site_id,minecraft_uuid,minecraft_name,signature,expires_s)
            VALUES(%s,%s,%s,%s,%s,%s)""",(ident(),user['id'],uid,name,mac(cfg,'black:mc:'+user['id']+':'+code),seconds()+300))
def confirm_link(cfg,user,code):
    code=code.strip().upper()
    if not re.fullmatch(r'[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}',code):fail(400,'Введите восемь знаков из чата Minecraft.')
    bounded(cfg,'black:link-confirm:'+user['id'],12,300)
    with cfg.db() as db:
        q=lambda t,s,p=():db.execute(sql.SQL(s).format(cfg.game(t)),p)
        u=db.execute('SELECT * FROM cm_site_users WHERE id=%s FOR UPDATE',(user['id'],)).fetchone()
        if u['email_verified']!=1 or not u['enabled'] or game_id(u['minecraft_uuid']):fail(409,'Проверьте состояние привязки.')
        row=db.execute("""SELECT * FROM cm_web_black_links WHERE site_id=%s AND signature=%s AND used_s=0 AND expires_s>%s FOR UPDATE""",
            (user['id'],mac(cfg,'black:mc:'+user['id']+':'+code),seconds())).fetchone()
        if not row:fail(400,'Код просрочен или не подошёл.')
        uid,name=row['minecraft_uuid'],row['minecraft_name']; now=millis()
        for lock in ('mc-uuid:'+uid,'mc-name:'+name.lower()):
            db.execute('SELECT pg_advisory_xact_lock(hashtextextended(%s,735398))',(lock,))
        if db.execute("""SELECT id FROM cm_site_users WHERE id<>%s AND (minecraft_uuid=%s OR lower(minecraft_name)=%s)""",
            (u['id'],uid,name.lower())).fetchone():fail(409,'Эта игровая личность занята.')
        for table in ('site_accounts','minecraft_account_links','whitelist_account_links'):
            key=sql.Identifier('id' if table=='site_accounts' else 'site_account_id')
            found=db.execute(sql.SQL('SELECT 1 FROM {} WHERE {}<>%s AND (minecraft_uuid=%s OR lower(minecraft_name)=%s)').format(cfg.game(table),key),(u['id'],uid,name.lower())).fetchone()
            if found:fail(409,'Эта игровая личность занята.')
        # Site identities have the same ID in both schemas; never replace a different account by username.
        old=q('site_accounts','SELECT id FROM {} WHERE username_norm=%s',(u['name_norm'],)).fetchone()
        if old and old['id']!=u['id']:fail(409,'У этого логина уже есть отдельная игровая запись.')
        q('site_accounts',"""INSERT INTO {} (id,username,username_norm,password_hash,role,enabled,minecraft_uuid,minecraft_name,created_at,updated_at)
            VALUES(%s,%s,%s,%s,'player',1,%s,%s,%s,%s) ON CONFLICT(id) DO UPDATE SET minecraft_uuid=excluded.minecraft_uuid,
            minecraft_name=excluded.minecraft_name,updated_at=excluded.updated_at""",(u['id'],u['name'],u['name_norm'],'external-website-session',uid,name,now,now))
        q('minecraft_account_links',"""INSERT INTO {} (minecraft_uuid,minecraft_name,site_account_id,status,linked_at,updated_at)
            VALUES(%s,%s,%s,'ACTIVE',%s,%s) ON CONFLICT(minecraft_uuid) DO UPDATE SET minecraft_name=excluded.minecraft_name,
            status='ACTIVE',updated_at=excluded.updated_at""",(uid,name,u['id'],now,now))
        q('cmv4_bank_accounts',"""INSERT INTO {} (account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at)
            VALUES(%s,%s,%s,'PLAYER','AR',0,'ACTIVE',0,%s,%s) ON CONFLICT(account_id) DO NOTHING""",('ar:'+uid,uid,name,now,now))
        db.execute('UPDATE cm_site_users SET minecraft_uuid=%s,minecraft_name=%s,updated_s=%s WHERE id=%s',(uid,name,seconds(),u['id']))
        db.execute('UPDATE cm_web_black_links SET used_s=%s WHERE id=%s',(seconds(),row['id']))
        audit(db,u,'game.link',uid,name)
def skin_png(data):
    if not isinstance(data,bytes) or not 24<=len(data)<=65536 or data[:8]!=b'\x89PNG\r\n\x1a\n':
        fail(400,'Выберите PNG до 64 КБ размером 64×64 или 64×32.')
    try:
        with warnings.catch_warnings():
            warnings.simplefilter('error',Image.DecompressionBombWarning)
            with Image.open(io.BytesIO(data),formats=['PNG']) as image:
                if image.size not in {(64,64),(64,32)} or getattr(image,'n_frames',1)!=1:raise ValueError()
                clean=Image.new('RGBA',image.size);clean.paste(image.convert('RGBA'))
                for rect in ((0,0,32,16),(0,16,56,32)):
                    region=clean.crop(rect);region.putalpha(255);clean.paste(region,rect[:2])
                output=io.BytesIO();clean.save(output,format='PNG');return output.getvalue(),image.height
    except (OSError,ValueError,UnidentifiedImageError,Image.DecompressionBombError,Image.DecompressionBombWarning):fail(400,'Повреждён PNG или у него неподходящий размер.')
def _skin_type(db,cfg):
    return db.execute('SELECT data_type FROM information_schema.columns WHERE table_schema=%s AND table_name=%s AND column_name=%s',(cfg.game_schema,'cm_site_skins','texture')).fetchone()
def set_skin(cfg,user,data,slim):
    uid=linked(user);found=None if data is None else skin_png(data)
    bounded(cfg,'black:skin:'+user['id'],10,600)
    with cfg.db() as db:
        if found is None:
            db.execute(sql.SQL('DELETE FROM {} WHERE player_uuid=%s').format(cfg.game('cm_site_skins')),(uid,))
        else:
            clean,height=found;column=_skin_type(db,cfg);value=clean if column and column['data_type']=='bytea' else '\\x'+clean.hex()
            db.execute(sql.SQL("""INSERT INTO {}(player_uuid,texture,slim,bytes,sha256,uploaded_s,updated_s,actor_id)
                VALUES(%s,%s,%s,%s,%s,%s,%s,%s) ON CONFLICT(player_uuid) DO UPDATE SET texture=excluded.texture,
                slim=excluded.slim,bytes=excluded.bytes,sha256=excluded.sha256,updated_s=excluded.updated_s,actor_id=excluded.actor_id""").format(cfg.game('cm_site_skins')),
                (uid,value,int(bool(slim and height==64)),len(clean),sha256(clean).hexdigest(),seconds(),seconds(),user['id']))
        audit(db,user,'skin.reset' if data is None else 'skin.save',uid)
def get_skin(cfg,user):
    uid=linked(user)
    with cfg.db() as db:
        row=db.execute(sql.SQL('SELECT texture,slim,updated_s FROM {} WHERE player_uuid=%s').format(cfg.game('cm_site_skins')),(uid,)).fetchone()
    if not row:return None
    source=row['texture']
    try:source=bytes.fromhex(source[2:]) if isinstance(source,str) and source.startswith('\\x') else bytes(source)
    except (TypeError,ValueError):fail(503,'Не удалось прочитать сохранённый скин.')
    raw,_=skin_png(source);return {'data':raw,'slim':bool(row['slim']),'updated':row['updated_s']}

def skin_front(data,slim):
    """Render the canonical UV face, torso, arms and legs, including outer layers."""
    with Image.open(io.BytesIO(data),formats=['PNG']) as texture:
        canvas=Image.new('RGBA',(16,32))
        classic=texture.height==32
        arm=3 if slim and not classic else 4
        def put(x,y,w,h,dx,dy,mirror=False):
            part=texture.crop((x,y,x+w,y+h))
            if mirror:part=part.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            canvas.alpha_composite(part,(dx,dy))
        put(8,8,8,8,4,0);put(40,8,8,8,4,0)
        put(20,20,8,12,4,8);put(44,20,arm,12,4-arm,8);put(4,20,4,12,4,20)
        if classic:
            put(44,20,4,12,12,8,True);put(4,20,4,12,8,20,True)
        else:
            put(36,52,arm,12,12,8);put(20,52,4,12,8,20)
            put(20,36,8,12,4,8);put(44,36,arm,12,4-arm,8);put(52,52,arm,12,12,8)
            put(4,36,4,12,4,20);put(4,52,4,12,8,20)
        out=io.BytesIO()
        canvas.resize((96,192),Image.Resampling.NEAREST).save(out,'PNG')
        return out.getvalue()
