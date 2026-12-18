"""Use only synthetic profiles and a fake game adapter; no runtime files or credentials."""
from fastapi import FastAPI
from fastapi.testclient import TestClient
from backend import domain


class Game:
    def __init__(self):
        self.orders = {}
        self.charges = {}

    def shop_account(self, user):
        owner = user["minecraft_uuid"]
        return {"balance": 500 - self.charges.get(owner, 0), "currency": "AR",
                "orders": list(self.orders.get(owner, {}).values()), "pickupCommand": "/cmshop"}

    def checkout(self, user, items, pin, total, key, currency):
        assert currency == "AR" and pin == "1234"
        owner = user["minecraft_uuid"]
        orders = self.orders.setdefault(owner, {})
        if key not in orders:
            self.charges[owner] = self.charges.get(owner, 0) + total
            orders[key] = {"id": key, "status": "PENDING_DELIVERY", "items": items, "itemId": items[0], "total": total, "at": 1700000000000}
        return orders[key]


def test_buyer_and_retry_use_only_the_linked_session(monkeypatch):
    app = FastAPI()
    app.include_router(domain.router)
    app.state.game = Game()
    user = {"id": "site-one", "minecraft_uuid": "linked-one"}
    monkeypatch.setattr(domain, "current_user", lambda _request: user)
    with TestClient(app) as client:
        body = {"items": [{"id": "test-item", "qty": 1}], "expectedTotal": 80,
                "idempotencyKey": "test-operation", "pin": "1234", "owner": "linked-other"}
        first = client.post("/api/v7/shop/ar/checkout", json=body)
        assert first.status_code == 200 and first.json()["pickupCommand"] == "/cmshop"
        second = client.post("/api/v7/shop/ar/checkout", json=body)
        assert second.json()["receipt"] == first.json()["receipt"]
        mine = client.get("/api/v7/shop/orders?owner=linked-other")
        assert mine.headers["cache-control"] == "private, no-store"
        assert mine.json()["balance"] == 420 and len(mine.json()["orders"]) == 1
        user.update(id="site-other", minecraft_uuid="linked-other")
        other = client.get("/api/v7/shop/orders?owner=linked-one")
        assert other.json()["orders"] == [] and other.json()["balance"] == 500
        user.update(minecraft_uuid="")
        assert client.get("/api/v7/shop/orders").status_code == 409
        assert client.post("/api/v7/shop/ar/checkout", json=body).status_code == 409


def test_reading_shop_account_does_not_create_game_account(tmp_path, monkeypatch):
    from backend.game import GameAdapter
    from types import SimpleNamespace
    adapter = GameAdapter(SimpleNamespace(game_root=tmp_path), None)
    model = {"balance": 17, "orders": []}
    user = {"id": "site-one", "minecraft_uuid": "linked-one"}

    class Legacy:
        @staticmethod
        def ar_shop_account_sync(value):
            assert value is user
            return model

    def unexpected_sync(*args):
        raise AssertionError("reading the cabinet must not write an account mapping")

    monkeypatch.setattr(adapter, "legacy", lambda: Legacy())
    monkeypatch.setattr(adapter, "account", unexpected_sync)
    assert adapter.shop_account(user) == model
