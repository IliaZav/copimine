"""Finite benign integration of the actual Black account/MFA guards and relational store."""
from http.cookies import SimpleCookie
from types import SimpleNamespace
import json, os, re
from fastapi import HTTPException, Response
from fastapi.testclient import TestClient
from web.app import create_app
from web import account, quota_admin
from web.core import Config, seconds
from web.migrate import migrate

cfg=Config(dsn=os.environ['DEFENSE_TEST_DSN'],secret='fixture-only-long-secret-abcd-efgh-1234',origin='https://owner.example.test',site_schema='web_quota',game_schema='web_game')
os.environ.update(CPM_NEW_ACCOUNT_QUOTA_MODE='enforce',CPM_NEW_ACCOUNT_QUOTA_VERIFIED_EDGE='1',CPM_NEW_ACCOUNT_QUOTA_KEY='aa'*32)
with cfg.db() as db:
    db.execute('CREATE SCHEMA web_quota')
    db.execute('CREATE SCHEMA web_game')
migrate(cfg);migrate(cfg)
peer="9.9.9.9"  # only passed as synthetic ASGI provenance to this standalone test; no traffic to it.
req=SimpleNamespace(client=SimpleNamespace(host=peer),headers={'user-agent':'test-only'},state=SimpleNamespace(user=None),app=SimpleNamespace(state=SimpleNamespace(cfg=cfg)))
password='a fictitious unique passphrase'
hashed=account.encode(password)
def assert_(condition,label):
    if not condition:raise AssertionError(label)
def challenge(i,purpose='register',subject=None,alt=None):
    token=f'{i:032x}'
    code=str(123000+i)
    j=alt if alt is not None else i
    name='QuotaFixture'+str(j)
    with cfg.db() as db:
        db.execute("""INSERT INTO cm_site_challenges(id,purpose,email,user_id,code_hash,payload,created_s,expires_s)
            VALUES(%s,%s,%s,%s,%s,%s,%s,%s)""",(token,purpose,name.lower()+'@fixture.test',subject,
                account.mac(cfg,f"{token}:{purpose}:{code}"),json.dumps({'name':name,'password_hash':hashed}),seconds(),seconds()+600))
    return token,code
def confirm(token,code):
    response=Response()
    account.confirm(cfg,req,response,token,code,'')
    return response
def user_session(response):
    c=SimpleCookie(); c.load(response.headers['set-cookie'])
    value=c[account.COOKIE].value
    user=account.current(cfg,value)
    assert_(bool(user),'session cookie readback')
    return user
for i in range(1,4):
    assert_(bool(user_session(confirm(*challenge(i)))),'confirmed new account')
fourth=challenge(4)
try:confirm(*fourth);raise AssertionError('fourth must wait')
except HTTPException as e:
    assert_(e.status_code==429,'real account flow denies exceeding limit')
    support=re.search(r'[a-f0-9]{16}',str(e.detail)).group()
with cfg.db() as db:
    assert_(db.execute('SELECT count(*) n FROM cm_site_users').fetchone()['n']==3,'no account after denial')
    assert_(db.execute('SELECT count(*) n FROM cm_site_sessions').fetchone()['n']==3,'no session after denial')
customer=Response()
account.login(cfg,req,customer,'QuotaFixture1',password,'')
first=user_session(customer)
confirm(*challenge(10,'reset',first['id'],alt=1))
customer=Response()
account.login(cfg,req,customer,'QuotaFixture1',password,'')
first=user_session(customer)
bucket=None
try:quota_admin.change(cfg,first,'0'*64,'4','0','quota-fixture-01','1');raise AssertionError('player denied')
except HTTPException as e:assert_(e.status_code==403,'player cannot change network policy')
with cfg.db() as db:db.execute("UPDATE cm_site_users SET role='admin',totp_secret='fixture-already-verified' WHERE id=%s",(first['id'],))
operator=dict(first, role='admin',totp_secret='fixture-already-verified',reauth_s=seconds())
with cfg.db() as db:db.execute('UPDATE cm_site_sessions SET reauth_s=0 WHERE token_hash=%s',(operator['token_hash'],))
try:quota_admin.display(cfg,operator,support);raise AssertionError('stale authoritative session denied')
except HTTPException as e:assert_(e.status_code==403,'database must confirm second factor recency')
with cfg.db() as db:db.execute('UPDATE cm_site_sessions SET reauth_s=%s WHERE token_hash=%s',(seconds(),operator['token_hash']))
view=quota_admin.display(cfg,operator,support)
assert_(len(view['rows'])==1 and view['rows'][0]['capacity']==3,'support case finds opaque policy')
b=view['rows'][0]
c=SimpleCookie();c.load(customer.headers['set-cookie'])
with TestClient(create_app(cfg),base_url=cfg.origin,client=(peer,31000),follow_redirects=False) as http:
    http.cookies.set(account.COOKIE,c[account.COOKIE].value)
    page=http.get('/admin',params={'view':'settings','quota_ref':support})
    assert_(page.status_code==200 and 'Новые аккаунты на одной сети' in page.text and b['bucket'][:12] in page.text and peer not in page.text,'actual safe rendered settings')
    form={'csrf':operator['csrf'],'bucket':b['bucket'],'capacity':'4','revision':str(b['revision']),'ticket':'quota-fixture-01','confirm':'1'}
    reject=http.post('/action/account-quota',data=dict(form,csrf='invalid'),headers={'Origin':cfg.origin})
    assert_(reject.status_code==403,'CSRF remains required')
    apply=http.post('/action/account-quota',data=form,headers={'Origin':cfg.origin})
    assert_(apply.status_code==303,'real operator action accepted: '+apply.text[:80])
assert_(bool(user_session(confirm(*fourth))),'approved additional slot')
print('COPIMINE_BLACK_QUOTA_FLOW_PASS web-confirm=3/4 login-and-recovery-unchanged no-session-on-denial current-MFA hidden-IP support-lookup limit=4')
