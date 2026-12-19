"""Defensive local checks for the exact CM scope shim. Never imports the real legacy site."""
from contextlib import asynccontextmanager, contextmanager
import json

import pytest
from fastapi import FastAPI, Request
from fastapi.testclient import TestClient
from starlette.exceptions import HTTPException
from starlette.responses import JSONResponse

from deploy.legacy_cm import CmAdapter, isolate_cm


READ = (
    "/donate", "/donate.html", "/cart", "/cart.html", "/api/v6/state",
    "/api/v7/bootstrap", "/api/v6/session", "/api/v6/providers",
    "/api/v6/game/status", "/api/v7/shop/orders", "/api/v7/bank/pin",
)
PAY = ("/api/v7/shop/checkout", "/api/v6/checkout")
SITE = "https://example.invalid"
AUTH = {"Origin": SITE, "X-CSRF-Token": "synthetic-CSRF-only"}
USER = {
    "id": "local-fixture-actor", "name": "LocalOwner", "display_name": "Local Owner",
    "minecraft_uuid": "00000000-0000-0000-0000-000000000841", "minecraft_name": "LocalOwner",
    "email_verified": 1, "role": "owner", "permissions": ["synthetic.superadmin"],
    "email": "not-public@example.invalid", "password_hash": "synthetic-only-not-public",
    "totp_secret": "synthetic-only-not-public", "preferences": json.dumps({"staffSecret": 123}),
}
CM_HISTORY = {"id":"cm-local-order","playerId":USER["id"],"itemId":"supporter","qty":1,
              "status":"PENDING","total":28,"currency":"CM","at":100}
STRIPPED = {"audit", "tickets", "payments", "ledger", "sanctions", "contactIdentities", "siteSessions",
            "eventLog", "playerSnapshots", "playerActions", "purchaseLimits"}
CM = {"id": "supporter", "enabled": True, "price": 28, "currency": "CM"}
AR = {"id": "pickaxe-ar", "enabled": True, "price": 3, "currency": "AR"}
DISABLED_CM = {"id": "retired-cm", "enabled": False, "price": 11, "currency": "CM"}


class FakeGame:
    def __init__(self):
        self.catalog_calls = []
        self.checkout_calls = []

    def catalog(self, private=False):
        self.catalog_calls.append(private)
        return [AR, CM, DISABLED_CM, {"id": "unknown", "currency": "unknown"}, "fixture_bad_row"]

    def checkout(self, user, items, pin, total, key, currency="AR"):
        self.checkout_calls.append({"user": user, "items": list(items), "total": total, "key": key, "currency": currency})
        return {"ok": True, "currency": currency, "items": list(items)}


class Result:
    def __init__(self, rows): self.rows = rows
    def fetchone(self): return next(iter(self.rows), None)
    def fetchall(self): return self.rows


class FakeDatabase:
    def __init__(self):
        self.calls = []
        self.malformed = False

    @contextmanager
    def transaction(self):
        yield self

    def execute(self, query, params):
        normalized = " ".join(query.split())
        self.calls.append((normalized, params))
        if normalized.startswith("SELECT balance FROM donation_accounts WHERE player_uuid=%s"):
            assert params == (USER["minecraft_uuid"],)
            return Result([{"balance": 142}])
        if normalized.startswith("SELECT result FROM cm_site_receipts WHERE actor_id=%s"):
            assert params == (USER["id"],)
            assert "operation='checkout'" in normalized and "status='COMMITTED'" in normalized
            orders = [
                {**CM_HISTORY, "legacyExtra": "private-fixture-marker"},
                {**CM_HISTORY, "id": "ar-old-order", "currency": "AR"},
                {**CM_HISTORY, "id": "other-actor-order", "playerId": "synthetic-other-owner"},
            ]
            rows = [{"result": "not JSON"}, {"result": json.dumps({"orders": orders})}]
            if self.malformed:
                rows.insert(1, {"result": json.dumps({"orders": None})})
            return Result(rows)
        raise AssertionError("unexpected legacy CM database scope")


@pytest.fixture
def isolated():
    backend = FakeGame()
    activity = []

    @asynccontextmanager
    async def installed_lifespan(_app):
        activity.append("legacy-bootstrap-enter")
        yield
        activity.append("legacy-bootstrap-exit")

    app = FastAPI(lifespan=installed_lifespan, docs_url=None, redoc_url=None, openapi_url=None)
    app.state.game = backend
    app.state.database = FakeDatabase()

    @app.middleware("http")
    async def installed_security(request, next_handler):
        activity.append(("legacy-security", request.method, request.url.path))
        request.state.user = USER if request.cookies.get("local-session") == "fixture-user" else None
        request.state.csrf = AUTH["X-CSRF-Token"]
        if request.method == "POST":
            if request.headers.get("Origin") != SITE:
                return JSONResponse({"error": "fixture origin"}, 403)
            if request.headers.get("X-CSRF-Token") != AUTH["X-CSRF-Token"]:
                return JSONResponse({"error": "fixture csrf"}, 403)
        return await next_handler(request)

    def public_projection(request):
        activity.append(("anonymous-public-projection", request.state.user))
        assert request.state.user is None
        return {"catalog": request.app.state.game.catalog(),
                "config":{"maintenance":{"enabled":False}}, "game":{"version":"fixture"},
                **{k:["private-fixture-marker"] for k in STRIPPED}, "players":[USER]}

    @app.get("/api/v6/state")
    @app.get("/api/v7/bootstrap")
    @app.get("/api/v6/session")
    @app.get("/api/v7/shop/orders")
    async def installed_sensitive_reads():
        # This is intentionally a synthetic trap: only the replacement may answer these four paths.
        pytest.fail("raw old account projection reached through the CM wrapper")

    @app.post("/api/v7/shop/checkout")
    @app.post("/api/v6/checkout")
    async def checkout_view(request: Request):
        if request.cookies.get("local-session") != "fixture-user":
            raise HTTPException(401, "fixture unauthenticated")
        data = await request.json()
        ids = data.get("items")
        catalog = {row["id"]: row for row in request.app.state.game.catalog() if row.get("enabled", True)}
        if not isinstance(ids, list) or not ids or any(type(i) is not str or i not in catalog for i in ids):
            raise HTTPException(400, "item is not in this checkout catalog")
        currency = catalog[ids[0]]["currency"]
        price = sum(catalog[i]["price"] for i in ids)
        return request.app.state.game.checkout(USER, ids, "fixture", price, "fixture-key", currency)

    @app.api_route("/{path:path}", methods=["GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"])
    async def legacy_fallback(request: Request):
        activity.append(("legacy-handler", request.method, request.url.path))
        return {"path": request.url.path, "method": request.method}

    with TestClient(isolate_cm(app,public_state=public_projection), base_url=SITE) as client:
        yield client, backend, activity, app.state.database
    assert "legacy-bootstrap-enter" not in activity
    assert "legacy-bootstrap-exit" not in activity


def test_missing_projection_fails_before_mutating_legacy_app():
    app = FastAPI()
    game = FakeGame()
    app.state.game = game
    before = app.router.lifespan_context
    with pytest.raises(ValueError, match="requires the scoped public projection"):
        isolate_cm(app, None)
    assert app.state.game is game
    assert app.router.lifespan_context is before


@pytest.mark.parametrize("path", READ)
def test_exact_read_routes_pass_and_not_cacheable(isolated, path):
    client, _, activity, _ = isolated
    if path == "/api/v7/shop/orders":
        client.cookies.set("local-session", "fixture-user")
    response = client.get(path, follow_redirects=False)
    assert response.status_code == 200
    assert response.headers["X-CopiMine-Service"] == "legacy-cm"
    assert response.headers["Cache-Control"] == "no-store"
    assert ("legacy-security", "GET", path) in activity


@pytest.mark.parametrize(
    ("method", "path"),
    [
        ("POST", "/api/v7/bank/pin"), ("POST", "/api/v7/shop/ar/checkout"),
        ("POST", "/api/v6/login"), ("POST", "/api/v7/personal"),
        ("GET", "/api/v7/economy"), ("GET", "/api/v6/admin/users"),
        ("GET", "/account"), ("GET", "/admin"), ("GET", "/shop"),
        ("PATCH", "/api/v7/shop/checkout"), ("GET", "/api/v6/checkout"),
        ("OPTIONS", "/api/v6/checkout"), ("GET", "/donate/"), ("GET", "/donate-extra"),
        ("GET", "/api/v7/shop/orders/extra"),
    ],
)
def test_routes_not_explicitly_authorized_never_reach_legacy(isolated, method, path):
    client, backend, activity, _ = isolated
    before = len(activity)
    response = client.request(method, path, follow_redirects=False)
    assert response.status_code == 404
    assert len(activity) == before
    assert backend.checkout_calls == []


def _check_cm_workspace(state, authenticated):
    assert state["catalog"] == [CM, DISABLED_CM]
    assert all(state[field] == [] for field in STRIPPED)
    assert state["orders"] == ([CM_HISTORY] if authenticated else [])
    if authenticated:
        players = state["players"]
        assert len(players) == 1
        assert players[0]["id"] == USER["id"] and players[0]["CM"] == 142
        assert players[0]["role"] == "player" and players[0]["permissions"] == []
        assert not {"AR", "email", "totp_secret", "password_hash"} & players[0].keys()
    else:
        assert state["players"] == []
    assert "private-fixture-marker" not in json.dumps(state)
    assert "synthetic.superadmin" not in json.dumps(state)
    assert "staffSecret" not in json.dumps(state)


def test_anonymous_projections_do_not_query_viewer_database(isolated):
    client, backend, activity, db = isolated
    _check_cm_workspace(client.get("/api/v6/state").json(), False)
    _check_cm_workspace(client.get("/api/v7/bootstrap").json()["workspace"], False)
    assert client.get("/api/v6/session").json() == {"csrf": AUTH["X-CSRF-Token"], "user": None, "production": True}
    assert client.get("/api/v7/shop/orders").status_code == 401
    assert db.calls == []
    assert all(row == ("anonymous-public-projection", None) for row in activity if row[0] == "anonymous-public-projection")
    assert backend.catalog_calls == [False, False]


def test_owner_is_projected_as_own_cm_view_not_old_admin(isolated):
    client, backend, activity, db = isolated
    client.cookies.set("local-session", "fixture-user")
    _check_cm_workspace(client.get("/api/v6/state", params={"operator": "1"}).json(), True)
    bootstrap = client.get("/api/v7/bootstrap").json()
    _check_cm_workspace(bootstrap["workspace"], True)
    session = client.get("/api/v6/session").json()
    assert session["user"] == bootstrap["user"]
    assert session["user"]["role"] == "player" and session["user"]["permissions"] == []
    assert not {"AR","email","totp_secret","password_hash"} & session["user"].keys()
    assert "staffSecret" not in json.dumps(session)
    assert client.get("/api/v7/shop/orders").json() == {"orders": [CM_HISTORY], "currency": "CM"}
    assert len(db.calls) == 6 and backend.catalog_calls == [False, False]
    assert [row for row in activity if row[0] == "anonymous-public-projection"] == [
        ("anonymous-public-projection", None), ("anonymous-public-projection", None)
    ]


def test_invalid_cached_order_collection_does_not_break_cm_read(isolated):
    client, _, _, db = isolated
    db.malformed = True
    client.cookies.set("local-session", "fixture-user")
    assert client.get("/api/v7/shop/orders").json() == {"orders":[CM_HISTORY],"currency":"CM"}


@pytest.mark.parametrize("path", PAY)
def test_only_regular_authenticated_cm_checkout_reaches_old_adapter(isolated, path):
    client, backend, _, _ = isolated
    assert client.post(path, headers=AUTH, json={"items": [CM["id"]]}).status_code == 401
    client.cookies.set("local-session", "fixture-user")
    assert client.post(path, headers={"Origin": SITE}, json={"items": [CM["id"]]}).status_code == 403
    assert client.post(path, headers={"Origin": "https://other.invalid", "X-CSRF-Token": AUTH["X-CSRF-Token"]},
                       json={"items": [CM["id"]]}).status_code == 403
    for ids in ([AR["id"]], [CM["id"], AR["id"]], [DISABLED_CM["id"]]):
        assert client.post(path, headers=AUTH, json={"items": ids}).status_code == 400
    assert backend.checkout_calls == []
    response = client.post(path, headers=AUTH, json={"items": [CM["id"]]})
    assert response.status_code == 200
    assert response.json() == {"ok": True, "currency": "CM", "items": [CM["id"]]}
    assert backend.checkout_calls == [{"user": USER, "items": [CM["id"]], "total": 28, "key": "fixture-key", "currency": "CM"}]


@pytest.mark.parametrize(
    ("currency", "ids"),
    [
        ("AR", [CM["id"]]), (None, [CM["id"]]), ("cm", [CM["id"]]),
        ("CM", [AR["id"]]), ("CM", [CM["id"], AR["id"]]), ("CM", [DISABLED_CM["id"]]),
        ("CM", [CM["id"], CM["id"]]), ("CM", []), ("CM", [str(i) for i in range(13)]),
        ("CM", (CM["id"],)), ("CM", [{"not": "an item id"}]),
    ],
)
def test_adapter_independently_rejects_non_cm_or_invalid_request(currency, ids):
    backend = FakeGame()
    with pytest.raises(HTTPException) as rejection:
        CmAdapter(backend).checkout(USER, ids, "fixture", 28, "fixture-key", currency)
    assert rejection.value.status_code == 400
    assert backend.checkout_calls == []
