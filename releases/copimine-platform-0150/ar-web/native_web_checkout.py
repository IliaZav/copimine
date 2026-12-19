#!/usr/bin/env python3
"""Use the genuine Black form and Fabric economy HTTP on one throwaway loopback database.
Run with Black directory on PYTHONPATH. Never use a deployment DSN or an actual web session.
"""
import argparse,json,os,re,secrets
from pathlib import Path
from uuid import UUID,uuid4
from concurrent.futures import ThreadPoolExecutor

import psycopg
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict
from fastapi.testclient import TestClient
from web import account,bank
from web.app import create_app
from web.core import Config

PICKUP="Лавка у спавна (X −3, Y 64, Z 20)"
BANK="Банк у спавна (X −4, Y 64, Z 20)"

def check(ok,why):
    if not ok: raise RuntimeError(why)
def write_new(p,data):
    if not p.parent.is_dir() or p.exists(): raise ValueError('output already exists or does not have a fixture directory')
    tmp=p.with_name('.'+p.name+'.'+secrets.token_hex(4))
    try:
        with tmp.open('x') as out:
            json.dump(data,out,ensure_ascii=False);out.write('\n');out.flush();os.fsync(out.fileno())
        os.link(tmp,p)
    finally:tmp.unlink(missing_ok=True)

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('fixture',type=Path);p.add_argument('output',type=Path)
    opt=p.parse_args()
    check(opt.fixture.is_file() and not opt.fixture.is_symlink() and opt.fixture.stat().st_size<12000,'only a regular controlled fixture descriptor')
    d=json.loads(opt.fixture.read_text())
    check(d['fixtureType']=='copimine-ar-one-db-fixture-v1','expected test declaration')
    connection=conninfo_to_dict(d['dsn'])
    check(connection.get('host')=='127.0.0.1' and connection.get('dbname','').startswith(('ar_fixture_','copimine_ar_fixture_'))
          and int(connection.get('port','0'))>1024 and not {'hostaddr','service','passfile'} & connection.keys(),
          'refusing any DB except a named loopback AR fixture')
    check(type(d['economyPort']) is int and 1024<d['economyPort']<65536 and len(d['economyToken'])>=24,
          'invalid ephemeral typed economy bridge')
    check(re.fullmatch(r'[A-Za-z0-9_]{3,16}',d['minecraftName']) and d['minecraftName'].startswith(('QA','Fixture','ArFixture')),
          'this bridge only accepts synthetic fixture names')
    uid=str(UUID(d['minecraftUuid']))
    sch='ar_site_fixture_'+secrets.token_hex(5)
    origin='http://127.0.0.1:8805'
    config=Config(dsn=d['dsn'],secret=secrets.token_hex(24),origin=origin,insecure=True,site_schema=sch,
                  game_schema=d.get('gameSchema','copimine'),economy_port=d['economyPort'],
                  economy_token=d['economyToken'],ar_pickup_label=PICKUP,ar_bank_label=BANK)
    with psycopg.connect(d['dsn']) as db:
        db.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(sch)))
        db.execute(sql.SQL("SET LOCAL search_path TO {}, pg_catalog").format(sql.Identifier(sch)))
        db.execute((Path(bank.__file__).parent/'schema.sql').read_text())
    user={'id':'synthetic-site-'+uuid4().hex,'name':d['minecraftName'],'minecraft_name':d['minecraftName'],'minecraft_uuid':uid,
          'role':'player','email_verified':1,'csrf':secrets.token_urlsafe(24),'email':'ar-fixture@example.invalid'}
    sess=secrets.token_urlsafe(34)
    account.current=lambda _cfg,cookie:user.copy() if cookie==sess else None
    full=bank.wallet(config,user)
    before=full['balance']
    possibilities=[m for m in bank.catalog(config) if 0<m['price']<=before]
    if d.get('itemId'): possibilities=[m for m in possibilities if m['id']==d['itemId']]
    check(possibilities,'fixture has no affordable game-owned active AR catalog item')
    chosen=min(possibilities,key=lambda x:(x['price'],x['id']))
    pin=d.get('pin') or str(100000+secrets.randbelow(900000))
    if bank.pin_state(config,user)['configured']:
        check('pin' in d,'fixture owner already has a PIN; only use declared fixture PIN')
    else:
        bank.set_pin(config,user,pin,'')
    form=dict(csrf=user['csrf'],item_id=chosen['id'],expected_price=str(chosen['price']),pin=pin,key=secrets.token_hex(16))
    app=create_app(config)

    def pay(_):
        with TestClient(app,base_url=origin) as c:
            c.cookies.set(account.COOKIE,sess)
            r=c.post('/action/purchase',data=form,headers={'Origin':origin},follow_redirects=False)
            check(r.status_code==303 and r.headers.get('location')=='/account/orders?done=purchase',
                  'genuine site form did not commit/recognize purchase: status='+str(r.status_code))

    with ThreadPoolExecutor(2) as pool:list(pool.map(pay,(0,1)))
    with config.db() as db:
        saved=db.execute("SELECT operation,status,result FROM cm_site_receipts WHERE actor_id=%s AND key=%s",
                         (user['id'],form['key'])).fetchone()
        check(saved and saved['operation']=='AR_PURCHASE' and saved['status']=='COMMITTED','site did not store committed receipt')
        receipt=json.loads(saved['result'])
        rows=db.execute(sql.SQL("""
            SELECT d.delivery_id,d.status AS delivery,p.status AS purchase,d.player_uuid AS owner,p.price_ar,i.status AS instance
            FROM {} d JOIN {} p ON p.purchase_id=d.purchase_id JOIN {} i ON i.unique_item_id=d.unique_item_id
            WHERE d.delivery_id=%s
        """).format(config.game('artifact_pending_deliveries'),config.game('artifact_purchases'),config.game('artifact_item_instances')),
            (receipt['deliveryId'],)).fetchall()
        check(len(rows)==1 and rows[0]['owner']==uid and rows[0]['delivery']=='PENDING' and rows[0]['purchase']=='PENDING_DELIVERY'
              and rows[0]['instance']=='PENDING_DELIVERY' and rows[0]['price_ar']==chosen['price'],'game tables lack a unique owner-bound delivery')
    after=bank.wallet(config,user)['balance']
    check(after==before-chosen['price'] and receipt['balanceAfter']==after,'duplicate site payment changed game-owned balance more than once')
    answer={'fixtureType':'copimine-ar-web-receipt-v1','deliveryId':receipt['deliveryId'],'purchaseId':receipt['purchaseId'],
            'uniqueItemId':receipt['uniqueItemId'],'itemId':chosen['id'],'owner':uid,'price':chosen['price'],
            'balanceBefore':before,'balanceAfter':after,'sameKeyPosts':2}
    write_new(opt.output,answer)
    print("COPIMINE_AR_NATIVE_WEB_CHECKOUT_PASS "+json.dumps(answer,ensure_ascii=False))
if __name__=='__main__':main()
