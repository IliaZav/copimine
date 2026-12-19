"""Simulated Black operator against the exact, already-running disposable Fabric fixture.

Pass the previous approve request as JSON (from the exact fixture). It replays the
same authoritative request and proves no new audit revision is created.
"""
from pathlib import Path
import json
import os
import sys
from fastapi.testclient import TestClient
from web import account,election_web
from web.app import create_app
from web.core import Config,seconds

ORIGIN='http://127.0.0.1:8805'
ACTOR='00000000-0000-0392-0000-000000000004'
REASON='Reviewed local fixture rules'
TOKEN='only-disposable-civic-loopback-token-000000'

def main():
    if Path('fixture.marker').read_text()!='isolated-civic\n' or os.environ['COPIMINE_SITE_BRIDGE_TOKEN']!=TOKEN:
        raise SystemExit('Not a disposable isolated Fabric fixture')
    sent=json.loads(sys.argv[1])
    assert sent['actorUuid']==ACTOR and sent['action']=='approve' and sent['reason']==REASON
    account.current=lambda _cfg,_session:dict(id='case-civic-bridge-qa',name='LocalOperator',role='admin',
        csrf='dummy-native-civic-csrf',totp_secret='fake-enrollment',reauth_s=seconds(),email_verified=1,
        minecraft_uuid=ACTOR,minecraft_name='LocalOperator') if _session=='fixture-absolutely-not-logged-in-live' else None
    election_web.bounded=lambda *args:None
    cfg=Config('postgresql://not-used@127.0.0.1:9/no_real_db','mock-only-credential-'*4,ORIGIN,insecure=True,
        bridge_port=int(os.environ['COPIMINE_SITE_BRIDGE_PORT']),bridge_token=TOKEN)
    with TestClient(create_app(cfg,election_options=election_web.Options(write_enabled=True)),base_url=ORIGIN) as client:
        body=client.get('/api/elections')
        assert body.status_code==200,body.status_code
        public=body.json()
        assert public['phase']=='REVIEW' and public['candidates']==[] and 'LocalQuartz' not in body.text and ACTOR not in body.text
        assert client.get('/elections').status_code==200
        assert client.get('/admin/elections').status_code==401
        client.cookies.set('cm_site_session','fixture-absolutely-not-logged-in-live')
        get_private=lambda:election_web._get(cfg,'election/admin',{'actorUuid':ACTOR})
        old=get_private()
        panel=client.get('/admin/elections')
        assert panel.status_code==200,panel.status_code
        assert 'Проверка заявок' in panel.text and REASON in panel.text and 'LocalCopper' in panel.text
        form=dict(csrf='dummy-native-civic-csrf',action=sent['action'],revision=str(sent['expectedRevision']),
                  operationId=sent['operationId'],subject=sent['subject'],reason=sent['reason'])
        result=client.post('/action/election',data=form,headers={'Origin':ORIGIN},follow_redirects=False)
        assert result.status_code==303,result.status_code
        assert result.headers['location']=='/admin/elections?receipt='+str(old['revision']),result.headers['location']
        assert 'Игровой сервер подтвердил изменение' in client.get(result.headers['location']).text
        again=get_private()
        assert old['revision']==again['revision'] and old['audit']==again['audit'], (old['revision'],again['revision'])
        print('COPIMINE_BLACK_EXACT_FABRIC_PASS public=true private=true one_actor=true replay_no_mutation=true immutable_audit=true')

if __name__=='__main__':main()
