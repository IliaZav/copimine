"""Website transactions over the real Fabric AR wallet; no shadow balances."""
from contextlib import contextmanager
import hashlib
import hmac
import json
import re
import secrets
from uuid import uuid4

import psycopg
from psycopg import sql

from .bridge import economy,game_id,linked,native
from .core import audit,bounded,digest,fail,millis,seconds

_PIN=re.compile(r"[0-9]{4,8}\Z")
_KEY=re.compile(r"[A-Za-z0-9_.:-]{8,96}\Z")
_SKU=re.compile(r"[a-z0-9_.-]{1,96}\Z")
_NICK=re.compile(r"[A-Za-z0-9_]{1,32}\Z")
_MAX=2**63-1
_TREASURY="PRESIDENT_BUDGET"
_CLAIM_STATES={"PENDING","DELIVERING","DELIVERED","DELIVERY_REVIEW"}
_ACTIVE_PURCHASES=("PAID","PENDING_DELIVERY","DELIVERING","DELIVERED","DELIVERY_REVIEW")
_PICKUP="Заберите покупку у прилавка лавки в игре."

@contextmanager
def _db(cfg):
    try:
        with cfg.db() as db:
            yield db
    except psycopg.Error:
        fail(503,"Хранилище банка не подтвердило операцию. Проверьте историю перед повтором.")

def _query(db,cfg,table,statement,params=()):
    return db.execute(sql.SQL(statement).format(cfg.game(table)),params)

def _exists(db,cfg,table):
    return db.execute("SELECT to_regclass(%s) IS NOT NULL AS present",
                      (cfg.game_schema+"."+table,)).fetchone()["present"]

def _lock(db,name):
    db.execute("SELECT pg_advisory_xact_lock(hashtext(%s))",(name,))

def _bounded(cfg,key,limit,window):
    try:
        bounded(cfg,key,limit,window)
    except psycopg.Error:
        fail(503,"Проверка PIN временно недоступна.")

def _pin_text(value):
    if not isinstance(value,str) or not _PIN.fullmatch(value):
        fail(400,"Введите PIN из 4–8 цифр.")
    return value

def _pin_hash(value):
    salt=secrets.token_hex(16)
    iterations=260_000
    d=hashlib.pbkdf2_hmac("sha256",value.encode(),salt.encode(),iterations).hex()
    return f"pbkdf2_sha256${iterations}${salt}${d}"

def _pin_matches(value,stored):
    """Read the established PIN formats; write only the salted PBKDF2 format."""
    if not isinstance(value,str) or not _PIN.fullmatch(value) or not isinstance(stored,str):
        return False
    if re.fullmatch(r"sha256:[a-f0-9]{64}",stored):
        return hmac.compare_digest(stored[7:],digest(value))
    m=re.fullmatch(r"pbkdf2_sha256\$([0-9]{5,6})\$([a-f0-9]{32})\$([a-f0-9]{64})",stored)
    if not m or not 10_000<=int(m[1])<=600_000:
        return False
    actual=hashlib.pbkdf2_hmac("sha256",value.encode(),m[2].encode(),int(m[1])).hex()
    return hmac.compare_digest(actual,m[3])

def _pin_row(cfg,db,uid,lock=False):
    suffix=" FOR UPDATE" if lock else ""
    row=_query(db,cfg,"bank_pin_hashes",
        "SELECT pin_hash,must_change FROM {} WHERE minecraft_uuid=%s"+suffix,(uid,)).fetchone()
    if row and row.get("pin_hash"):
        return row                     # An older mirror never overrides a configured canonical PIN.
    if not _exists(db,cfg,"bank_account_pins"):
        return None
    exists=_query(db,cfg,"cmv4_bank_accounts",
        "SELECT 1 FROM {} WHERE account_id=%s AND owner_uuid=%s AND account_type='PLAYER' AND currency='AR'",
        ("ar:"+uid,uid)).fetchone()
    if not exists:
        return None
    row=_query(db,cfg,"bank_account_pins",
        "SELECT pin_hash,must_change FROM {} WHERE account_id=%s"+suffix,("ar:"+uid,)).fetchone()
    return row if row and row.get("pin_hash") else None

def _unlocked(cfg,db,uid):
    if not _exists(db,cfg,"account_lockouts"):return
    row=_query(db,cfg,"account_lockouts","SELECT locked_until FROM {} WHERE account_id=%s",("bank-pin:"+uid,)).fetchone()
    if row:
        value=row["locked_until"]
        if value > (millis() if value>=100_000_000_000 else seconds()):
            fail(429,"PIN временно заблокирован. Попробуйте позже.")

def _check_pin(cfg,db,uid,value):
    _unlocked(cfg,db,uid)
    r=_pin_row(cfg,db,uid)
    if not r:fail(403,"Установите банковский PIN в кабинете.")
    if not _pin_matches(value,r["pin_hash"]):fail(403,"Неверный PIN.")
    if r["must_change"]:fail(403,"Сначала замените временный PIN.")

def pin_state(cfg,user):
    uid=game_id(user.get("minecraft_uuid"))
    if not uid:return {"configured":False,"temporary":False}
    with _db(cfg) as db:
        row=_pin_row(cfg,db,uid)
        return {"configured":bool(row),"temporary":bool(row and row["must_change"])}

def set_pin(cfg,user,new_pin,old_pin):
    uid=linked(user)
    value=_pin_text(new_pin)
    _bounded(cfg,"ar:pin:"+uid,12,300)
    with _db(cfg) as db:
        _lock(db,"ar-pin-change:"+uid)
        _unlocked(cfg,db,uid)
        existing=_pin_row(cfg,db,uid,True)
        if existing and not _pin_matches(old_pin,existing["pin_hash"]):
            fail(403,"Для смены укажите действующий PIN.")
        resets=_exists(db,cfg,"temporary_pin_resets")
        if existing and existing["must_change"] and resets:
            expiry=_query(db,cfg,"temporary_pin_resets", """SELECT expires_at FROM {}
                WHERE minecraft_uuid=%s AND site_account_id IN (%s,'') AND pin_hash=%s
                ORDER BY created_at DESC LIMIT 1""",(uid,user["id"],existing["pin_hash"])).fetchone()
            if not expiry or expiry["expires_at"] <= (millis() if expiry["expires_at"]>=100_000_000_000 else seconds()):
                fail(403,"Срок временного PIN истёк. Запросите новый PIN через администратора.")
        now=seconds()
        packed=_pin_hash(value)
        _query(db,cfg,"bank_pin_hashes","""INSERT INTO {} (minecraft_uuid,site_account_id,pin_hash,must_change,created_at,updated_at)
            VALUES(%s,%s,%s,0,%s,%s) ON CONFLICT(minecraft_uuid) DO UPDATE
            SET site_account_id=excluded.site_account_id,pin_hash=excluded.pin_hash,must_change=0,updated_at=excluded.updated_at""",
            (uid,user["id"],packed,now,now))
        if _exists(db,cfg,"bank_account_pins"):
            _query(db,cfg,"bank_account_pins","""INSERT INTO {} (account_id,pin_hash,must_change,created_at,updated_at,updated_by)
                VALUES(%s,%s,0,%s,%s,%s) ON CONFLICT(account_id) DO UPDATE SET pin_hash=excluded.pin_hash,must_change=0,
                updated_at=excluded.updated_at,updated_by=excluded.updated_by""",("ar:"+uid,packed,now,now,user["name"]))
        if resets:
            _query(db,cfg,"temporary_pin_resets","""UPDATE {} SET used_at=CASE WHEN used_at=0 THEN %s ELSE used_at END,
                delivery_blob='' WHERE minecraft_uuid=%s AND (used_at=0 OR delivery_blob<>'')""",(now,uid))
        audit(db,user,"bank.pin.change" if existing else "bank.pin.set",uid)
    return {"ok":True,"configured":True,"temporary":False}

def _ready(cfg):
    x=economy(cfg,"health")
    if x.get("ok") is not True or x.get("bank") is not True or x.get("currency")!="AR":
        fail(503,"Игровой банк недоступен. Операция не подтверждена.")

def _items(response,key,uid=None):
    if uid is not None and response.get("uuid")!=uid:
        fail(503,"Банк не подтвердил владельца данных.")
    values=response.get(key)
    if not isinstance(values,list) or len(values)>200 or any(not isinstance(row,dict) for row in values):
        fail(503,"Игровой банк прислал неполные данные.")
    return values

def _natural(raw,label="Данные банка"):
    if type(raw) is not int or not 0<=raw<=_MAX:fail(503,label+" недоступны.")
    return raw

def _text(raw,limit=140):
    if not isinstance(raw,str):return ""
    return " ".join(raw.split())[:limit]

def wallet(cfg,user):
    uid=linked(user)
    _ready(cfg)
    answer=economy(cfg,"balance",query={"uuid":uid})
    if answer.get("uuid")!=uid or answer.get("currency")!="AR":
        fail(503,"Банк не подтвердил владельца счёта.")
    balance=_natural(answer.get("balance"))
    entries=_items(economy(cfg,"history",query={"uuid":uid,"limit":36}),"entries",uid)
    claims=_items(economy(cfg,"claims",query={"uuid":uid}),"claims",uid)
    history=[{"txId":_text(r.get("txId"),128),"type":_text(r.get("type"),64),
              "amount":_natural(r.get("amount")),"balanceAfter":_natural(r.get("balanceAfter")),
              "counterparty":_text(r.get("counterparty"),96),"createdAt":_natural(r.get("createdAt"))}
             for r in entries]
    ids=[r.get("itemId") for r in claims]
    if any(not isinstance(s,str) or not _SKU.fullmatch(s) for s in ids):
        fail(503,"Заказы в игре требуют сверки.")
    with _db(cfg) as db:
        own=_query(db,cfg,"cmv4_bank_accounts","SELECT owner_uuid,account_type,currency,status FROM {} WHERE account_id=%s",("ar:"+uid,)).fetchone()
        if own and (own["owner_uuid"],own["account_type"],own["currency"])!=(uid,"PLAYER","AR"):
            fail(503,"Банк не подтвердил владельца счёта.")
        if not own and balance:
            fail(503,"Банк не подтвердил состояние счёта.")
        status=own["status"] if own else "ACTIVE"
        names={r["item_id"]:r["display_name"] for r in _query(db,cfg,"artifact_items_catalog",
            "SELECT item_id,display_name FROM {} WHERE item_id=ANY(%s)",(ids,)).fetchall()} if ids else {}
    orders=[]
    for r in claims:
        if r.get("status") not in _CLAIM_STATES or not _text(r.get("deliveryId")):
            fail(503,"Заказы в игре требуют сверки.")
        orders.append({"deliveryId":_text(r["deliveryId"],128),"itemId":r["itemId"],"status":r["status"],
                       "createdAt":_natural(r.get("createdAt")),"name":_text(names.get(r["itemId"])) or r["itemId"]})
    return {"balance":balance,"status":status,"history":history,"orders":orders}

def _native_catalog(cfg):
    items={}
    for row in _items(economy(cfg,"catalog"),"items"):
        item=row.get("id")
        if not isinstance(item,str) or not _SKU.fullmatch(item) or item in items:
            fail(503,"Игровой каталог требует сверки.")
        items[item]=_natural(row.get("price"),"Цены")
    return items

def _lore(raw):
    try: value=json.loads(raw)
    except (TypeError,ValueError):return ""
    if not isinstance(value,list):return ""
    return _text(" ".join(_text(x,90) for x in value[:5]),300)

# Item names/lore in the game database carry Minecraft section and ampersand colors.
# Strip their presentation metadata from plain website text, never from item IDs or prices.
_GAME_INK=re.compile(r"[§&](?:x(?:[§&][0-9a-f]){6}|#[0-9a-f]{6}|[0-9a-fk-or])",re.I)

def item_text(value,limit=220):
    return _text(_GAME_INK.sub('',value),limit) if isinstance(value,str) else ''


def catalog(cfg):
    _ready(cfg)
    prices=_native_catalog(cfg)
    if not prices:return []
    with _db(cfg) as db:
        rows=_query(db,cfg,"artifact_items_catalog","""SELECT item_id,display_name,lore_json,category,material,price_ar,enabled
            FROM {} WHERE item_id=ANY(%s)""",(list(prices),)).fetchall()
    metadata={r["item_id"]:r for r in rows}
    out=[]
    for item,price in prices.items():
        row=metadata.get(item)
        if not row or row.get("enabled") is not True or row.get("price_ar")!=price:
            fail(503,"Каталог и игровой банк ещё синхронизируются.")
        if price==0 or _text(row["category"]).upper()=="RP":continue
        out.append({"id":item,"name":item_text(row["display_name"],150) or item,"description":item_text(_lore(row["lore_json"]),400),
                    "price":price,"category":_text(row["category"],48),"material":_text(row["material"],80)})
    return out

def _valid_key(key):
    if not isinstance(key,str) or not _KEY.fullmatch(key):fail(400,"Обновите номер операции и повторите.")
    return key

def _private_key(scope,uid,key):
    return f"web-{scope}:{uid}:{digest(key)[:32]}"

def _recipient(cfg,db,nick):
    """Resolve first against game-owned identities, never against form UUIDs."""
    rows=_query(db,cfg,"cmv4_players","SELECT uuid,name FROM {} WHERE lower(name)=lower(%s) LIMIT 2",(nick,)).fetchall()
    if _exists(db,cfg,"minecraft_account_links"):
        rows+=_query(db,cfg,"minecraft_account_links","""SELECT minecraft_uuid AS uuid,minecraft_name AS name FROM {}
            WHERE upper(status) IN ('ACTIVE','LINKED') AND lower(minecraft_name)=lower(%s) LIMIT 2""",(nick,)).fetchall()
    if _exists(db,cfg,"site_accounts"):
        rows+=_query(db,cfg,"site_accounts","""SELECT minecraft_uuid AS uuid,minecraft_name AS name FROM {}
            WHERE enabled=1 AND minecraft_uuid<>'' AND lower(minecraft_name)=lower(%s) LIMIT 2""",(nick,)).fetchall()
    return _unique_recipient(rows)

def _unique_recipient(rows):
    by_uuid={}
    for row in rows:
        uid=game_id(row.get("uuid"))
        name=row.get("name")
        if not uid or not isinstance(name,str) or not _NICK.fullmatch(name):
            fail(503,"Банк не подтвердил игровую личность получателя.")
        by_uuid.setdefault(uid,name)
    if len(by_uuid)>1:fail(409,"Ник неоднозначен. Уточните имя получателя.")
    return next(iter(by_uuid.items()),None)

def _recipient_online(cfg,nick):
    data=native(cfg,"status")
    roster=data.get("onlinePlayers")
    if not isinstance(roster,list):fail(503,"Список игроков временно недоступен.")
    return _unique_recipient(r for r in roster if isinstance(r,dict) and isinstance(r.get("name"),str)
                             and r["name"].lower()==nick.lower())

def transfer(cfg,user,recipient_nick,amount,pin,key):
    uid=linked(user)
    key=_valid_key(key)
    if type(amount) is not int or not 1<=amount<=1_000_000_000:
        fail(400,"Введите целое число от 1 до 1 000 000 000 АР.")
    if not isinstance(recipient_nick,str) or not _NICK.fullmatch(recipient_nick):
        fail(400,"Проверьте ник Minecraft.")
    _pin_text(pin)
    _ready(cfg)
    _bounded(cfg,"ar:pin:"+uid,12,300)
    with _db(cfg) as db:
        _check_pin(cfg,db,uid,pin)
        p=_query(db,cfg,"cmv4_players","SELECT name FROM {} WHERE uuid=%s",(uid,)).fetchone()
        identity=_recipient(cfg,db,recipient_nick)
        sender=_text(p["name"] if p else user.get("minecraft_name"),32)
    if identity is None:identity=_recipient_online(cfg,recipient_nick)
    if identity is None:fail(404,"Игрок с этим ником ещё не найден на сервере.")
    target,name=identity
    if target==uid:fail(400,"Нельзя перевести АР самому себе.")
    result=economy(cfg,"transfer",body={"fromUuid":uid,"toUuid":target,"fromName":sender,
        "toName":name,"amount":amount,"idempotencyKey":_private_key("transfer",uid,key)})
    if result.get("ok") is not True or not _text(result.get("txId")) or result.get("amount")!=amount:
        fail(503,"Банк не подтвердил квитанцию перевода. Проверьте историю.")
    out={"ok":True,"txId":result["txId"],"amount":amount,"recipient":name,
         "idempotent":result.get("idempotent") is True,"idempotencyKey":key}
    if "balance" in result:out["balance"]=_natural(result["balance"])
    return out

def _limits(cfg,db,entry,uid,sku):
    _lock(db,"artifact-purchase-player:"+uid+":"+sku)
    supply=int(entry.get("supply_limit") or 0)
    personal=int(entry.get("per_player_limit") or 0)
    if supply>0:
        n=_query(db,cfg,"artifact_purchases","SELECT count(*) AS n FROM {} WHERE item_id=%s AND status=ANY(%s)",
                 (sku,list(_ACTIVE_PURCHASES))).fetchone()["n"]
        if n>=supply:fail(409,"Поставка этого предмета закончилась.")
    if personal>0:
        reset=None
        if _exists(db,cfg,"artifact_purchase_limit_resets"):
            reset=_query(db,cfg,"artifact_purchase_limit_resets",
                "SELECT reset_at FROM {} WHERE player_uuid=%s AND item_id=%s",(uid,sku)).fetchone()
        t=reset["reset_at"] if reset else 0
        cutoff=t if t>=100_000_000_000 else 1000*t
        n=_query(db,cfg,"artifact_purchases","""SELECT count(*) AS n FROM {} WHERE player_uuid=%s AND item_id=%s AND status=ANY(%s)
          AND (CASE WHEN created_at>=100000000000 THEN created_at ELSE created_at*1000 END)>%s""",
           (uid,sku,list(_ACTIVE_PURCHASES),cutoff)).fetchone()["n"]
        if n>=personal:fail(409,"Личный лимит этого предмета достигнут.")

def _receipt(db,user,key,fingerprint):
    db.execute("""INSERT INTO cm_site_receipts(actor_id,key,operation,fingerprint,status,created_s)
       VALUES(%s,%s,'AR_PURCHASE',%s,'PENDING',%s) ON CONFLICT DO NOTHING""",
       (user["id"],key,fingerprint,seconds()))
    r=db.execute("SELECT operation,fingerprint,status,result FROM cm_site_receipts WHERE actor_id=%s AND key=%s FOR UPDATE",
                 (user["id"],key)).fetchone()
    if r["operation"]!="AR_PURCHASE" or r["fingerprint"]!=fingerprint:
        fail(409,"Этот номер уже использован для другой покупки.")
    if r["status"]=="COMMITTED":
        try: return json.loads(r["result"])
        except (ValueError,TypeError):fail(503,"Записанная квитанция требует сверки.")
    if r["status"]!="PENDING":fail(503,"Квитанция требует сверки.")
    return None

def purchase(cfg,user,item_id,expected_price,pin,key):
    uid=linked(user)
    key=_valid_key(key)
    if not isinstance(item_id,str) or not _SKU.fullmatch(item_id):
        fail(400,"Проверьте код предмета.")
    if type(expected_price) is not int or not 1<=expected_price<=_MAX:
        fail(400,"Проверьте цену предмета.")
    _pin_text(pin)
    _ready(cfg)
    _bounded(cfg,"ar:pin:"+uid,12,300)
    fingerprint=digest(f"AR_PURCHASE:{uid}:{item_id}:{expected_price}")
    key_db=_private_key("purchase",uid,key)
    with _db(cfg) as db:
        _check_pin(cfg,db,uid,pin)
        replay=_receipt(db,user,key,fingerprint)
        if replay is not None:return {**replay,"idempotent":True}
        prices=_native_catalog(cfg)
        if item_id not in prices:fail(404,"Предмет сейчас не продаётся за АР.")
        _lock(db,"artifact-purchase-supply:"+item_id)
        entry=_query(db,cfg,"artifact_items_catalog","SELECT c.* FROM {} AS c WHERE item_id=%s FOR UPDATE",(item_id,)).fetchone()
        if not entry or entry["enabled"] is not True or _text(entry["category"]).upper()=="RP":
            fail(404,"Предмет сейчас не продаётся за АР.")
        price=entry["price_ar"]
        if price!=prices[item_id] or price!=expected_price:
            fail(409,"Цена изменилась. Обновите страницу товара.")
        _limits(cfg,db,entry,uid,item_id)
        now=millis()
        aid="ar:"+uid
        name=_text(user.get("minecraft_name"),32) or _text(user["name"],32)
        _query(db,cfg,"cmv4_bank_accounts","""INSERT INTO {} (account_id,owner_uuid,owner_name,account_type,currency,
             balance,status,version,created_at,updated_at) VALUES(%s,'','Казна CopiMine','TREASURY','AR',0,'ACTIVE',0,%s,%s)
             ON CONFLICT(account_id) DO NOTHING""",(_TREASURY,now,now))
        accounts={r["account_id"]:r for r in _query(db,cfg,"cmv4_bank_accounts","""SELECT account_id,owner_uuid,account_type,
            currency,status,balance FROM {} WHERE account_id=ANY(%s) ORDER BY account_id COLLATE "C" FOR UPDATE""",
            ([aid,_TREASURY],)).fetchall()}
        player,treasury=accounts.get(aid),accounts.get(_TREASURY)
        if not player or (player["owner_uuid"],player["account_type"],player["currency"],player["status"])!=(uid,"PLAYER","AR","ACTIVE"):
            fail(409,"Счёт игрока неактивен или ещё не пополнен.")
        if not treasury or (treasury["owner_uuid"],treasury["account_type"],treasury["currency"],treasury["status"])!=("","TREASURY","AR","ACTIVE"):
            fail(503,"Казна временно недоступна. АР не списаны.")
        if player["balance"]<price:fail(409,"На счёте недостаточно АР.")
        after=player["balance"]-price
        income=treasury["balance"]+price
        if income>_MAX:fail(503,"Казна временно недоступна. АР не списаны.")
        for owner,value in ((aid,after),(_TREASURY,income)):
            if _query(db,cfg,"cmv4_bank_accounts","""UPDATE {} SET balance=%s,version=version+1,updated_at=%s
                 WHERE account_id=%s AND currency='AR' AND status='ACTIVE'""",(value,now,owner)).rowcount!=1:
                fail(409,"Состояние счёта изменилось. Повторите проверку.")
        pid,instance,delivery=(str(uuid4()) for _ in range(3))
        tx="web-ar:"+pid
        note=json.dumps({"itemId":item_id,"purchaseId":pid,"source":"website"},ensure_ascii=False)
        _query(db,cfg,"cmv4_bank_transfers","""INSERT INTO {} (tx_id,from_account_id,to_account_id,amount,currency,status,
            idempotency_key,created_at,actor,details) VALUES(%s,%s,%s,%s,'AR','COMMITTED',%s,%s,%s,%s)""",
            (tx,aid,_TREASURY,price,key_db,now,name,note))
        for suffix,account,counter,owner,total in (("out",aid,_TREASURY,uid,after),("in",_TREASURY,aid,"",income)):
            _query(db,cfg,"cmv4_bank_ledger","""INSERT INTO {} (tx_id,account_id,counterparty_account_id,player_uuid,tx_type,
              amount,balance_after,idempotency_key,status,created_at,actor,details)
              VALUES(%s,%s,%s,%s,'AR_SHOP_PURCHASE',%s,%s,%s,'COMMITTED',%s,%s,%s)""",
              (tx+":"+suffix,account,counter,owner,price,total,key_db+":"+suffix,now,name,note))
        _query(db,cfg,"artifact_purchases","""INSERT INTO {} (purchase_id,unique_item_id,player_uuid,player_name,item_id,
           shop_id,price_ar,bank_tx_id,idempotency_key,status,delivery_mode,created_at,updated_at)
           VALUES(%s,%s,%s,%s,%s,'site-shop',%s,%s,%s,'PENDING_DELIVERY','PENDING',%s,%s)""",
           (pid,instance,uid,name,item_id,price,tx,key_db,now,now))
        _query(db,cfg,"artifact_item_instances","""INSERT INTO {} (unique_item_id,item_id,owner_uuid,purchase_id,status,repaired_count,created_at,updated_at)
           VALUES(%s,%s,%s,%s,'PENDING_DELIVERY',0,%s,%s)""",(instance,item_id,uid,pid,now,now))
        _query(db,cfg,"artifact_pending_deliveries","""INSERT INTO {} (delivery_id,purchase_id,unique_item_id,player_uuid,item_id,status,created_at,updated_at)
           VALUES(%s,%s,%s,%s,%s,'PENDING',%s,%s)""",(delivery,pid,instance,uid,item_id,now,now))
        if _exists(db,cfg,"artifact_revenue_payouts"):
            _query(db,cfg,"artifact_revenue_payouts","""INSERT INTO {} (purchase_id,president_uuid,president_name,recipient_account_id,
             buyer_uuid,buyer_name,item_id,shop_id,amount_ar,status,bank_tx_id,idempotency_key,last_error,created_at,updated_at)
             VALUES(%s,'','Казна CopiMine',%s,%s,%s,%s,'site-shop',%s,'CREDITED',%s,%s,'',%s,%s)""",
             (pid,_TREASURY,uid,name,item_id,price,tx,"artifact-president-budget-"+pid,now,now))
        result={"ok":True,"purchaseId":pid,"deliveryId":delivery,"uniqueItemId":instance,"itemId":item_id,
                "price":price,"balanceAfter":after,"status":"PENDING_DELIVERY","idempotent":False,
                "idempotencyKey":key,"pickupHint":_PICKUP}
        db.execute("""UPDATE cm_site_receipts SET status='COMMITTED',result=%s
            WHERE actor_id=%s AND key=%s""",(json.dumps(result,ensure_ascii=False),user["id"],key))
        audit(db,user,"bank.purchase",pid,details={"item":item_id,"price":price,"delivery":delivery})
        return result
