"""Public AR product links, using the exact shop bundle and purely synthetic offers."""
import os
from pathlib import Path
from urllib.parse import urlsplit

import pytest
from fastapi.testclient import TestClient

from backend.app import create_app
from backend.config import Settings

SKU = "copimine_miner_pickaxe"
SAME = {"id":SKU,"name":"Кирка старателя","description":"Добывает руду в жиле.",
        "category":"Инструменты","material":"minecraft:diamond_pickaxe","currency":"AR",
        "price":24,"cooldown":5,"enabled":True,"visibility":"public",
        "image":"assets/craft/copimine_miner_pickaxe.png"}

@pytest.mark.parametrize("viewport", [{"width":1280,"height":890},{"width":390,"height":844}])
def test_native_offer_link_and_manual_details(tmp_path, monkeypatch, viewport):
    api = pytest.importorskip("playwright.sync_api")
    chrome=os.environ.get("TEST_CHROMIUM_PATH")
    if not chrome or not Path(chrome).is_file():
        pytest.skip("Set TEST_CHROMIUM_PATH to an installed headless Chromium/Edge")
    private=tmp_path/"synthetic"
    private.mkdir()
    (private/"admin-actions.json").write_text('{"actions":[]}',encoding="utf-8")
    app=create_app(Settings(database_url="sqlite:///"+str(tmp_path/"site.sqlite"),
        secret_key="fixture-public-no-secret-"*4,public_url="http://testserver",
        secure_cookies=False,bootstrap_owner="FixtureOwner",
        bootstrap_password="Test-only-1-password-2026",private=private,
        game_root=tmp_path/"game",map_root=tmp_path/"maps"))
    monkeypatch.setattr(app.state.game,"catalog",lambda *a,**kw:[dict(SAME)])
    calls=[]
    with TestClient(app,raise_server_exceptions=False) as http, api.sync_playwright() as pw:
        browser=pw.chromium.launch(executable_path=chrome,headless=True)
        page=browser.new_page(viewport=viewport)
        page.set_default_timeout(14000)
        errors=[]
        page.on("pageerror",lambda e: errors.append(str(e)))
        def route(r):
            u=urlsplit(r.request.url)
            if u.netloc!="testserver":
                return r.abort()
            calls.append((r.request.method,u.path))
            out=http.request(r.request.method,u.path+("?" + u.query if u.query else ""),
                             headers=r.request.headers,content=r.request.post_data_buffer)
            r.fulfill(status=out.status_code,body=out.content,
                      content_type=out.headers.get("content-type","application/octet-stream"))
        page.route("**/*",route)
        page.goto("http://testserver/?catalog_item="+SKU+"#shop")
        panel=page.get_by_role("dialog",name="Кирка старателя")
        panel.wait_for(timeout=14000)
        assert panel.locator(".cm-ar-product-layout").count()==1
        panel.get_by_text("24 AR",exact=True).wait_for()
        panel.get_by_text("/cmshop",exact=True).wait_for()
        assert panel.get_by_role("button",name="В корзину",exact=True).is_visible()
        assert "catalog_item" not in urlsplit(page.url).query
        dimensions=panel.bounding_box()
        assert dimensions and dimensions["width"]<=viewport["width"] and dimensions["x"]>=0
        if directory := os.environ.get("COPIMINE_OFFER_SHOTS"):
            p=Path(directory); p.mkdir(parents=True,exist_ok=True)
            page.screenshot(path=str(p/f"offer-card-{viewport['width']}.png"),animations="disabled")
        page.keyboard.press("Escape")
        panel.wait_for(state="hidden")
        opener=page.get_by_role("button",name="Свойства Кирка старателя",exact=True)
        api.expect(opener).to_be_focused()
        opener.click()
        panel.wait_for()
        panel.get_by_role("button",name="В корзину",exact=True).click()
        panel.get_by_role("group",name="Количество в корзине").wait_for()
        assert panel.locator("[data-cart-control] output").inner_text()=="1"
        assert panel.evaluate("dialog => dialog.contains(document.activeElement)")
        panel.get_by_role("button",name="Закрыть окно").click()
        panel.wait_for(state="hidden")
        page.goto("http://testserver/?catalog_item=missing_item#shop")
        note=page.locator("#cm-offer-link-unavailable")
        api.expect(note).to_have_text("Этого товара сейчас нет в витрине.")
        api.expect(note).to_be_visible()
        assert page.get_by_role("dialog").count()==0
        assert not any(m=="POST" and ("checkout" in path or "payment" in path) for m,path in calls)
        assert not errors,errors
        browser.close()
