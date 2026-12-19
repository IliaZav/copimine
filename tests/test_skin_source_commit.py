"""A network-bound provider must not modify the current skin unless it returns valid PNG."""
from base64 import b64encode
from fastapi.testclient import TestClient
from backend import domain
from backend.app import create_app
from backend.config import Settings
from test_auth import login
from test_skins import png

UUID="81155351-831e-4efb-99d8-587258b74389"

def test_provider_without_skin_never_reports_success_or_changes_profile(tmp_path, monkeypatch):
    cfg=Settings(database_url="sqlite:///"+str(tmp_path/"local.sqlite"),secret_key="fixture-key-only"*5,
        public_url="http://testserver",secure_cookies=False,bootstrap_owner="TestOwner",
        bootstrap_password="This-is-only-a-test-owner-password-2026",private=tmp_path,game_root=tmp_path/"game")
    app=create_app(cfg)
    async def absent(name, source):
        assert (name,source)==("NextProfile","mojang")
        return None,None
    monkeypatch.setattr(domain,"_find_skin",absent)
    with TestClient(app) as client:
        session=login(client)
        headers={"Origin":"http://testserver","X-CSRF-Token":session["csrf"]}
        with app.state.database.transaction() as db:
            db.execute("UPDATE cm_site_users SET minecraft_name=%s,minecraft_uuid=%s,premium_name=%s,skin_source=%s WHERE id=%s",
                ("GamePlayer",UUID,"OldProfile","ely",session["user"]["id"]))
        original=client.post("/api/v6/account/skin",json={"image":b64encode(png(64,64)).decode()},headers=headers)
        assert original.status_code==200,original.text
        failure=client.post("/api/v6/account/skin-source",json={"name":"NextProfile","source":"mojang"},headers=headers)
        assert failure.status_code==404, failure.text
        assert failure.json()["error"]["code"]=="skin_source_empty"
        with app.state.database.transaction() as db:
            row=db.execute("SELECT premium_name,skin_source FROM cm_site_users WHERE id=%s",(session["user"]["id"],)).fetchone()
        assert tuple(row[k] for k in ("premium_name","skin_source"))==("OldProfile","ely")
        assert client.get("/api/v6/account/skin").json()["skin"]==original.json()["skin"]
        async def found(name,source):
            assert (name,source)==("NextProfile","mojang")
            return "mojang",{"url":"https://example.invalid/synthetic.png","slim":True}
        async def prepared(url):
            assert url=="https://example.invalid/synthetic.png"
            return png(64,32)
        monkeypatch.setattr(domain,"_find_skin",found)
        monkeypatch.setattr(domain,"_download_texture",prepared)
        success=client.post("/api/v6/account/skin-source",json={"name":"NextProfile","source":"mojang"},headers=headers)
        assert success.status_code==200,success.text
        skin=success.json()["skin"]
        assert skin["source"]=="external" and skin["slim"] is False
        assert client.get(skin["texture"]).headers["content-type"]=="image/png"
        with app.state.database.transaction() as db:
            row=db.execute("SELECT premium_name,skin_source FROM cm_site_users WHERE id=%s",(session["user"]["id"],)).fetchone()
        assert tuple(row[k] for k in ("premium_name","skin_source"))==("NextProfile","mojang")

def test_skin_source_requires_json_object(tmp_path, monkeypatch):
    cfg = Settings(database_url="sqlite:///" + str(tmp_path / "local.sqlite"), secret_key="fixture-key-only" * 5,
        public_url="http://testserver", secure_cookies=False, bootstrap_owner="TestOwner",
        bootstrap_password="This-is-only-a-test-owner-password-2026", private=tmp_path, game_root=tmp_path / "game")
    app = create_app(cfg)
    provider_calls = []
    async def lookup(*args):
        provider_calls.append(args)
        return None, None
    monkeypatch.setattr(domain, "_find_skin", lookup)
    with TestClient(app, raise_server_exceptions=False) as client:
        session = login(client)
        headers = {"Origin": "http://testserver", "X-CSRF-Token": session["csrf"], "Content-Type": "application/json"}
        with app.state.database.transaction() as db:
            db.execute("UPDATE cm_site_users SET minecraft_name=%s,minecraft_uuid=%s WHERE id=%s",
                       ("GamePlayer", UUID, session["user"]["id"]))
        responses = [client.post("/api/v6/account/skin-source", headers=headers, content=body)
                     for body in (b"[]", b"null", b"{", b"")]
        assert [response.status_code for response in responses] == [422] * 4
        assert {response.json()["error"]["code"] for response in responses} == {"invalid_json"}
        assert provider_calls == []
