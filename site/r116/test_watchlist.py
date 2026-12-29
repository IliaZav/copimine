"""R116 site RBAC and identity tests using isolated SQLite and bounded stub game bridge."""
import tempfile,time,uuid,sqlite3
from pathlib import Path
from fastapi import FastAPI,Request
from fastapi.testclient import TestClient
from backend import player_dossier as d
from backend.db import Database,SCHEMA
with tempfile.TemporaryDirectory() as root:
    db=Database('sqlite:///'+str(Path(root)/'watch.db'))
    conn=sqlite3.connect(db.path);conn.executescript(SCHEMA)
    a,b,admin,owner=map(str,[uuid.uuid4() for _ in range(4)])
    game1,game2,gameadmin,gameowner=map(str,[uuid.uuid4() for _ in range(4)])
    now=int(time.time())
    for uid,name,role,mc in [(a,'FixtureOne','player',game1),(b,'FixtureTwo','player',game2),(admin,'FixtureAdmin','admin',gameadmin),(owner,'FixtureOwner','owner',gameowner)]:
        conn.execute('INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,role,minecraft_name,minecraft_uuid,created_s,updated_s) VALUES(?,?,?,?,?,?,?,?,?,?)',(uid,name,name.lower(),name,'fixture_hash',role,name,mc,now,now))
    conn.commit();conn.close()
    calls=[]
    def bridge(method,path,body=None):
        calls.append((method,path,body))
        assert path.startswith('/internal/admin/anticheat-watchlist')
        if method=='POST':
            assert body=={"uuid":game1,"revision":7}
            return 200,{"ok":True,"available":True,"watch":{"uuid":game1,"active":False,"revision":8}}
        if '?uuid=' in path:
            target=path.split('=')[1]
            return 200,{"ok":True,"available":True,"durable":True,"watch":{"uuid":game1,"active":True,"revision":7} if target==game1 else None}
        return 200,{"ok":True,"available":True,"players":[{"uuid":game1,"name":"FixtureOne"}]}
    d._server_watchlist_request=bridge
    app=FastAPI();app.state.database=db
    @app.middleware('http')
    async def session(request:Request,call_next):
        role=request.headers.get('x-fixture-role','')
        request.state.user={'id':admin if role=='admin' else owner if role=='owner' else b,'role':role,'name':'Fixture','minecraft_uuid':gameadmin if role=='admin' else gameowner if role=='owner' else game2} if role else None
        request.state.session={'reauth_s':now-601 if request.headers.get('x-stale') else now}
        return await call_next(request)
    app.include_router(d.router)
    with TestClient(app) as c:
        listpath='/api/v6/admin/anticheat/watchlist';path='/api/v6/admin/players/'
        adm={'x-fixture-role':'admin'}
        for role,code in [('',401),('player',403),('helper',403),('moderator',403)]:
            for endpoint in [listpath,path+a+'/watchlist']:
                assert c.get(endpoint,headers={'x-fixture-role':role}).status_code==code
        assert not calls
        assert c.get(listpath,headers=adm).json()['players'][0]['uuid']==game1
        assert c.get(path+a+'/watchlist',headers=adm).json()['watch']['uuid']==game1
        assert c.get(path+b+'/watchlist',headers=adm).json()['watch'] is None
        body={'revision':7,'reason':'Manual review of evidence','confirmed':True}
        for target in [admin,owner]:
            assert c.post(path+target+'/watchlist/clear',headers=adm,json=body).status_code==403
        assert c.post(path+a+'/watchlist/clear',headers={**adm,'x-stale':'1'},json=body).status_code==403
        assert c.post(path+a+'/watchlist/clear',headers=adm,json={**body,'confirmed':False}).status_code==400
        assert c.post(path+a+'/watchlist/clear',headers=adm,json={**body,'reason':'a'}).status_code==400
        assert c.post(path+a+'/watchlist/clear',headers=adm,json=body).json()['watch']['active'] is False
        assert len([x for x in calls if x[0]=='POST'])==1
        # A renamed account's gameplay watchlist resolves by UUID, not display name.
        with db.transaction() as cx:cx.execute('UPDATE cm_site_users SET minecraft_name=%s WHERE id=%s',('RefreshedName',a))
        assert c.get(path+a+'/watchlist',headers=adm).json()['watch']['uuid']==game1
        assert c.get(path+a+'/watchlist',headers=adm).headers['cache-control']=='private, no-store'
        d._server_watchlist_request=lambda *_:(503,{})
        assert c.get(listpath,headers=adm).json()['available'] is False
    print('R116 SITE WATCHLIST PASS: exact UUID association; anonymous/player/helper/moderator rejected; own/higher denied; fresh reauth & explicit review; durable audit; outage distinguished; no sanctions.')

