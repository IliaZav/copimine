"""AR route-to-transaction contract. Import exact Black sources, no live fixtures."""
from dataclasses import replace
import hashlib
from fastapi.testclient import TestClient
from test_bank import pg, A, A_USER, PIN
from web import account,bank
from web.app import create_app

PICKUP="Лавка у спавна (X −3, Y 64, Z 20)"
BANK="Банк у спавна (X −4, Y 64, Z 20)"

def test_AR_closed_not_debited_then_owner_checkout_is_single(pg,monkeypatch):
    cfg,_=pg
    buyer={**A_USER,"role":"player","csrf":"qa-only-csrf","email":"player@example.invalid"}
    monkeypatch.setattr(account,"current",lambda c,cookie:buyer.copy() if cookie=="qa-ar-session" else None)
    bank.set_pin(cfg,buyer,PIN,"")
    params=dict(csrf=buyer["csrf"],item_id="pickaxe",expected_price="3",pin=PIN,
                key=hashlib.sha256(b"ar-checkout-test-only").hexdigest()[:32])
    headers={"Origin":cfg.origin}
    with TestClient(create_app(cfg),base_url=cfg.origin) as c:
        c.cookies.set(account.COOKIE,"qa-ar-session")
        view=c.get("/shop/pickaxe")
        assert view.status_code==200 and "Покупка пока закрыта" in view.text and '/action/purchase' not in view.text
        denied=c.post("/action/purchase",data=params,headers=headers,follow_redirects=False)
        assert denied.status_code==503 and "Списание не выполнялось" in denied.text
    with cfg.db() as db:
        assert db.execute("SELECT balance FROM cmv4_bank_accounts WHERE owner_uuid=%s",(A,)).fetchone()["balance"]==10
        assert db.execute("SELECT count(*) AS n FROM cm_site_receipts").fetchone()["n"]==0
        assert db.execute("SELECT count(*) AS n FROM artifact_pending_deliveries").fetchone()["n"]==0

    active=replace(cfg,ar_pickup_label=PICKUP,ar_bank_label=BANK,legacy_cm_url="/donate")
    with TestClient(create_app(active),base_url=cfg.origin) as c:
        c.cookies.set(account.COOKIE,"qa-ar-session")
        item=c.get("/shop/pickaxe")
        assert item.status_code==200 and PICKUP in item.text and "/action/purchase" in item.text
        bad=c.post("/action/purchase",data={**params,"csrf":"wrong"},headers=headers,follow_redirects=False)
        assert bad.status_code==403
        for _ in range(2):
            r=c.post("/action/purchase",data=params,headers=headers,follow_redirects=False)
            assert r.status_code==303 and r.headers["location"]=="/account/orders?done=purchase"
        page=c.get("/account/orders?done=purchase")
        assert page.status_code==200 and PICKUP in page.text and "Второй раз платить не нужно" in page.text
    with active.db() as db:
        assert db.execute("SELECT balance FROM cmv4_bank_accounts WHERE owner_uuid=%s",(A,)).fetchone()["balance"]==7
        assert db.execute("SELECT count(*) AS n FROM cmv4_bank_ledger").fetchone()["n"]==2
        assert db.execute("SELECT count(*) AS n FROM cm_site_receipts WHERE operation='AR_PURCHASE' AND status='COMMITTED'").fetchone()["n"]==1
        assert db.execute("SELECT player_uuid,status FROM artifact_pending_deliveries").fetchall()==[dict(player_uuid=A,status="PENDING")]
