"""Optional loopback isolation of the separately retained CM shop.

This never imports old templates into Black or exposes the old login, AR checkout
or administration. Run it in the already installed legacy backend's environment.
"""
from contextlib import asynccontextmanager
import json
import os
from pathlib import Path
import sys

from fastapi import HTTPException, Request
from starlette.responses import JSONResponse

# Legacy page and the exact endpoints its existing cart needs. Everything else
# is denied here as well as by the intended strict reverse-proxy partition.
READ = frozenset({
    '/donate', '/donate.html', '/cart', '/cart.html',
    '/api/v6/state', '/api/v7/bootstrap', '/api/v6/session', '/api/v6/providers',
    '/api/v6/game/status', '/api/v7/shop/orders', '/api/v7/bank/pin',
})
PAY = frozenset({'/api/v7/shop/checkout','/api/v6/checkout'})


def _deny_checkout():
    raise HTTPException(400,{'code':'separate_currency',
        'message':'Это отдельная лавка за CM. Предметы за АР доступны в новой лавке CopiMine.'})


class CmAdapter:
    def __init__(self, backend):
        self._backend=backend

    def __getattr__(self,name):
        return getattr(self._backend,name)

    def catalog(self,*args,**kwargs):
        return [row for row in self._backend.catalog(*args,**kwargs)
                if isinstance(row,dict) and row.get('currency')=='CM']

    def checkout(self,user,items,pin,total,key,currency='AR'):
        if currency!='CM' or not isinstance(items,list) or not 1<=len(items)<=12:
            _deny_checkout()
        allowed={row.get('id') for row in self.catalog() if row.get('enabled',True) and isinstance(row.get('id'),str)}
        if any(not isinstance(item,str) or item not in allowed for item in items) or len(set(items))!=len(items):
            _deny_checkout()
        # Currency is checked before invoking the unchanged authoritative legacy operation.
        return self._backend.checkout(user,items,pin,total,key,'CM')


@asynccontextmanager
async def _no_bootstrap(_):
    # The source app is already deployed. This separate process must not run legacy
    # DDL, create an owner, claim mail items, or perform any startup migrations.
    yield


def _viewer(row):
    if not row:return None
    uid=row['minecraft_uuid'] or ''
    name=row['name']; visible=row['display_name']
    return {'id':row['id'],'name':name,'username':name,'displayName':visible,'display_name':visible,
            'role':'player','permissions':[],'enabled':True,'status':'active','gameUUID':uid,'minecraftUuid':uid,
            'minecraftName':row['minecraft_name'],'gameLinkVerified':bool(uid),'emailVerified':bool(row['email_verified']),
            'email_verified':bool(row['email_verified']),'email_hint_dismissed':True,'preferences':{},'blocked':False}


def _cm_wallet_and_orders(db,actor):
    if not actor:return None,[]
    uid=actor['minecraft_uuid']
    amount=None
    if uid:
        row=db.execute('SELECT balance FROM donation_accounts WHERE player_uuid=%s',(uid,)).fetchone()
        amount=max(0,int(row['balance'])) if row else 0
    rows=db.execute("""SELECT result FROM cm_site_receipts WHERE actor_id=%s AND operation='checkout'
            AND status='COMMITTED' ORDER BY created_s DESC LIMIT 100""",(actor['id'],)).fetchall()
    out=[]
    for row in rows:
        try:cached=json.loads(row['result'])
        except (TypeError,ValueError):continue
        entries=cached.get('orders',[]) if isinstance(cached,dict) else ()
        if not isinstance(entries,list):continue
        for order in entries:
            if not isinstance(order,dict) or order.get('currency')!='CM' or order.get('playerId')!=actor['id']:continue
            out.append({field:order.get(field) for field in ('id','playerId','itemId','qty','status','total','currency','at')})
    return amount,out


def _replace_reads(app,public_state):
    def workspace(request):
        actor=request.state.user
        # Run the old public catalogue projection without the staff/account branch.
        request.state.user=None
        try:base=public_state(request)
        finally:request.state.user=actor
        state={k:base[k] for k in ('config','game','pages','gallery','faq') if k in base}
        state['catalog']=[x for x in base.get('catalog',[]) if isinstance(x,dict) and x.get('currency')=='CM']
        # Old UI expects empty collections; none below act as a bridge to the old admin.
        state.update({k:[] for k in ('players','orders','payments','ledger','tickets','audit','sanctions',
                                    'playerSnapshots','playerActions','purchaseLimits','contactIdentities','siteSessions','eventLog')})
        if actor:
            with request.app.state.database.transaction() as db:amount,state['orders']=_cm_wallet_and_orders(db,actor)
            view=_viewer(actor);view.update(CM=amount,online=False,purchaseLimits=[])
            state['players']=[view]
        return state

    def state(request:Request):return workspace(request)

    def bootstrap(request:Request):
        view=workspace(request)
        return {'csrf':request.state.csrf,'user':_viewer(request.state.user),'workspace':view,
                'personal':{'preferences':{}},'maintenance':view.get('config',{}).get('maintenance',{'enabled':False}),'production':True}

    def session(request:Request):
        return {'csrf':request.state.csrf,'user':_viewer(request.state.user),'production':True}

    def orders(request:Request):
        if not request.state.user:raise HTTPException(401,{'code':'unauthenticated','message':'Войдите на сайте CopiMine.'})
        with request.app.state.database.transaction() as db:_,rows=_cm_wallet_and_orders(db,request.state.user)
        return {'orders':rows,'currency':'CM'}

    replacements={'/api/v6/state':state,'/api/v7/bootstrap':bootstrap,'/api/v6/session':session,'/api/v7/shop/orders':orders}
    keep=[route for route in app.router.routes if getattr(route,'path',None) not in replacements]
    app.router.routes[:]=keep
    for path,endpoint in replacements.items():app.add_api_route(path,endpoint,methods=['GET'],include_in_schema=False)
    # The legacy `/{path:path}` catch-all must never shadow the four narrowed endpoints.
    app.router.routes[:]=app.router.routes[len(keep):]+keep


def isolate_cm(app,public_state):
    if not callable(public_state):raise ValueError('CM bridge requires the scoped public projection.')
    app.state.game=CmAdapter(app.state.game)
    app.router.lifespan_context=_no_bootstrap
    _replace_reads(app,public_state)

    @app.middleware('http')
    async def exact_scope(request,call_next):
        path, method=request.url.path,request.method
        if (method in {'GET','HEAD'} and path in READ) or (method=='POST' and path in PAY):
            reply=await call_next(request)
            reply.headers['X-CopiMine-Service']='legacy-cm'
            reply.headers['Cache-Control']='no-store'
            return reply
        return JSONResponse({'error':{'code':'not_found','message':'Маршрут недоступен в отдельной лавке CM.'}},404)

    return app


def create_cm_app():
    root=Path(os.environ.get('COPIMINE_LEGACY_SITE_ROOT','/opt/copimine-site')).resolve(strict=True)
    if not (root/'backend'/'app.py').is_file():raise RuntimeError('Installed legacy CM backend not found')
    sys.path.insert(0,str(root))
    from backend.app import create_app
    from backend.domain import build_state
    return isolate_cm(create_app(),build_state)
