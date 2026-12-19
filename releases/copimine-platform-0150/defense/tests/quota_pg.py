"""Finite benign fixture: a handful of fake signups in a private loopback PostgreSQL instance."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import importlib.util, json, os, sys
import psycopg
from psycopg.rows import dict_row
here=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('qp',here/'web/quota.py')
q=importlib.util.module_from_spec(spec);sys.modules[spec.name]=q;spec.loader.exec_module(q)
def assert_(condition,label):
    if not condition: raise AssertionError(label)
def connect():
    return psycopg.connect(os.environ['DEFENSE_TEST_DSN'],row_factory=dict_row)
key=bytes(range(32))
on=q.Policy('enforce',True,key);watch=q.Policy('observe',True,key)
main='8.8.8.8'; other='1.1.1.1'; rollback_peer='208.67.222.222'
base=q.source_bucket(main,on)
assert_(base==q.source_bucket('::ffff:8.8.8.8',on),'v4 mapped collapse')
assert_(q.source_bucket('2001:4860:0:0:0:0:0:8888',on)==q.source_bucket('2001:4860::8888',on),'canonical v6')
assert_(q.source_bucket(main,q.Policy()) is None,'unverified is not trusted')
for bad in ('127.0.0.1','10.20.30.40','::1','fe80::a','ff02::1','[::1]','8.8.8.8:1235','8.8.8.8, 1.1.1.1','2001:4860::8844%x'):
    assert_(q.source_bucket(bad,on) is None,'invalid trusted network classification')
assert_(q.claim_new_account(None,q.Policy(),main,'0'*32,1).allowed,'unknown source observe must not require DB')
try:q.claim_new_account(None,on,'127.0.0.1','0'*32,1);raise AssertionError('unverified enforce must not create')
except q.QuotaUnavailable:pass
with connect() as db:
    db.execute((here/'web/quota.sql').read_text())
    db.execute((here/'web/quota.sql').read_text())
    db.execute("CREATE TABLE fixture_account(id text PRIMARY KEY)")
def enroll(i, host=main, policy=on):
    subject=f'{i:032x}'
    with connect() as db:
        r=q.claim_new_account(db,policy,host,subject,100+i)
        if r.allowed:
            db.execute("INSERT INTO fixture_account VALUES(%s) ON CONFLICT DO NOTHING",(subject,))
        return i,r.allowed,r.code
with ThreadPoolExecutor(max_workers=4) as team:
    outcomes=list(team.map(enroll,range(1,5)))
winners=[i for i,yes,_ in outcomes if yes]
assert_(len(winners)==3 and sum(code=='quota-reached' for _,_,code in outcomes)==1,'simultaneous 4th admission')
assert_(enroll(winners[0])[2]=='already-claimed','durable retry no double charge')
assert_(not enroll(winners[0],other)[1],'duplicate subject no second address')
with connect() as db:
    assert_(db.execute('SELECT count(*) AS n FROM fixture_account').fetchone()['n']==3,'exact signup counter')
    try:q.set_override(db,actor_id='f'*32,bucket=base,desired=4,expected_revision=1,ticket='quota-0001',now=200);raise AssertionError('stale operator edit')
    except q.RevisionConflict:pass
    assert_(q.set_override(db,actor_id='f'*32,bucket=base,desired=4,expected_revision=0,ticket='quota-0001',now=201)==1,'valid operator edit')
assert_(enroll(5)[1] and not enroll(6)[1],'updated bound')
with connect() as db:
    subject=f'{winners[0]:032x}'
    assert_(q.apply_verified_slot_receipt(db,subject_id=subject,order_id='fixture-paid-0001',now=202),'one slot')
    assert_(not q.apply_verified_slot_receipt(db,subject_id=subject,order_id='fixture-paid-0001',now=203),'idempotent payment')
    try:q.apply_verified_slot_receipt(db,subject_id=f'{winners[1]:032x}',order_id='fixture-paid-0001',now=204);raise AssertionError('wrong beneficiary double grant')
    except q.RevisionConflict:pass
assert_(enroll(6)[1] and not enroll(7)[1] and enroll(7,main,watch)[1],'paid +1, monitor only')
try:
    with connect() as db:
        assert_(q.claim_new_account(db,on,rollback_peer,'a'*32,220).allowed,'inside transaction')
        raise RuntimeError('fixture account creation aborted')
except RuntimeError: pass
with connect() as db:
    assert_(not db.execute("SELECT subject_id FROM cm_net_quota_claims WHERE subject_id=%s",('a'*32,)).fetchone(),'failed account creation atomic')
    seen=db.execute("SELECT action,details FROM cm_net_quota_audit ORDER BY id").fetchall()
    assert_(sum(x['action']=='quota.slot-paid' for x in seen)==1,'one paid grant audit')
    assert_(all(main not in json.dumps(x) for x in seen),'audit has no raw IP')
    assert_(q.visible_buckets(db)[0]['capacity']==5,'operator view capacity')
print('COPIMINE_QUOTA_POSTGRES_PASS atomic concurrent new=3/4 rollback observe paid+1 no-double MFA-route-separate')
