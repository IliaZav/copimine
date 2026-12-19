from uuid import uuid4
from fastapi.testclient import TestClient
import pytest
from site_fixture import ACTOR,ORIGIN,app_for,mock_fabric

@pytest.fixture
def env():
    with mock_fabric() as (game,port):yield game,port

def login(client):
    client.cookies.set('cm_site_session','fake-login')

def form(**override):
    return {'csrf':'test-election-csrf','action':'confirm','revision':'32','operationId':str(uuid4()),
        'reason':'Подсчёт сверен с журналом.', 'confirmation':'1', **override}

def submit(client, data, **headers):
    return client.post('/action/election',data=data,headers={'Origin':ORIGIN,**headers},follow_redirects=False)

def test_anonymous_public_and_no_private_data(env):
    game,port=env
    app,_=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        p=client.get('/elections')
        assert p.status_code==200 and 'Выборы' in p.text and 'Vulcan' in p.text and 'Карта новых поселений' in p.text
        assert 'Запись не для публичного сайта' not in p.text and '/action/election' not in p.text
        assert p.headers['cache-control']=='no-store'
        public=client.get('/api/elections').json()
        assert 'votes' not in public['candidates'][0] and 'revision' not in public
        assert 'voterPrivate' not in str(public) and 'siteAdminId' not in str(public)
        assert public['history'][0]['totals'][0]=={'name':'Stonewarden','votes':8}
        assert client.get('/admin/elections').status_code==401
        assert submit(client,form()).status_code==401
        assert not game['mutations']

def test_admin_panel_fresh_role_and_write_allowlist(env):
    game,port=env
    app,_=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        login(client)
        p=client.get('/admin/elections')
        assert p.status_code==200 and 'Подтвердить итог' in p.text and 'Проверена явка.' in p.text
        assert 'Предложения президента' in p.text and 'SpruceFox' in p.text and 'do not show this' not in p.text and 'ar_purchase' not in p.text
        assert submit(client,form(action='ar_purchase')).status_code==400
        assert submit(client,form(csrf='wrong')).status_code==403
        assert submit(client,form(),Origin='http://127.0.0.1:8815').status_code==403
        assert submit(client,form(confirmation='')).status_code==400
        result=submit(client,form())
        assert result.status_code==303 and result.headers['location']=='/admin/elections?receipt=33'
        assert len(game['mutations'])==1 and game['mutations'][0]['actorUuid']==ACTOR
        assert 'Игровой сервер подтвердил изменение' in client.get(result.headers['location']).text

def test_idempotent_retry_on_uncertain_and_conflicts(env):
    game,port=env
    app,_=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        login(client); original=form()
        game['mode']='uncertain'
        r=submit(client,original)
        assert r.status_code==503 and original['operationId'] in r.text and 'с тем же номером' in r.text
        assert len(game['mutations'])==1
        assert submit(client,original).status_code==303
        assert len(game['mutations'])==1
        assert submit(client,dict(original,reason='Другая причина.')).status_code==409
        assert submit(client,form()).status_code==409
        assert len(game['mutations'])==1

@pytest.mark.parametrize('kwargs, expected',[({'user_role':'player'},403),({'fresh':False},403),({'enabled':False},503)])
def test_wrong_or_stale_session_and_disabled_writer(env, kwargs, expected):
    game,port=env
    app,_=app_for(port,**kwargs)
    with TestClient(app,base_url=ORIGIN) as client:
        login(client)
        assert submit(client,form()).status_code==expected
        panel=client.get('/admin/elections')
        if kwargs.get('enabled') is False:assert panel.status_code==200 and 'Режим просмотра' in panel.text
        if kwargs.get('fresh') is False:assert panel.status_code==200 and 'второго фактора' in panel.text
        assert not game['mutations']

def test_offline_states_and_no_untrusted_actor(env):
    game,port=env
    app,operator=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        login(client)
        assert submit(client,form(actorUuid=ACTOR)).status_code==400
        game['mode']='denied'
        assert submit(client,form()).status_code==403 and not game['mutations']
        operator['minecraft_uuid']=None
        assert submit(client,form()).status_code==403
        game['mode']='offline'
        p=client.get('/elections')
        assert p.status_code==503 and 'Сведения временно недоступны' in p.text and 'Vulcan' not in p.text
        assert client.get('/api/elections').status_code==503

def test_no_early_tally_or_unpublished_data(env):
    game,port=env
    view=game['snapshot']
    view.update(phase='VOTING')
    view['history'].insert(0,{'cycle':12,'round':1,'outcome':'WINNER_PENDING','turnout':18,
        'totals':[{'name':'Frost','votes':1}],'time':1797660000000})
    app,_=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        dto=client.get('/api/elections').json()
        assert dto['canVote'] is True and not dto['history'][0]['totals']
        assert dto['history'][1]['totals'] and dto['mandates']==[dict(title='Карта новых поселений',
             body='Добавить на карту города, которые согласились опубликовать координаты.',createdAt=1797700000000)]
        p=client.get('/elections')
        assert 'Как зайти в игру' in p.text and 'Запись не для публичного сайта' not in p.text

def test_operator_receipt_display_comes_from_native_journal(env):
    game,port=env
    app,_=app_for(port)
    with TestClient(app,base_url=ORIGIN) as client:
        login(client)
        p=client.get('/admin/elections?receipt=912345')
        assert p.status_code==200 and 'Игровой сервер подтвердил изменение' not in p.text
        p=client.get('/admin/elections?before=32')
        assert 'В реестре ещё нет результатов подсчёта' not in p.text and 'Проверена явка.' not in p.text and 'К новым записям' in p.text
        assert 'Подтвердить итог' not in p.text and game['calls'][-1][-1]==dict(actorUuid=ACTOR,beforeRevision=32)

def test_revoked_or_relinked_site_session_is_revalidated(env):
    from web import account
    game,port=env
    app,operator=app_for(port)
    calls=0
    def auth(_cfg,_token):
        nonlocal calls
        calls+=1
        return operator if calls==1 else dict(operator,minecraft_uuid='bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb')
    account.current=auth
    with TestClient(app,base_url=ORIGIN) as client:
        login(client)
        r=submit(client,form())
        assert r.status_code==403 and 'Minecraft-аккаунт изменился' in r.text and not game['calls']
