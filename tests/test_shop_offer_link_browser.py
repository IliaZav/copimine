"""Public AR product links, using the exact shop bundle and purely synthetic offers."""
import os
import re
import socket
import threading
import time
from contextlib import contextmanager
from pathlib import Path
from urllib.parse import urlsplit

import pytest
import uvicorn

from backend.app import create_app
from backend.config import Settings

SKU = "copimine_miner_pickaxe"
SAME = {"id":SKU,"name":"Кирка старателя","description":"Добывает руду в жиле.",
        "category":"Инструменты","material":"minecraft:diamond_pickaxe","currency":"AR",
        "price":24,"cooldown":5,"enabled":True,"visibility":"public",
        "image":"assets/craft/copimine_miner_pickaxe.png"}

@contextmanager
def local_site(app, sock):
    server = uvicorn.Server(uvicorn.Config(app,log_level="error",access_log=False))
    worker = threading.Thread(target=server.run,kwargs={"sockets":[sock]},daemon=True)
    worker.start()
    try:
        until=time.monotonic()+15
        while not server.started and worker.is_alive() and time.monotonic()<until:
            time.sleep(.025)
        assert server.started
        yield
    finally:
        server.should_exit=True
        worker.join(timeout=10)
        sock.close()
        assert not worker.is_alive()


@pytest.mark.parametrize("viewport", [{"width":1280,"height":890},{"width":390,"height":844}])
def test_native_offer_link_and_manual_details(tmp_path, monkeypatch, viewport):
    api = pytest.importorskip("playwright.sync_api")
    chrome=os.environ.get("TEST_CHROMIUM_PATH")
    if not chrome or not Path(chrome).is_file():
        pytest.skip("Set TEST_CHROMIUM_PATH to an installed headless Chromium/Edge")
    private=tmp_path/"synthetic"
    private.mkdir()
    (private/"admin-actions.json").write_text('{"actions":[]}',encoding="utf-8")
    sock=socket.socket()
    sock.bind(("127.0.0.1",0))
    origin="http://127.0.0.1:"+str(sock.getsockname()[1])
    app=create_app(Settings(database_url="sqlite:///"+str(tmp_path/"site.sqlite"),
        secret_key="fixture-public-no-secret-"*4,public_url=origin,
        secure_cookies=False,bootstrap_owner="FixtureOwner",
        bootstrap_password="Test-only-1-password-2026",private=private,
        game_root=tmp_path/"game",map_root=tmp_path/"maps"))
    monkeypatch.setattr(app.state.game,"catalog",lambda *a,**kw:[dict(SAME)])
    calls=[]
    with local_site(app,sock), api.sync_playwright() as pw:
        browser=pw.chromium.launch(executable_path=chrome,headless=True)
        page=browser.new_page(viewport=viewport)
        page.set_default_timeout(14000)
        errors=[]
        page.on("pageerror",lambda e: errors.append(str(e)))
        page.on("request", lambda r: calls.append((r.method,urlsplit(r.url).path)))
        page.route(re.compile(r"^https?://(?!"+re.escape(urlsplit(origin).netloc+"/")+")"),lambda r:r.abort())
        page.goto(origin+"/?catalog_item="+SKU+"#shop",wait_until="domcontentloaded",timeout=30000)
        panel=page.get_by_role("dialog",name="Кирка старателя")
        panel.wait_for(timeout=14000)
        assert panel.locator(".cm-ar-product-layout").count()==1
        panel.get_by_text("24 AR",exact=True).wait_for()
        pickup=panel.locator(".cm-ar-product-pickup")
        api.expect(pickup).to_contain_text("прилавок лавки → «Выдача»")
        api.expect(pickup).to_contain_text("Prism Launcher")
        api.expect(pickup).not_to_contain_text("/cmshop")
        api.expect(page.locator(".cm-shop-ledger")).to_contain_text("банковский терминал")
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
        page.goto(origin+"/?catalog_item=missing_item#shop",wait_until="domcontentloaded",timeout=30000)
        note=page.locator("#cm-offer-link-unavailable")
        api.expect(note).to_have_text("Этого товара сейчас нет в витрине.",timeout=14000)
        api.expect(note).to_be_visible()
        assert page.get_by_role("dialog").count()==0
        assert not any(m=="POST" and ("checkout" in path or "payment" in path) for m,path in calls)
        assert not errors,errors
        browser.close()
