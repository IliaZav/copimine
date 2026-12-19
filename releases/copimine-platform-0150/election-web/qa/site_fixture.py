"""Loopback-only Fabric contract double with wholly fictional election data."""
from contextlib import contextmanager
from copy import deepcopy
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
import json
from threading import RLock,Thread
from web import account,election_web
from web.app import create_app
from web.core import Config,seconds

ACTOR='aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
APPLICANT='bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
MANDATE='cccccccc-cccc-4ccc-8ccc-cccccccccccc'
MOCK_SECRET='only-local-decision-contract'
ORIGIN='http://127.0.0.1:8805'

def public():
    return dict(cycle=12,round=1,revision=32,phase='COUNTING',turnout=18,
        candidates=[dict(name='Vulcan',program='Завершить мост от шахты до рынка.',votes=11),
                    dict(name='Sever',program='Открыть архив сервера для жителей.',votes=7)],
        president='Stonewarden',termEnd=1797714000000,
        mandates=[dict(id=MANDATE,title='Карта новых поселений',
                       body='Добавить на карту города, которые согласились опубликовать координаты.',
                       status='PUBLISHED',createdAt=1797700000000),
                  dict(id=MANDATE,title='Запись не для публичного сайта',
                       body='Черновик для администрации',status='PENDING',createdAt=1797700000000)],
        history=[dict(cycle=11,round=1,outcome='CONFIRMED',turnout=13,
                      totals=[dict(name='Stonewarden',votes=8),dict(name='Frost',votes=5)],time=1797660000000)],
        notice='', voterPrivate='never-projected',siteAdminId='not-public')

def state():
    return dict(snapshot=public(), mutations=[], calls=[], receipts={}, mode=None)

def _server_fixture(data):
    lock=RLock()
    class FabricMock(BaseHTTPRequestHandler):
        def log_message(self,*_):pass
        def do_GET(self):self.run(None)
        def do_POST(self):self.run(json.loads(self.rfile.read(int(self.headers['content-length']))) if self.headers.get('content-length') else {})
        def reply(self,status,**body):
            raw=json.dumps(body).encode()
            self.send_response(status);self.send_header('Content-Type','application/json')
            self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)
        def run(self,body):
            with lock:
                data['calls'].append((self.command,self.path,deepcopy(body)))
                if self.headers.get('Authorization')!='Bearer '+MOCK_SECRET:
                    return self.reply(403,ok=False,code='election_actor_forbidden')
                if data['mode']=='offline':return self.reply(503,ok=False)
                snap=deepcopy(data['snapshot'])
                if self.path=='/api/v1/site/election' and body is None:return self.reply(200,ok=True,data=snap)
                if self.path in {'/api/v1/site/election/admin','/api/v1/site/election/action'}:
                    if not body or body.get('actorUuid')!=ACTOR:
                        return self.reply(403,ok=False,code='election_actor_forbidden')
                if self.path=='/api/v1/site/election/admin':
                    snap.update(applications=[dict(uuid=APPLICANT,name='SpruceFox',program='Поставить таблички на северной дороге.')],
                        controls=['confirm','annul','approve','reject','publish_mandate','dismiss_mandate','ar_purchase'],
                        drafts=[dict(id=MANDATE,title='Предложение о новом парке',body='Обсудить место с соседями.',status='DRAFT',createdAt=1797700000000)],
                        audit=[dict(revision=snap['revision'],time=1797690000000,actor='Stonewarden',source='game',action='count',
                                    subject='',reason='Проверена явка.', ballot='do not show this')],
                        alerts=[dict(kind='TALLY_HOLD',detail='Сверьте число принятых бюллетеней перед подтверждением.')])
                    return self.reply(200,ok=True,data=snap)
                if self.path!='/api/v1/site/election/action':return self.reply(404,ok=False)
                key=body['operationId']
                if key in data['receipts']:
                    old,receipt=data['receipts'][key]
                    if old!=body:return self.reply(409,ok=False,code='election_receipt_conflict')
                    return self.reply(200,ok=True,data=receipt)
                if body['expectedRevision']!=snap['revision']:
                    return self.reply(409,ok=False,code='election_stale_revision')
                if data['mode']=='denied':return self.reply(403,ok=False,code='election_actor_forbidden')
                data['mutations'].append(deepcopy(body))
                data['snapshot']['revision']+=1
                if body['action']=='confirm':data['snapshot']['phase']='IDLE'
                receipt=dict(operationId=key,revision=data['snapshot']['revision'],cycle=snap['cycle'],
                    phase=data['snapshot']['phase'],action=body['action'])
                data['receipts'][key]=(deepcopy(body),receipt)
                if data['mode']=='uncertain':
                    data['mode']=None
                    return self.reply(503,ok=False,code='unavailable')
                return self.reply(200,ok=True,data=receipt)
    return ThreadingHTTPServer(('127.0.0.1',0),FabricMock)

@contextmanager
def mock_fabric():
    data=state();server=_server_fixture(data)
    thread=Thread(target=server.serve_forever,args=(.01,),daemon=True);thread.start()
    try:yield data,server.server_address[1]
    finally:server.shutdown();server.server_close();thread.join()

def app_for(port, *, enabled=True, user_role='admin', fresh=True, origin=ORIGIN):
    operator=dict(id='operator-local',name='Stonewarden',role=user_role,csrf='test-election-csrf',
        token_hash='fixture-only',email_verified=1,minecraft_uuid=ACTOR,minecraft_name='Stonewarden',
        totp_secret='fixture-only',reauth_s=seconds()-(0 if fresh else 800))
    def current(cfg,token):return operator.copy() if token=='fake-login' else None
    account.current=current
    election_web.bounded=lambda *args:None
    cfg=Config('postgresql://unused@127.0.0.1:9/no_real_db','mock-only-credential-'*4,origin,
               insecure=True,bridge_port=port,bridge_token=MOCK_SECRET,client_url='/downloads/copimine-mods.zip')
    return create_app(cfg,election_options=election_web.Options(write_enabled=enabled)),operator
