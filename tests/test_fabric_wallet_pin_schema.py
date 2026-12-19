"""PIN state and setup must use the game schema even if the website uses public."""
import pytest

from test_postgres_economy import URL, pg  # noqa: F401

pytestmark = pytest.mark.skipif(not URL, reason="Needs disposable TEST_POSTGRES_URL")


def test_pin_setup_and_rotation_use_authoritative_game_schema(pg, tmp_path, monkeypatch):
    from backend.app import create_app
    from backend.auth import create_user
    from backend.config import Settings
    from fastapi.testclient import TestClient

    monkeypatch.setenv("COPIMINE_SITE_RUNTIME", "fabric")
    settings = Settings(database_url=URL, secret_key="synthetic-pin-schema-test-secret-" * 3,
                        public_url="http://testserver", secure_cookies=False,
                        bootstrap_owner="", bootstrap_password="",
                        game_root=tmp_path / "game", map_root=tmp_path / "maps")
    app = create_app(settings)
    game_id = "f9ca3777-0525-4377-aa28-271e21490f41"
    with TestClient(app, raise_server_exceptions=False) as client:
        who = create_user(app.state.database, "FixturePinSchema", "Synthetic-password-for-pin-schema", email_verified=True)
        with app.state.database.transaction() as db:
            assert db.execute("SELECT current_schema() AS name").fetchone()["name"] == "public"
            assert db.execute("SELECT to_regclass('public.bank_pin_hashes') AS name").fetchone()["name"] is None
            db.execute("UPDATE cm_site_users SET minecraft_uuid=%s,minecraft_name=%s WHERE id=%s", (game_id,"FixturePinSchema",who["id"]))
        def headers():
            return {"Origin": "http://testserver", "X-CSRF-Token": client.get("/api/v6/session").json()["csrf"]}
        assert client.post("/api/v6/auth/login", headers=headers(),
                           json={"name":"FixturePinSchema","password":"Synthetic-password-for-pin-schema"}).status_code == 200
        first = client.get("/api/v7/bank/pin")
        assert first.status_code == 200 and first.json() == {"minecraft":True,"pin":False}, first.text
        made = client.post("/api/v7/bank/pin",headers=headers(),json={"pin":"1234"})
        assert made.status_code == 200 and not made.json()["changed"], made.text
        assert client.get("/api/v7/bank/pin").json() == {"minecraft":True,"pin":True}
        refused = client.post("/api/v7/bank/pin",headers=headers(),json={"pin":"2345"})
        assert refused.status_code == 400 and refused.json()["error"]["code"] == "old_pin_required",refused.text
        invalid = client.post("/api/v7/bank/pin",headers=headers(),json={"pin":"2345","oldPin":"x"})
        assert invalid.status_code == 400 and invalid.json()["error"]["code"] == "old_pin_invalid",invalid.text
        changed = client.post("/api/v7/bank/pin",headers=headers(),json={"pin":"2345","oldPin":"1234"})
        assert changed.status_code == 200 and changed.json()["changed"], changed.text
        with pg.auth_conn() as db:
            assert db.execute("SELECT count(*) AS n FROM bank_pin_hashes WHERE minecraft_uuid=%s",(game_id,)).fetchone()["n"] == 1
