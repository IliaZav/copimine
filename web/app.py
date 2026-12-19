"""CopiMine web application. Game state stays in the canonical Fabric services."""
from contextlib import contextmanager
from datetime import datetime,timezone
from pathlib import Path
import hmac,json,re
import psycopg
from fastapi import FastAPI,HTTPException,Request
from fastapi.responses import HTMLResponse,JSONResponse,RedirectResponse,Response
from jinja2 import Environment,FileSystemLoader,select_autoescape
from starlette.concurrency import run_in_threadpool
from starlette.datastructures import UploadFile
from starlette.staticfiles import StaticFiles
from . import account,admin,bank,bridge,web_accounts
from .core import Config,fail,ident,seconds

ROOT=Path(__file__).resolve().parents[1]
JINJA=Environment(loader=FileSystemLoader(ROOT/'templates'),autoescape=select_autoescape(('html',)))
def datefmt(value):
    try:return datetime.fromtimestamp(value/1000 if value>100_000_000_000 else value,timezone.utc).strftime('%d.%m.%Y %H:%M')
    except (TypeError,ValueError,OverflowError,OSError):return '—'
JINJA.filters['datefmt']=datefmt
JINJA.filters['ar']=lambda v:f'{v:,}'.replace(',','\u202f') if type(v) is int else '—'

def _icon_coordinates():
    try: data=json.loads((ROOT/'static'/'media'/'item-atlas.json').read_text())
    except (OSError,ValueError):return {},{}
    def valid(items):
        if not isinstance(items,dict):return {}
        return {key:(p[0],p[1]) for key,p in items.items() if re.fullmatch(r'[a-z0-9_]{1,80}',key)
                and isinstance(p,list) and len(p)==2 and type(p[0]) is int and type(p[1]) is int and 0<=p[0]<8 and 0<=p[1]<10}
    return valid(data.get('exact')),valid(data.get('base'))
_ITEM_ART,_ITEM_BASE=_icon_coordinates()
def item_icon(item):
    ident=str(item.get('id','')).lower()
    material=str(item.get('material','')).lower().removeprefix('minecraft:')
    cell=_ITEM_ART.get(ident) or _ITEM_BASE.get(material)
    return f' ix{cell[0]} iy{cell[1]}' if cell is not None else ''
JINJA.globals['item_icon']=item_icon
_ITEM_CATEGORY={'TOOL':'Инструменты','TOOLS':'Инструменты','WEAPON':'Оружие','WEAPONS':'Оружие',
    'ARMOR':'Броня','EQUIPMENT':'Снаряжение','GEAR':'Снаряжение','UTILITY':'Полезное','CONSUMABLE':'Расходники',
    'CONSUMABLES':'Расходники','ALCHEMY':'Алхимия','ARTIFACT':'Артефакты','ARTIFACTS':'Артефакты','RP':'Ролевые предметы',
    'COMBAT':'Сражения','SPECIAL':'Особые предметы','MISC':'Разное','OTHER':'Разное','TRAVEL':'Путешествия',
    'DEFENSE':'Защита','DEFENCE':'Защита','MINING':'Добыча','MOBILITY':'Передвижение'}
JINJA.filters['item_category']=lambda value:_ITEM_CATEGORY.get(str(value).upper(),'Предметы' if not value else bank.item_text(str(value),48))

TABS={'overview':'Обзор','bank':'Банк','orders':'Заказы','skin':'Скин','connect':'Привязка'}
NOTICES={'linked':'Minecraft привязан. Банк и скин доступны в кабинете.','link-sent':'Код отправлен в игровой чат. Он действует пять минут.',
         'skin-saved':'Скин записан. Игровой клиент подхватит изменение при следующей синхронизации, если она доступна.',
         'skin-reset':'Пользовательский скин удалён. После синхронизации игра вернёт обычный скин.',
         'pin':'Банковский PIN сохранён.','transfer':'Игровой банк подтвердил перевод.','purchase':'Покупка оплачена. Статус выдачи и путь к лавке есть в заказах.',
         'moderated':'Игровой сервер подтвердил действие.','maint':'Настройки обслуживания сайта сохранены.','confirmed':'Почта подтверждена.',
         'reset':'Пароль обновлён.','web-block':'Доступ к сайту обновлён. Старые сессии отозваны.'}
OP_CAP=75_000
def create_app(cfg=None):
    cfg=cfg or Config.from_env()
    app=FastAPI(title='CopiMine',docs_url=None,redoc_url=None,openapi_url=None)
    app.state.cfg=cfg
    app.mount('/static',StaticFiles(directory=ROOT/'static'),name='static')
    def render(r,template_name,title,code=200,**state):
        user=r.state.user
        return HTMLResponse(JINJA.get_template(template_name+'.html').render(title=title,request=r,config=cfg,user=user,
            csrf=user['csrf'] if user else account.csrf_anonymous(cfg,r.state.anon),tab_labels=TABS,
            operator=bool(user and account.ROLES.get(user['role'],-1)>=70),notice=NOTICES.get(r.query_params.get('done')),
            new_key=ident,**state),status_code=code)
    @contextmanager
    def degraded(default):
        try:yield
        except (HTTPException,psycopg.Error):
            default()
    def notice(path,key=''):
        return RedirectResponse(path+('?done='+key if key else ''),status_code=303)
    def require(r,signin=False):
        if not r.state.user:
            if signin:return None
            fail(401,'Войдите в аккаунт.')
        return r.state.user
    def signed(r):return require(r,signin=True)
    def cross_site(r):
        if r.headers.get('sec-fetch-site','')=='cross-site' or (r.headers.get('origin') and r.headers['origin']!=cfg.origin):
            fail(403,'Этот запрос должен быть отправлен со страницы CopiMine.')
    def fallback():
        return {'online':False,'players':None,'maxPlayers':None,'tps':None,'event':{'active':False,'phase':'','wave':None},'version':'','build':'','map':False,'skin':False,'bank':False}
    def presence():
        try:return bridge.status(cfg)
        except HTTPException:return fallback()
    @app.middleware('http')
    async def security(r,call_next):
        r.state.anon=account.anonymous(cfg,r.cookies.get(account.ANON));r.state.user=None
        if not r.url.path.startswith('/static/'):
            prior=r.cookies.get(account.COOKIE)
            if prior:
                try:r.state.user=await run_in_threadpool(account.current,cfg,prior)
                except psycopg.Error:r.state.auth_unavailable=True
        response=await call_next(r)
        if not r.url.path.startswith('/static/'):
            response.headers['Cache-Control']='no-store'
            if not r.state.user and r.cookies.get(account.ANON)!=r.state.anon:
                response.set_cookie(account.ANON,r.state.anon,max_age=86400,httponly=True,secure=not cfg.insecure,samesite='lax')
        response.headers['Content-Security-Policy']="default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' blob: data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"
        response.headers['X-Content-Type-Options']='nosniff'
        response.headers['Referrer-Policy']='same-origin'
        response.headers['Permissions-Policy']='camera=(), microphone=(), geolocation=()'
        response.headers['X-Frame-Options']='DENY'
        if not cfg.insecure:response.headers['Strict-Transport-Security']='max-age=31536000'
        return response
    @app.exception_handler(HTTPException)
    async def problem(r,e):
        if r.url.path.startswith('/api/'):return JSONResponse({'ok':False,'message':str(e.detail)},status_code=e.status_code)
        return render(r,'error','Не удалось выполнить запрос',e.status_code,error=str(e.detail))
    @app.exception_handler(psycopg.Error)
    async def database_unavailable(r,_):
        error='Хранилище сайта временно недоступно. Проверьте состояние операции перед повтором.'
        if r.url.path.startswith('/api/'):return JSONResponse({'ok':False,'message':error},503)
        return render(r,'error','Временно недоступно',503,error=error)
    @app.get('/')
    def home(r:Request):
        maintenance={'enabled':False,'message':''}
        with degraded(lambda:None):maintenance=admin.maintenance(cfg)
        return render(r,'home','Minecraft-сервер',section='home',state=presence(),maintenance=maintenance)
    @app.get('/play')
    @app.get('/map')
    @app.get('/status')
    @app.get('/rules')
    @app.get('/privacy')
    def public_page(r:Request):
        page=r.url.path[1:]; titles={'play':'Как зайти','map':'Карта мира','status':'Состояние сервера','rules':'Правила','privacy':'Обработка данных'}
        return render(r,'public',titles[page],section=page,state=presence() if page in ('play','map','status') else None)
    @app.get('/api/health')
    def health(r:Request):
        ready=True
        try:
            with cfg.db() as db:
                db.execute('SELECT id FROM cm_site_users LIMIT 0')
                db.execute('SELECT token_hash FROM cm_site_sessions LIMIT 0')
                db.execute('SELECT id FROM cm_site_mail_outbox LIMIT 0')
        except psycopg.Error:ready=False
        return JSONResponse({'ok':ready,'status':'ok' if ready else 'unavailable','storage':'postgresql','production':not cfg.insecure,'edition':'black','version':'9.0.1'},200 if ready else 503)
    @app.get('/api/status')
    def api_status(r:Request):return presence()
    @app.get('/shop')
    @app.get('/shop/{item}')
    def shop(r:Request,item:str=''):
        assortment=[]; issue=''; product=None; pin={}
        try:assortment=bank.catalog(cfg)
        except HTTPException as e:issue=str(e.detail)
        except psycopg.Error:issue='Каталог временно недоступен.'
        q=r.query_params.get('q','').strip()[:60]; category=r.query_params.get('category','')[:50]
        categories=sorted({x['category'] for x in assortment if x['category']})
        if item:
            if not re.fullmatch(r'[a-z0-9_.-]{1,96}',item):fail(404,'Предмет не найден.')
            product=next((x for x in assortment if x['id']==item),None)
            if not product and not issue:fail(404,'Этого предмета сейчас нет в каталоге.')
            if signed(r) and bridge.game_id(r.state.user['minecraft_uuid']):
                try:pin=bank.pin_state(cfg,r.state.user)
                except HTTPException as e:issue=str(e.detail)
        assortment=[i for i in assortment if (not category or i['category']==category) and (not q or q.casefold() in (i['name']+' '+i['description']).casefold())]
        return render(r,'shop',product['name'] if product else 'Лавка',section='shop',items=assortment,product=product,issue=issue,
                      categories=categories,category=category,q=q,pin=pin)
    @app.get('/login')
    @app.get('/register')
    @app.get('/recover')
    def credentials(r:Request):
        page=r.url.path[1:]; title={'login':'Вход','register':'Регистрация','recover':'Восстановление пароля'}[page]
        return render(r,'auth',title,page=page)
    @app.get('/confirm/{challenge_id}')
    def confirm_page(r:Request,challenge_id:str):
        with cfg.db() as db:row=db.execute('SELECT id,purpose,created_s FROM cm_site_challenges WHERE id=%s AND consumed_s=0 AND created_s>%s',
            (challenge_id,seconds()-3600)).fetchone()
        if not row:fail(404,'Запрос больше не активен.')
        return render(r,'auth','Проверьте почту',page='confirm',challenge=row)
    @app.get('/account')
    @app.get('/account/{tab}')
    def account_page(r:Request,tab:str='overview'):
        u=signed(r)
        if not u:return notice('/login')
        if tab not in TABS:fail(404,'Раздел не найден.')
        issue=''; wallet=None; pin={}; skin=None
        linked=bool(bridge.game_id(u['minecraft_uuid']) and u['email_verified'])
        if linked:
            try:
                if tab in ('bank','orders','overview'):wallet=bank.wallet(cfg,u)
                if tab=='bank':pin=bank.pin_state(cfg,u)
                if tab=='skin':skin=bridge.get_skin(cfg,u)
            except HTTPException as e:issue=str(e.detail)
        return render(r,'account',TABS[tab],section='account',tab=tab,wallet=wallet,linked=linked,issue=issue,skin=skin,pin=pin,
                      state=presence() if tab=='skin' else None)
    @app.get('/account/skin/image')
    def skin_image(r:Request):
        u=require(r); row=bridge.get_skin(cfg,u)
        if not row:fail(404,'Пользовательский скин не установлен.')
        return Response(bridge.skin_front(row['data'],row['slim']),media_type='image/png')
    @app.get('/api/admin/live')
    def live(r:Request):cross_site(r);admin.guard(r.state.user);return admin.live(cfg)
    @app.get('/admin')
    @app.get('/admin/player/{uid}')
    def operator(r:Request,uid:str=''):
        u=admin.guard(r.state.user); view=r.query_params.get('view','live');target=None;slots={};available=[]
        if uid:target,slots,available=admin.inventory(cfg,u,uid);view='player'
        if view not in ('live','audit','settings','player','accounts'):fail(404,'Раздел управления не найден.')
        query=r.query_params.get('q','').strip()[:33] if view=='accounts' else ''
        scoped=web_accounts.search(cfg,u,query) if view=='accounts' else []
        return render(r,'admin','Управление',section='admin',view=view,state=admin.live(cfg) if view=='live' else None,entry=target,slots=slots,actions=available,
                      web_rows=scoped,query=query,
                      audit_rows=admin.journal(cfg) if view=='audit' else [],
                      maintenance=admin.maintenance(cfg) if view=='settings' else None,labels=admin.ACTIONS,
                      fresh=bool(u['totp_secret'] and 0<=seconds()-u['reauth_s']<=600))
    @app.post('/action/{operation}')
    async def form_action(r:Request,operation:str):
        cross_site(r)
        if r.headers.get('origin')!=cfg.origin:fail(403,'Откройте форму на сайте CopiMine.')
        try:length=int(r.headers.get('content-length',''))
        except ValueError:fail(411,'Отправьте форму целиком.')
        if not 0<length<=OP_CAP:fail(413,'Форма слишком большая.')
        if getattr(r.state,'auth_unavailable',False):fail(503,'Хранилище аккаунтов временно недоступно.')
        if r.headers.get('content-type','').split(';',1)[0].strip().lower() not in ('application/x-www-form-urlencoded','multipart/form-data'):
            fail(415,'Тип формы не поддерживается.')
        async with r.form(max_files=1,max_fields=16,max_part_size=8192) as form:
            if len(form.multi_items())>16 or len(form)!=len(form.multi_items()):fail(400,'Недопустимые поля формы.')
            u=r.state.user
            def field(k):return form.get(k) if isinstance(form.get(k),str) else ''
            expected=u['csrf'] if u else account.csrf_anonymous(cfg,r.state.anon)
            if not hmac.compare_digest(field('csrf').encode(),expected.encode()):fail(403,'Форма устарела. Обновите страницу.')
            picture=form.get('texture'); data=await picture.read(65537) if isinstance(picture,UploadFile) and picture.filename else None
            def handle():
                if operation=='login':
                    res=notice('/account')
                    account.login(cfg,r,res,field('login'),field('password'),field('totp').strip(),field('remember')=='1')
                    return res
                if operation in ('register','reset','resend','recover'):
                    purpose=field('purpose') if operation=='resend' else ('register' if operation=='register' else 'reset')
                    cid=account.challenge(cfg,purpose,field('email'),field('name').strip(),field('password'),field('consent')=='1',
                        r.client.host if r.client else '',field('challenge') if operation=='resend' else '')
                    return notice('/confirm/'+cid)
                if operation=='confirm':
                    res=notice('/account')
                    account.confirm(cfg,r,res,field('challenge'),field('code').strip(),field('totp').strip())
                    return res
                u2=require(r)
                if operation=='logout':
                    with cfg.db() as db:db.execute('UPDATE cm_site_sessions SET revoked_s=%s WHERE token_hash=%s',(seconds(),u2['token_hash']))
                    res=notice('/');res.delete_cookie(account.COOKIE,secure=not cfg.insecure,httponly=True,samesite='lax');return res
                if operation=='link':
                    bridge.start_link(cfg,u2,field('player').strip());return notice('/account/connect','link-sent')
                if operation=='link-confirm':
                    if bridge.game_id(u2['minecraft_uuid']):fail(403,'Этот код уже использован.')
                    bridge.confirm_link(cfg,u2,field('code'));return notice('/account/connect','linked')
                if operation in ('skin','skin-reset'):
                    if not bridge.game_id(u2['minecraft_uuid']):fail(409,'Сначала привяжите Minecraft.')
                    image=data;preset=field('preset'); slim=field('slim')=='1'
                    if operation=='skin' and image is None:
                        if preset not in ('steve','alex'):fail(400,'Выберите PNG или один из двух скинов.')
                        file=ROOT/'static'/'media'/(preset+'.png')
                        if not file.is_file():fail(503,'Стандартный скин не установлен на сайте.')
                        image=file.read_bytes();slim=preset=='alex'
                    bridge.set_skin(cfg,u2,image if operation=='skin' else None,slim)
                    return notice('/account/skin','skin-saved' if operation=='skin' else 'skin-reset')
                if operation=='pin':
                    bank.set_pin(cfg,u2,field('new_pin'),field('old_pin'));return notice('/account/bank','pin')
                if operation in ('transfer','purchase'):
                    source='amount' if operation=='transfer' else 'expected_price'
                    n=field(source); key=field('key')
                    if not re.fullmatch(r'[0-9]{1,19}',n) or not re.fullmatch(r'[a-f0-9]{32}',key):fail(400,'Проверьте целую сумму и обновите форму при необходимости.')
                    if operation=='transfer':
                        bank.transfer(cfg,u2,field('recipient').strip(),int(n),field('pin'),key);return notice('/account/bank','transfer')
                    if not cfg.ar_pickup_label:fail(503,'Покупка пока недоступна: точка выдачи в игре не подтверждена. Списание не выполнялось.')
                    if admin.maintenance(cfg)['enabled']:fail(503,'Покупки временно приостановлены. Выдача оплаченных предметов не меняется.')
                    bank.purchase(cfg,u2,field('item_id'),int(n),field('pin'),key);return notice('/account/orders','purchase')
                if operation=='admin':
                    admin.action(cfg,u2,field('kind'),field('uuid'),field('reason').strip(),field('confirmation').strip(),field('key'))
                    return notice('/admin','moderated')
                if operation=='web-account':
                    requested=field('enabled')
                    if requested not in ('0','1'):fail(400,'Недопустимый статус доступа.')
                    web_accounts.change_block(cfg,u2,field('id'),requested=='1',field('reason').strip(),field('key'))
                    return RedirectResponse('/admin?view=accounts&done=web-block',status_code=303)
                if operation=='maintenance':
                    admin.change_maintenance(cfg,u2,field('enabled')=='1',field('message').strip(),field('reason').strip())
                    return RedirectResponse('/admin?view=settings&done=maint',status_code=303)
                fail(404,'Форма не найдена.')
            return await run_in_threadpool(handle)
    return app
