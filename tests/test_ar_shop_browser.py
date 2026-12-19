"""Headless browser against the real bundle and same-origin local FastAPI test app."""
from pathlib import Path
from urllib.parse import urlsplit

import pytest

from backend import domain
from backend.app import create_app
from backend.config import Settings
from test_auth import login
from test_ar_shop_routes import Game


def test_ar_pickup_buyer_view(tmp_path, monkeypatch):
    from fastapi.testclient import TestClient
    playwright = pytest.importorskip("playwright.sync_api")
    import os
    executable = os.environ.get("TEST_CHROMIUM_PATH")
    if not executable or not Path(executable).is_file():
        pytest.skip("Set TEST_CHROMIUM_PATH to an installed headless Chromium/Edge")
    private = tmp_path / "synthetic-only"
    private.mkdir()
    (private / "admin-actions.json").write_text('{"actions":[]}',encoding="utf-8")
    settings = Settings(database_url="sqlite:///" + str(tmp_path / "site.sqlite"),
                        secret_key="test-signing-key-only" * 4, public_url="http://testserver",
                        secure_cookies=False, bootstrap_owner="TestOwner",
                        bootstrap_password="This-is-only-a-test-owner-password-2026",
                        private=private, game_root=tmp_path / "game", map_root=tmp_path / "maps")
    app = create_app(settings)
    fake = Game()
    async def offline_skin(_urls):
        return None, None
    async def source_skin(name, source):
        assert name == "TestOwner" and source == "ely"
        return "ely", {"slim": False, "url": "https://example.invalid/synthetic.png"}
    async def texture(url):
        assert url == "https://example.invalid/synthetic.png"
        return (Path(__file__).parents[1] / "frontend/assets/skins/steve.png").read_bytes()
    monkeypatch.setattr(domain, "_skin_fetch", offline_skin)
    monkeypatch.setattr(domain, "_find_skin", source_skin)
    monkeypatch.setattr(domain, "_download_texture", texture)
    def synthetic_wallet(user):
        orders = fake.shop_account(user)
        return {"account":{"balance":orders["balance"]},"ledger":[],"pin":{"set":True}}
    monkeypatch.setattr(app.state.game, "wallet", synthetic_wallet)
    monkeypatch.setattr(domain, "player_balances", lambda _db, _players: {})
    monkeypatch.setattr(app.state.game, "shop_account", fake.shop_account)
    monkeypatch.setattr(app.state.game, "checkout", fake.checkout)
    offer={"id":"test-item","name":"Тестовая кирка","currency":"AR","price":80,"enabled":True,
           "visibility":"public","category":"Инструменты","description":"Предмет тестового стенда.","image":"assets/craft/copimine_miner_pickaxe.png"}
    monkeypatch.setattr(app.state.game, "catalog", lambda *args, **kw: [offer])
    with TestClient(app, raise_server_exceptions=False) as client:
        session = login(client)
        owner = "81155351-831e-4efb-99d8-587258b74389"
        with app.state.database.transaction() as db:
            db.execute("UPDATE cm_site_users SET minecraft_name=%s,minecraft_uuid=%s WHERE id=%s",
                       ("TestOwner", owner, session["user"]["id"]))
        def route(r):
            u=urlsplit(r.request.url)
            if u.netloc!="testserver":
                return r.abort()
            response=client.request(r.request.method,u.path+("?" + u.query if u.query else ""),
                                    headers=r.request.headers, content=r.request.post_data_buffer)
            r.fulfill(status=response.status_code, body=response.content,
                      content_type=response.headers.get("content-type","application/octet-stream"))
        with playwright.sync_playwright() as pw:
            browser=pw.chromium.launch(executable_path=executable,headless=True)
            page=browser.new_page(viewport={"width":390,"height":844})
            page.route("**/*",route)
            page.clock.install()
            page.goto("http://testserver/#account/orders")
            section=page.get_by_role("region",name="Заказы за АР")
            section.get_by_text("500 AR",exact=True).wait_for(timeout=12000)
            playwright.expect(section).to_contain_text("Прилавок лавки → «Выдача»")
            playwright.expect(section).to_contain_text("Prism Launcher")
            playwright.expect(section).not_to_contain_text("/cmshop")
            # Exercise the actual browser checkout form/route using only a synthetic cart.
            page.evaluate("""() => {
                if (!CM.state.catalog.some(item=>item.id==='test-item')) CM.state.catalog.push({id:'test-item',name:'Тестовая кирка',currency:'AR',price:80});
                CM.state.cart=[{id:'test-item',qty:1}];
                CM.handlers.checkout();
            }""")
            checkout=page.get_by_role("dialog").filter(has=page.locator('form[data-form="production-checkout"]'))
            playwright.expect(checkout).to_contain_text("прилавок лавки → «Выдача»")
            playwright.expect(checkout).not_to_contain_text("/cmshop")
            page.locator('form[data-form="production-checkout"] input[name="pin"]').fill("1234")
            page.locator('form[data-form="production-checkout"]').get_by_role("button",name="Купить").click()
            section.get_by_text("420 AR",exact=True).wait_for(timeout=12000)
            section.get_by_text("Ожидает выдачи",exact=True).wait_for(timeout=12000)
            assert fake.charges[owner]==80
            # A separate game confirmation changes the authoritative order. No
            # clicks, reloads or page navigation may be required to see it.
            order=next(iter(fake.orders[owner].values()))
            order.update(status="DELIVERED", deliveryStatus="DELIVERED", claimable=False)
            page.clock.fast_forward(15_500)
            section.get_by_text("Выдано",exact=True).wait_for(timeout=12000)
            assert fake.charges[owner]==80
            shots=os.environ.get("COPIMINE_QA_SHOTS")
            if shots:
                dest=Path(shots); dest.mkdir(parents=True,exist_ok=True)
                page.screenshot(path=str(dest/"05-orders-mobile.png"),full_page=True,animations="disabled")
                page.set_viewport_size({"width":1440,"height":975})
                page.screenshot(path=str(dest/"04-orders.png"),full_page=True,animations="disabled")
                for route_hash, selector, name in (
                    ("account","[data-cm-view=account]","02-account"),
                    ("account/bank?tab=overview",".bank-switch","03-bank"),
                    ("shop","body[data-surface=shop]","06-shop"),
                ):
                    page.goto("http://testserver/#"+route_hash)
                    page.locator(selector).first.wait_for(timeout=12000)
                    page.screenshot(path=str(dest/(name+".png")),full_page=True,animations="disabled")
            page.goto("http://testserver/#settings/profile?section=skin")
            panel=page.locator("#cm72-skin-settings")
            panel.get_by_text("Подтянуть скин по нику",exact=True).click()
            panel.locator("select[name=source]").select_option("ely")
            panel.get_by_role("button",name="Подтянуть скин",exact=True).click()
            panel.get_by_text("Свой скин сохранён.",exact=False).wait_for(timeout=12000)
            assert client.get("/api/v6/account/skin").json()["skin"]["uuid"]==owner
            if shots:
                page.screenshot(path=str(dest/"07-skin.png"),full_page=True,animations="disabled")
                with TestClient(app, raise_server_exceptions=False) as guest:
                    def guest_route(r):
                        u=urlsplit(r.request.url)
                        if u.netloc!="testserver":
                            return r.abort()
                        response=guest.request(r.request.method,u.path+("?" + u.query if u.query else ""),
                                               headers=r.request.headers, content=r.request.post_data_buffer)
                        r.fulfill(status=response.status_code, body=response.content,
                                  content_type=response.headers.get("content-type","application/octet-stream"))
                    login_page=browser.new_page(viewport={"width":1440,"height":975})
                    login_page.route("**/*",guest_route)
                    login_page.goto("http://testserver/#auth/login")
                    login_page.get_by_role("heading",name="Вход в CopiMine").wait_for(timeout=12000)
                    login_page.screenshot(path=str(dest/"01-login.png"),full_page=True,animations="disabled")
            browser.close()
