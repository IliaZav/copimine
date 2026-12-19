#!/usr/bin/env python3
"""Readback of exact Fabric 0.14.9 and actual Black checkout on one local fixture DB only."""
import argparse,hashlib,json,os,re,secrets,shutil,socket,subprocess,sys,tempfile,time,urllib.request
from pathlib import Path
import psycopg
from psycopg import sql

here=Path(__file__).resolve().parent
workspace=here.parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--pg-only',action='store_true')
parser.add_argument('--pg-bin',type=Path,required=True)
parser.add_argument('--web',type=Path,default=workspace/'copimine-web-black')
parser.add_argument('--helper',type=Path,default=here.parent/'ar-web/native_web_checkout.py')
parser.add_argument('--python',type=Path,default=Path(sys.executable))
args=parser.parse_args()
rt=workspace/'waves-0149/runtime'
jar=workspace/'waves-0149/release/CopiMine-0.14.9+26.4.jar'
helper=args.helper.resolve();web=args.web.resolve()
verify='d0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02'
assert hashlib.sha256(jar.read_bytes()).hexdigest()==verify
owner='6b650f21-501d-4c7f-89f3-dd9100226a41'
other='6b650f21-501d-4c7f-89f3-dd9100226a42'
item='zhilorez_pickaxe'
price=2
run=Path(tempfile.mkdtemp(prefix='loopback.',dir=here))
print(f"COPIMINE_AR_PHYSICAL_RUNTIME {run} exact={verify}",flush=True)
(recent:=here/'active').mkdir(exist_ok=True,mode=0o700)
def priv_write(path,text):
    with open(path,'w',encoding='utf-8',opener=lambda file,flags:os.open(file,flags,0o600)) as stream:stream.write(text)
def ports():
    sockets=[socket.socket() for _ in range(3)]
    try:
        for s in sockets:s.bind(('127.0.0.1',0))
        result=[s.getsockname()[1] for s in sockets]
        assert len(set(result))==3 and not set(result)&{25565,25575,25843}
        return result
    finally:
        for s in sockets:s.close()
dbport,gameport,public_economy_port=ports()
token,dbpw,rolepw=(secrets.token_hex(24) for _ in range(3))
db='ar_fixture_'+secrets.token_hex(6)
dbdata=run/'postgres';game=run/'game';signals=run/'signals'
home=run/'home'
for p in (game/'mods',game/'config/copimine',signals,home):p.mkdir(parents=True,mode=0o700)
shutil.copyfile(jar,game/'mods/copimine.jar')
shutil.copyfile(here/'out/ar-physical-fixture-only.jar',game/'mods/fixture-only.jar')
env={'HOME':str(home),'PATH':'/usr/bin:/bin','LC_ALL':'C.UTF-8','COPIMINE_FEED_PORT':'0',
     'COPIMINE_ECONOMY_TOKEN':token,'COPIMINE_ECONOMY_PORT':str(public_economy_port)}
db_env={k:v for k,v in env.items() if not k.startswith('COPIMINE_')}
pwfile=run/'init-password';priv_write(pwfile,dbpw+'\n')
dsn=f'host=127.0.0.1 port={dbport} dbname={db} user=fixture_owner password={dbpw}'
root_dsn=f'host=127.0.0.1 port={dbport} dbname=postgres user=fixture_owner password={dbpw}'
(game/'eula.txt').write_text('eula=true\n')
(game/'config/copimine/auth.properties').write_text('enabled=false\n')
(game/'config/copimine/worlds.properties').write_text('end=false\nnether=false\nradius=10000\n')
priv_write(game/'config/copimine/economy.properties',
    f'enabled=true\njdbcUrl=jdbc:postgresql://127.0.0.1:{dbport}/{db}?currentSchema=copimine\nuser=copimine_fabric_bank\npassword={rolepw}\n')
(game/'server.properties').write_text(f'''server-ip=127.0.0.1
server-port={gameport}
online-mode=true
enforce-secure-profile=true
enable-query=false
enable-rcon=false
enable-status=false
pause-when-empty-seconds=0
spawn-protection=0
level-name=disposable-ar-0149-world
level-type=minecraft:flat
view-distance=4
simulation-distance=4
generate-structures=false
generator-settings={{"biome":"minecraft:plains","layers":[{{"block":"minecraft:bedrock","height":1}},{{"block":"minecraft:stone","height":66}},{{"block":"minecraft:grass_block","height":1}}],"structure_overrides":[]}}
''')
pg=tuple(args.pg_bin.resolve()/n for n in ('initdb','pg_ctl'))
def invoke(cmd,**kw):
    return subprocess.run(list(map(str,cmd)),check=True,**kw)
invoke([pg[0],'-D',dbdata,'-U','fixture_owner','-A','scram-sha-256','--pwfile',pwfile,'--no-locale','-E','UTF8'],
        env=db_env,stdout=subprocess.DEVNULL)
pwfile.unlink()
invoke([pg[1],'-D',dbdata,'-l',run/'postgres.log','-w','-o',f"-h 127.0.0.1 -k '' -p {dbport}",'start'],
        env=db_env,stdout=subprocess.DEVNULL)
log=run/'fabric.log'
def wait(p,target,seconds=75):
    ends=time.monotonic()+seconds
    while time.monotonic()<ends:
        if target.is_file():return
        if p.poll() is not None:break
        time.sleep(.15)
    raise RuntimeError(f'no {target.name}; Fabric tail: \n'+log.read_text(errors='replace')[-8000:])
def state(delivery, expected):
    with psycopg.connect(dsn) as c:
        r=c.execute("""SELECT d.status,p.status,p.delivery_mode,i.status
            FROM copimine.artifact_pending_deliveries d
            JOIN copimine.artifact_purchases p ON p.purchase_id=d.purchase_id
            JOIN copimine.artifact_item_instances i ON i.unique_item_id=d.unique_item_id
            WHERE d.delivery_id=%s AND d.player_uuid=%s AND d.item_id=%s""",(delivery,owner,item)).fetchone()
        assert r==expected,('auth purchase pipeline status',r)
try:
    with psycopg.connect(root_dsn,autocommit=True) as dbs:
        dbs.execute(sql.SQL("CREATE DATABASE {}").format(sql.Identifier(db)))
        dbs.execute(sql.SQL("CREATE ROLE copimine_fabric_bank LOGIN PASSWORD {}").format(sql.Literal(rolepw)))
    with psycopg.connect(dsn) as c:
        for name in ['20260611_001_copimine_v4_postgres.sql','20260611_002_copimine_artifacts.sql',
                     '20261217_018_platform_bank_safety.sql','20261218_019_fabric_pickup.sql']:
            c.execute((here/'db'/name).read_text())
        c.execute("""INSERT INTO copimine.artifact_items_catalog(item_id,category,material,display_name,rarity,price_ar,updated_at)
            VALUES(%s,'TOOLS','DIAMOND_PICKAXE','Жилорез','COMMON',%s,1)""",(item,price))
    if args.pg_only:
        with psycopg.connect(dsn) as c:
            assert c.execute("SELECT price_ar FROM copimine.artifact_items_catalog WHERE item_id=%s",(item,)).fetchone()==(2,)
        print("COPIMINE_AR_LOCAL_SCHEMA_PREPARE_PASS migrations=001/002/018/019 fixture-price=2 isolatedLoopback=true",flush=True)
        sys.exit(0)
    serverjar=rt/'libraries/mojang/META-INF/versions/26.4/server-26.4.jar'
    cmd=(rt/'jdk/bin/java','-XX:ActiveProcessorCount=2','-XX:+UseSerialGC','-XX:TieredStopAtLevel=1','-Xms192m','-Xmx980m',
         '-Dcopimine.test.arPhysicalExact=true','-Dcopimine.ar.silk.noShift=true',f'-Dcopimine.ar.signals={signals}',
         '-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=9','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=9',
         f'-Dfabric.gameJarPath={serverjar}','-cp',(rt/'runtime.cp').read_text().strip(),
         'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui')
    with log.open('wb') as out:
        proc=subprocess.Popen(list(map(str,cmd)),cwd=game,env=env,stdin=subprocess.PIPE,stdout=out,stderr=out,text=True)
        try:
            wait(proc,signals/'wallet-ready',90)
            serials={str(x).strip() for x in (signals/'wallet-ready').read_text().splitlines() if str(x).strip()}
            assert len(serials)==4,serials
            with psycopg.connect(dsn) as c:
                rows=c.execute("""SELECT serial,amount,status FROM copimine.cmv4_ar_notes
                     WHERE serial=ANY(%s) ORDER BY serial""",(sorted(serials),)).fetchall()
                assert {r[0] for r in rows}==serials and all(r[1:]==(1,'SPENT') for r in rows),rows
                deposits=c.execute("SELECT count(*) FROM copimine.cmv4_bank_ledger WHERE tx_id=ANY(%s)",
                         (['deposit:'+s for s in serials],)).fetchone()
                assert deposits==(4,),deposits
                balances=c.execute("""SELECT owner_uuid,balance FROM copimine.cmv4_bank_accounts
                         WHERE owner_uuid=ANY(%s) AND currency='AR'""",([owner,other],)).fetchall()
                assert dict(balances)=={owner:3,other:1},balances
            print('COPIMINE_AR_PHYSICAL_MINING_BANK_PASS silk=4 signed1=4 spent=4 ledger=4 ordinaryDiamondIsNotAr=true bankTransfer=1 owner=3 other=1',flush=True)
            descriptor={'fixtureType':'copimine-ar-one-db-fixture-v1','dsn':dsn,'gameSchema':'copimine','economyPort':public_economy_port,
                        'economyToken':token,'minecraftUuid':owner,'minecraftName':'ArFixtureAaron','otherUuid':other,'otherName':'ArFixtureBella',
                        'itemId':item,'price':price,'receiptPath':str(signals/'checkout-ok')}
            fixture=run/'descriptor.json';priv_write(fixture,json.dumps(descriptor))
            priv_write(recent/'handshake.json',json.dumps(descriptor))
            receipt=run/'web-receipt.json'
            inner_env=db_env|{'PYTHONPATH':str(web)+os.pathsep+str(here.parent/'defense/vendor/webdeps'),'PYTHONDONTWRITEBYTECODE':'1'}
            invoke([args.python.resolve(),helper,fixture,receipt],env=inner_env,timeout=25)
            bought=json.loads(receipt.read_text())
            assert (bought['owner'],bought['itemId'],bought['price'],bought['balanceBefore'],bought['balanceAfter'])==(owner,item,price,3,1),bought
            ident=bought['deliveryId']
            assert re.fullmatch(r'[0-9a-f-]{36}',ident)
            state(ident,('PENDING','PENDING_DELIVERY','PENDING','PENDING_DELIVERY'))
            priv_write(signals/'checkout-ok',ident+'\n')
            wait(proc,signals/'full-claim-denied',36)
            state(ident,('PENDING','PENDING_DELIVERY','PENDING','PENDING_DELIVERY'))
            priv_write(signals/'full-sql-verified','1\n')
            wait(proc,signals/'claim-verified',40)
            assert proc.wait(25)==0
            assert 'AR_PHYSICAL_0149_PICKUP_PASS' in log.read_text()
            state(ident,('DELIVERED','DELIVERED','INVENTORY','ACTIVE'))
            with psycopg.connect(dsn) as c:
                purchases=c.execute("""SELECT count(*) FROM copimine.artifact_purchases
                    WHERE player_uuid=%s AND item_id=%s""",(owner,item)).fetchone()
                assert purchases==(1,),purchases
                balances=c.execute("""SELECT owner_uuid,balance FROM copimine.cmv4_bank_accounts
                    WHERE owner_uuid=ANY(%s) AND currency='AR'""",([owner,other],)).fetchall()
                assert dict(balances)=={owner:1,other:1},balances
            print(f"COPIMINE_AR_PHYSICAL_0149_FULL_PASS {ident} realBank=true sameTestDbWeb=true receiptStable=true noMoney=true owner=1 other=1 ownerArtifact=1 otherArtifact=0",flush=True)
        finally:
            if proc.poll() is None:
                try:proc.stdin.write('stop\n');proc.stdin.flush();proc.wait(12)
                except (OSError,subprocess.TimeoutExpired):proc.kill();proc.wait(5)
finally:
    (recent/'handshake.json').unlink(missing_ok=True)
    subprocess.run([pg[1],'-D',dbdata,'-w','-m','fast','stop'],env=db_env,check=False,stdout=subprocess.DEVNULL)
