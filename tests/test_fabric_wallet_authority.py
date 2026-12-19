"""One authoritative balance for Fabric; preserve explicit legacy import for Paper."""
import pytest

from backend.legacy import main

_actual_legacy_reader = main.live_plugin_ar_balance_sync

from test_postgres_economy import URL, balance, make_player, pg  # noqa: F401

pytestmark = pytest.mark.skipif(not URL, reason="Needs disposable TEST_POSTGRES_URL")


@pytest.mark.parametrize("runtime, expected", [("fabric", 0), ("paper", 27)])
def test_wallet_authority_never_imports_legacy_balance_in_fabric(pg, monkeypatch, runtime, expected):
    user = make_player(pg, "FixtureAuthority" + runtime.title())
    # When PostgreSQL is configured, the legacy compatibility reader resolves this
    # snapshot from the same DB, not from the old SQLite path.
    with pg.auth_conn() as db:
        db.execute("CREATE TABLE IF NOT EXISTS cmv7_ar_balances(uuid text, name text, balance integer, inventory_balance integer, ender_balance integer, updated_at integer)")
        db.execute("INSERT INTO cmv7_ar_balances VALUES(%s,%s,27,0,0,12)", (user["minecraft_uuid"], user["minecraft_name"]))
        db.commit()
    monkeypatch.setattr(pg, "live_plugin_ar_balance_sync", _actual_legacy_reader)
    monkeypatch.setenv("COPIMINE_SITE_RUNTIME", runtime)
    with pg.auth_conn() as db:
        item = pg.ensure_player_bank_account(db, user["minecraft_uuid"], user["minecraft_name"])
    assert item["balance"] == expected
    assert balance(pg, user["minecraft_uuid"]) == expected

