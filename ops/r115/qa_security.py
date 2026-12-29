"""Isolated HTTP endpoint regression. Fake accounts, no production data or email."""
import os,sys,sqlite3,tempfile,time,uuid,types,json
from pathlib import Path
from fastapi import FastAPI,Request
from fastapi.testclient import TestClient
from backend import launcher, player_dossier, launcher_security
from backend.db import Database
from backend.security import digest
with tempfile.TemporaryDirectory() as d:
 db=Database('sqlite:///'+str(Path(d)/'fixture.db'))
 # Only generated fixtures; the real launcher schema and core session identity are used.
 conn=sqlite3.connect(db.path)
 from backend.db import SCHEMA
 conn.executescript(SCHEMA)
 for st in launcher.SCHEMA_SQL:
    conn.execute(st)
 conn.execute('CREATE TABLE security_events (time INTEGER,actor TEXT,action TEXT,details TEXT,source TEXT)')
 now=int(time.time()); a='fixture_a';b='fixture_b';admin='fixture_admin';guest='fixture_guest'
 for uid,role,mc,name in [(a,'player','OldNick','FirstAccount'),(b,'player','NewNick','SecondAccount'),(admin,'admin','','AdminFixture'),(guest,'helper','','HelperFixture')]:
    conn.execute('INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,role,minecraft_name,created_s,updated_s) VALUES(?,?,?,?,?,?,?,?,?)',(uid,name,name.lower(),name,'fixture_hash',role,mc,now,now))
 conn.commit();conn.close()
 with db.transaction() as cx:
    ta=launcher._issue_launcher_session(cx,a,'fixture','test',now)['accessToken']
    tb=launcher._issue_launcher_session(cx,b,'fixture','test',now)['accessToken']
 app=FastAPI();app.state.database=db
 @app.middleware('http')
 async def auth(request:Request,call_next):
    # Simulate already resolved website session for the existing RBAC middleware.
    role=request.headers.get('x-fixture-role','')
    request.state.user={'id':admin if role=='admin' else guest,'role':role,'name':'Fixture'} if role else None
    request.state.session={'reauth_s':now}
    return await call_next(request)
 app.include_router(launcher.router);app.include_router(player_dossier.router)
 with TestClient(app) as c:
    def post(body,token=ta):return c.post('/api/v1/launcher/telemetry',json=body,headers={'Authorization':'Bearer '+token})
    legacy={'eventType':'anticheat_violation','launcherVersion':'2.0.17','violations':[{'code':'blacklisted_cheat_mod','severity':'severe','target':r'C:\Users\PrivateUser\game\mods\fixture-cheat.jar','message':'DO NOT STORE PRIVATE_VALUE'}]}
    assert post(legacy).status_code==200
    assert post({'eventType':'anticheat_violation','launcherVersion':'2.0.17'}).status_code==200
    modern={'eventType':'anticheat_violation','launcherVersion':'2.0.18','reportAccountId':a,'details':{'attemptId':'a'*32,'stage':'runtime','runtime':True,'violations':[{'code':'disallowed_jvm_flag','target':'-javaagent:C:/PRIVATE_KEY','severity':'severe'}]}}
    one=post(modern);two=post(modern);assert one.status_code==200 and two.status_code==200 and one.json()['eventId']==two.json()['eventId']
    assert post(modern,tb).status_code==403
    assert post({**modern,'reportAccountId':None},tb).status_code==400
    assert post(legacy,'invalid').status_code==401
    # Renames and collisions do not transfer security history.
    with db.transaction() as cx:
        cx.execute('UPDATE cm_site_users SET minecraft_name=%s WHERE id=%s',('Renamed',a))
        cx.execute('UPDATE cm_site_users SET minecraft_name=%s WHERE id=%s',('OldNick',b))
        # Heartbeats can drown older events in the general feed but never this security journal.
        for i in range(75):cx.execute('INSERT INTO cm_launcher_events(id,event_type,user_id,created_s) VALUES(%s,%s,%s,%s)',(uuid.uuid4().hex,'heartbeat',a,now+i+1))
        assert cx.execute("SELECT COUNT(*) AS n FROM cm_launcher_bans").fetchone()['n']==0
        assert cx.execute("SELECT COUNT(*) AS n FROM security_events").fetchone()['n']==3
    endpoint='/api/v6/admin/players/'+a+'/anticheat-attempts'
    assert c.get(endpoint).status_code==401
    for role in ['player','helper','moderator']:
        assert c.get(endpoint,headers={'x-fixture-role':role}).status_code==403
    adm={'x-fixture-role':'admin'}
    response=c.get(endpoint,headers=adm);assert response.status_code==200 and 'no-store' in response.headers['cache-control']
    data=response.json()['anticheatAttempts'];assert data['total']==3 and len(data['reports'])==3
    assert {r['outcome'] for r in data['reports']}=={'unknown','blocked_reported','terminated_reported'}
    assert 'fixture-cheat.jar' in response.text and 'PrivateUser' not in response.text and 'PRIVATE' not in response.text
    assert c.get('/api/v6/admin/players/'+b+'/anticheat-attempts',headers=adm).json()['anticheatAttempts']['total']==0
    assert len(c.get(endpoint+'?limit=1&offset=1',headers=adm).json()['anticheatAttempts']['reports'])==1
    print('PASS: authenticated legacy & modern preflight evidence; historical unknown; runtime; retry idempotency; anti-spoof; 75 heartbeats; rename isolation; four RBAC cases; no sanctions; pagination; secret redaction.')

