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
    monkeypatch.setattr(domain, "player_balances", lambda _db, _players: {})
    monkeypatch.setattr(app.state.game, "shop_account", fake.shop_account)
    monkeypatch.setattr(app.state.game, "checkout", fake.checkout)
    monkeypatch.setattr(app.state.game, "catalog", lambda *args, **kw: [])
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
            page.goto("http://testserver/#account")
            section=page.get_by_role("region",name="Игровая лавка")
            section.get_by_text("Баланс: 500 AR",exact=False).wait_for(timeout=12000)
            # Exercise the actual browser checkout form/route using only a synthetic cart.
            page.evaluate("""() => {
                CM.state.catalog.push({id:'test-item',name:'Test item',currency:'AR',price:80});
                CM.state.cart=[{id:'test-item',qty:1}];
                CM.handlers.checkout();
            }""")
            page.locator('form[data-form="production-checkout"] input[name="pin"]').fill("1234")
            page.locator('form[data-form="production-checkout"]').get_by_role("button",name="Купить").click()
            section.get_by_text("Баланс: 420 AR",exact=False).wait_for(timeout=12000)
            section.get_by_text("Ожидает выдачи",exact=True).wait_for(timeout=12000)
            assert fake.charges[owner]==80
            browser.close()
