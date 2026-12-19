"""Two real browser sessions against FastAPI; synthetic-only typed Fabric HTTP bridge."""
import contextlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import secrets
import socket
import threading
import time

import httpx
import pytest
import uvicorn

from backend import domain
from backend.app import create_app
from backend.auth import create_user
from backend.config import Settings

TARGET = "d7089c71-0645-4ae3-bd3b-81fb635496ca"
OTHER = "bc9507ea-ef34-4f2a-8c85-ed4d95f8dc6c"
OWN_PASS = "Test-only-admin-live-password-2026"
LIVE = "/api/v6/admin/live"


@contextlib.contextmanager
def local_site(tmp_path, monkeypatch):
    from backend import admin_live
    token = secrets.token_hex(24)
    calls, state = [], {"tps": 19.8, "mspt": 29.4, "wave": 5}

    class Bridge(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def send_json(self, status, value):
            data = json.dumps(value).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            if self.path != "/api/v1/site/status" or self.headers.get("Authorization") != "Bearer " + token:
                return self.send_json(403, {"ok": False})
            self.send_json(200, {"ok": True, "data": {"platform": "Fabric", "version": "26.4",
                "build": "0.13.9+26.4", "players": 2, "maxPlayers": 40, "tps": state["tps"], "mspt": state["mspt"],
                "actions": ["heal", "feed", "kick"], "onlinePlayers": [{"name": "AuditRaven", "uuid": TARGET,
                    "private": "never-expose"}, {"name": "AuditFinch", "uuid": OTHER}],
                "event": {"active": True, "phase": "WAVE_" + str(state["wave"]), "wave": state["wave"]}}})

        def do_POST(self):
            if self.path != "/api/v1/site/action" or self.headers.get("Authorization") != "Bearer " + token:
                return self.send_json(403, {"ok": False})
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            calls.append(body)
            time.sleep(1.45)  # Deliberately allow an observer to verify pending→confirmed.
            if body["operation"] == "feed":
                return self.send_json(409, {"ok": False, "code": "player_offline", "private": "never-expose"})
            return self.send_json(200, {"ok": True, "data": {"private": "never-expose"}})

    with ThreadingHTTPServer(("127.0.0.1", 0), Bridge) as fake, socket.socket() as sock:
        bridge_thread = threading.Thread(target=fake.serve_forever, daemon=True)
        bridge_thread.start()
        sock.bind(("127.0.0.1", 0))
        url = f"http://127.0.0.1:{sock.getsockname()[1]}"
        monkeypatch.setenv("COPIMINE_SITE_RUNTIME", "fabric")
        monkeypatch.setenv("COPIMINE_SITE_BRIDGE_PORT", str(fake.server_port))
        monkeypatch.setenv("COPIMINE_SITE_BRIDGE_TOKEN", token)
        monkeypatch.setattr(admin_live, "SAMPLE_SECONDS", .14)
        monkeypatch.setattr(admin_live, "HEARTBEAT_SECONDS", .6)
        monkeypatch.setattr(admin_live, "LEASE_SECONDS", 12)
        private = tmp_path / "private"
        private.mkdir()
        (private / "admin-actions.json").write_text('{"actions":[]}')
        config = Settings(database_url="sqlite:///" + str(tmp_path / "test.sqlite3"), secret_key=secrets.token_urlsafe(64),
                          public_url=url, secure_cookies=False, bootstrap_owner="AuditOperator",
                          bootstrap_password=OWN_PASS, private=private, game_root=tmp_path / "game",
                          map_root=tmp_path / "maps")
        app = create_app(config)
        monkeypatch.setattr(app.state.game, "catalog", lambda *a, **k: [])
        monkeypatch.setattr(domain, "player_balances", lambda *_: {})
        runner = uvicorn.Server(uvicorn.Config(app, lifespan="on", log_level="error"))
        thread = threading.Thread(target=runner.run, kwargs={"sockets": [sock]}, daemon=True)
        thread.start()
        try:
            until = time.monotonic() + 10
            while not runner.started and thread.is_alive() and time.monotonic() < until:
                time.sleep(.03)
            assert runner.started
            create_user(app.state.database, "AuditRegular", OWN_PASS)
            yield url, app, calls, state
        finally:
            runner.should_exit = True
            thread.join(12)
            fake.shutdown()


def login_http(client, origin, name="AuditOperator"):
    prefix = "" if getattr(client, "base_url", None) else origin
    info = client.get(prefix + "/api/v6/session").json()
    response = client.post(prefix + "/api/v6/auth/login", headers={"Origin": origin, "X-CSRF-Token": info["csrf"]},
                           **({"json": {"name": name, "password": OWN_PASS}} if isinstance(client,httpx.Client)
                              else {"data": {"name": name, "password": OWN_PASS}}))
    code = response.status_code if isinstance(client,httpx.Client) else response.status
    assert code == 200
    return client.get(prefix + "/api/v6/session").json()


def test_auth_audit_and_no_redispatch(tmp_path, monkeypatch):
    with local_site(tmp_path, monkeypatch) as (url, app, calls, _), httpx.Client(base_url=url, trust_env=False) as c:
        assert c.get(LIVE).status_code == 401
        player = login_http(c, url, "AuditRegular")
        assert c.get(LIVE).status_code == 403
        assert c.post(LIVE + "/actions", headers={"Origin": url, "X-CSRF-Token": player["csrf"]}, json={}).status_code == 403
        session = login_http(c, url)
        headers = {"Origin": url, "X-CSRF-Token": session["csrf"]}
        assert c.get(LIVE, headers={"Origin": "https://not-copimine.invalid"}).status_code == 403
        body = {"action": "heal", "player": TARGET, "key": "a" * 32, "reason": "Synthetic test"}
        assert c.post(LIVE + "/actions", json=body).status_code == 403
        assert c.post(LIVE + "/actions", headers=headers, json={**body, "action": "ban"}).status_code == 400
        assert c.post(LIVE + "/actions", headers=headers, json={**body, "action": "kick"}).status_code == 400
        good = c.post(LIVE + "/actions", headers=headers, json=body)
        assert good.json()["action"]["status"] == "done", good.text
        assert c.post(LIVE + "/actions", headers=headers, json=body).json() == good.json()
        assert c.post(LIVE + "/actions", headers=headers, json={**body, "reason": "Different payload"}).status_code == 409
        failed = c.post(LIVE + "/actions", headers=headers, json={**body, "action": "feed", "key": "b" * 32})
        assert failed.json()["action"]["status"] == "error"
        assert failed.json()["action"]["code"] == "player_offline"
        assert "never-expose" not in good.text + failed.text
        assert [x["operation"] for x in calls] == ["heal", "feed"]
        with app.state.database.transaction() as con:
            audit = con.execute("SELECT action,target FROM cm_site_audit WHERE action IN ('game.heal','game.feed.error') ORDER BY action").fetchall()
        assert [(a["action"], a["target"]) for a in audit] == [("game.feed.error", "AuditRaven"), ("game.heal", "AuditRaven")]


def test_admin_live_requires_json_object(tmp_path, monkeypatch):
    with local_site(tmp_path, monkeypatch) as (url, _, calls, _), httpx.Client(base_url=url, trust_env=False) as c:
        session = login_http(c, url)
        headers = {"Origin": url, "X-CSRF-Token": session["csrf"], "Content-Type": "application/json"}
        responses = [c.post(LIVE + "/actions", headers=headers, content=body) for body in (b"[]", b"null", b"{", b"")]
        assert [response.status_code for response in responses] == [422] * 4
        assert {response.json()["error"]["code"] for response in responses} == {"invalid_json"}
        assert calls == []


def test_two_live_browser_sessions_and_screenshots(tmp_path, monkeypatch):
    pw = pytest.importorskip("playwright.sync_api")
    browser_path = os.environ.get("TEST_CHROMIUM_PATH")
    if not browser_path or not Path(browser_path).is_file():
        pytest.skip("Set TEST_CHROMIUM_PATH to an installed headless Chromium")
    with local_site(tmp_path, monkeypatch) as (url, app, calls, state), pw.sync_playwright() as p:
        browser = p.chromium.launch(executable_path=browser_path, headless=True, args=["--no-sandbox"])
        windows = [browser.new_context(viewport=size, reduced_motion="reduce") for size in ({"width": 1440, "height": 990}, {"width": 390, "height": 844})]
        pages, received, errors = [], [], []
        for context in windows:
            session = login_http(context.request, url)
            page = context.new_page()
            page.on("pageerror", lambda exc: errors.append(str(exc)))
            page.on("response", lambda r: received.append(r.status) if r.url.endswith(LIVE) else None)
            # Refuse unrelated network resources; this test backend uses only loopback.
            page.route("**/*", lambda route: route.continue_() if route.request.url.startswith(url + "/") else route.abort())
            page.goto(url + "/#admin/overview", wait_until="domcontentloaded")
            pw.expect(page.locator("#cm-live-operations")).to_be_visible(timeout=15000)
            live = page.locator("#cm-live-operations")
            pw.expect(live.locator('[data-live="connection"]')).to_have_text("В реальном времени", timeout=15000)
            pw.expect(live.locator('[data-live="online"]')).to_have_text("2 / 40")
            pages.append((page, live, session))
        assert windows[0].cookies() != windows[1].cookies()
        state.update(tps=18.45, wave=6)
        for page, live, _ in pages:
            pw.expect(live.locator('[data-live="event"]')).to_have_text("Волна 6", timeout=13000)
            pw.expect(live.locator('[data-live="tps"]')).to_have_text("18,45")
        first, panel, _ = pages[0]
        second, observer, second_session = pages[1]
        panel.get_by_label("Игрок в игре").select_option(TARGET)
        panel.get_by_label("Действие в игре").select_option("heal")
        panel.get_by_placeholder("Коротко для журнала").fill("Проверка обслуживания")
        second.evaluate("""() => {
            window.fixtureObservedPending = false;
            new MutationObserver(() => {
              if (document.querySelector('#cm-live-operations [data-status=pending]'))
                window.fixtureObservedPending = true;
            }).observe(document.body, {subtree:true, childList:true});
        }""")
        panel.get_by_role("button", name="Отправить в игру").click()
        second.wait_for_function("() => window.fixtureObservedPending === true", timeout=6000)
        pw.expect(observer.get_by_text("Выполнено", exact=True)).to_be_visible(timeout=7000)
        pw.expect(panel.get_by_text("Выполнено", exact=True)).to_be_visible()
        panel.get_by_label("Действие в игре").select_option("feed")
        panel.get_by_placeholder("Коротко для журнала").fill("Проверка отказа")
        panel.get_by_role("button", name="Отправить в игру").click()
        pw.expect(observer.get_by_text("Отклонено", exact=True)).to_be_visible()
        pw.expect(observer.get_by_text("Игрок вышел с сервера.")).to_be_visible()
        assert [x["operation"] for x in calls] == ["heal", "feed"]
        assert len(received) >= 2 and all(r == 200 for r in received)
        for page, live, _ in pages:
            assert page.title() and "/#admin/overview" in page.url
            assert not page.locator("vite-error-overlay").count()
            assert live.evaluate("n => n.scrollWidth <= n.clientWidth + 2")
        out = Path(os.environ.get("ADMIN_SCREENSHOT_DIR", str(tmp_path)))
        out.mkdir(parents=True, exist_ok=True)
        panel.screenshot(path=str(out / "CopiMine-Admin-Live-Desktop.png"), animations="disabled")
        observer.screenshot(path=str(out / "CopiMine-Admin-Live-Mobile.png"), animations="disabled")
        response = windows[1].request.post(url + "/api/v6/auth/logout", headers={"Origin": url, "X-CSRF-Token": second_session["csrf"]}, data={})
        assert response.status == 200
        pw.expect(observer.locator('[data-live="connection"]')).to_have_text("Доступ к потоку закрыт", timeout=10000)
        pw.expect(observer.locator('[data-live="roster"]')).not_to_contain_text("AuditRaven")
        assert errors == [], errors
        browser.close()
