import asyncio
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

import pytest
from aiohttp import web

from cm_discord.config import ConfigError, Settings
from cm_discord.notify import Announcements
from cm_discord.public import PublicSite, Unavailable
from cm_discord.views import Civic, SUPPORT, status_text, shop_text

GUILD = 110000000000000001
APP = 110000000000000002
ROOM = 110000000000000003
ENV = {
    "COPIMINE_DISCORD_GUILD_ID": str(GUILD),
    "COPIMINE_DISCORD_APPLICATION_ID": str(APP),
    "COPIMINE_DISCORD_TOKEN": "fixture-local-only",
}


def civic(phase="VOTING", cycle=5, round_no=1, **rest):
    return {"phase": phase, "cycle": cycle, "round": round_no, "turnout": 1, **rest}


def test_config_notifications_require_civic_and_valid_guild_channel(tmp_path):
    cfg = Settings.read("voice", ENV)
    assert cfg.channel_id is None and not cfg.sync
    assert "fixture-local-only" not in repr(cfg)
    enabled = {**ENV, "COPIMINE_DISCORD_CHANNEL_ID": str(ROOM), "COPIMINE_DISCORD_STATE": str(tmp_path / "civic.sqlite3")}
    assert Settings.read("voice", enabled).channel_id == ROOM
    for changes in ({"COPIMINE_DISCORD_GUILD_ID": "not-an-id"}, {"COPIMINE_DISCORD_STATE": "relative.db"},
                    {"COPIMINE_DISCORD_SYNC_COMMANDS": "true"}, {"COPIMINE_DISCORD_POLL_SECONDS": "1"}):
        with pytest.raises(ConfigError):
            Settings.read("voice", {**enabled, **changes})
    with pytest.raises(ConfigError):
        Settings.read("desk", enabled)


def test_systemd_credential(tmp_path):
    token = tmp_path / "discord-token"
    token.write_bytes(b"fixture-file-only\n")
    env = dict(ENV, CREDENTIALS_DIRECTORY=str(tmp_path))
    with pytest.raises(ConfigError):
        Settings.read("voice", env)
    env.pop("COPIMINE_DISCORD_TOKEN")
    assert Settings.read("voice", env).token == "fixture-file-only"
    token.unlink()
    with pytest.raises(ConfigError):
        Settings.read("voice", env)


def test_public_views_minimize_data():
    voting = Civic.parse(civic(president="Unapproved", privateBallots={"SomeVoter": "Unapproved"}))
    assert "Unapproved" not in voting.text() and "SomeVoter" not in voting.result()
    assert "President_1" in Civic.parse(civic("PRESIDENT", president="President_1")).result()
    with pytest.raises(Unavailable):
        Civic.parse(civic("PRESIDENT", president="@everyone"))
    out = status_text({"online": True, "players": 4, "maxPlayers": 20, "map": True, "version": "0.15.0+26.4",
                       "event": {"phase": "private-event-marker"}})
    assert "4/20" in out and "private-event-marker" not in out
    with pytest.raises(Unavailable):
        status_text({"online": True, "players": True, "maxPlayers": 25})
    assert "статус недоступен" in status_text({"online": False}).lower()
    market = shop_text({"catalog": [{"id": "safe", "currency": "CM", "enabled": True, "name": "@everyone", "price": 28},
        {"id": "other", "currency": "AR", "enabled": True, "price": 3},
        {"id": "disabled", "currency": "CM", "enabled": False, "price": 11}], "players": [{"name": "private"}]})
    assert "Предложений CM: 1" in market and "private" not in market and "@everyone" not in market
    assert "https://copimine.ru/support" in SUPPORT["апелляция"]


def test_civic_baseline_then_dedupe_across_restarts(tmp_path):
    p = tmp_path / "civic.sqlite3"
    def note(snap, room=ROOM):
        return Announcements(p).claim(GUILD, room, Civic.parse(snap))
    assert note(civic("APPLICATIONS")) is None
    one = note(civic("VOTING", turnout=31))
    assert one and "Голосование открыто" in one.text and "31" not in one.text
    assert note(civic("VOTING", turnout=32)) is None
    assert note(civic("REVIEW")) is None
    two = note(civic("SECOND_ROUND", round_no=2))
    assert two and "Второй тур" in two.text and one.nonce != two.nonce
    assert note(civic("COUNTING", round_no=2)) is not None
    assert "Президент: `President_1`" in note(civic("PRESIDENT", round_no=2, president="President_1")).text
    assert note(civic("IDLE", cycle=6, history=[{"cycle": 5, "round": 2, "outcome": "ANNULLED"}])) is not None
    assert note(civic("SECOND_ROUND", cycle=5, round_no=2)) is None
    assert note(civic("APPLICATIONS", cycle=6)) is not None
    assert note(civic("PRESIDENT", round_no=2, president="President_1"), ROOM + 1) is None


def test_civic_atomic_claim(tmp_path):
    store = Announcements(tmp_path / "civic.sqlite3")
    store.claim(GUILD, ROOM, Civic.parse(civic("APPLICATIONS")))
    with ThreadPoolExecutor(max_workers=5) as pool:
        sent = list(pool.map(lambda _: store.claim(GUILD, ROOM, Civic.parse(civic("VOTING"))), range(10)))
    assert sum(note is not None for note in sent) == 1


async def serve(app):
    runner = web.AppRunner(app)
    await runner.setup()
    await web.TCPSite(runner, "127.0.0.1", 0).start()
    return runner, f"http://127.0.0.1:{runner.addresses[0][1]}"


def test_public_http_no_cookies_redirect_or_stale_response():
    async def verify():
        calls = Counter()
        app = web.Application()
        async def handler(request):
            calls[request.path] += 1
            assert request.method == 'GET' and "Authorization" not in request.headers and "Cookie" not in request.headers
            if request.path == "/api/status":
                if calls[request.path] == 1:
                    response = web.json_response({"online": True, "players": 3, "maxPlayers": 10, "event": {"phase": "ignore"}})
                    response.set_cookie("anon", "should-not-be-sent")
                    return response
                return web.Response(status=429, headers={"Retry-After": "45"})
            if request.path == "/api/elections":
                return web.Response(status=302, headers={"Location": "/never"})
            if request.path == "/api/v6/state":
                return web.Response(body=b" " * 262145, content_type="application/json")
            pytest.fail("unlisted public route reached")
        app.router.add_route("*", "/{path:.*}", handler)
        runner, origin = await serve(app)
        stamp = [0]
        try:
            async with PublicSite(origin=origin, clock=lambda: stamp[0]) as client:
                results = await asyncio.gather(*[client.get("status") for _ in range(8)])
                assert all(result == {"online": True, "players": 3, "maxPlayers": 10} for result in results)
                assert calls["/api/status"] == 1
                stamp[0] += 30
                for _ in range(4):
                    with pytest.raises(Unavailable):
                        await client.get("status")
                assert calls["/api/status"] == 2
                for kind in ("elections", "market"):
                    with pytest.raises(Unavailable):
                        await client.get(kind)
                assert calls["/never"] == 0
                with pytest.raises(ValueError):
                    await client.get("https://elsewhere.invalid/api")
        finally:
            await runner.cleanup()
    asyncio.run(verify())


def test_laws_are_public_sanitized_and_claimed_once(tmp_path):
    from cm_discord.public import projection
    path = tmp_path / "civic.db"
    def state(*laws):
        public = projection("elections", civic("PRESIDENT", president="President_1", mandates=list(laws)))
        assert "Private" not in str(public)
        return Civic.parse(public)
    one = dict(title="О мостах @everyone", createdAt=100, body="Private")
    two = dict(title="О площади", createdAt=200)
    draft = dict(title="Private", createdAt=300, status="DRAFT")
    assert Announcements(path).claim(GUILD, ROOM, state()) is None
    sent = Announcements(path).claim(GUILD, ROOM, state(one,draft))
    assert "О мостах" in sent.text and "@" not in sent.text and "Private" not in sent.text
    assert Announcements(path).claim(GUILD, ROOM, state(one)) is None
    later = Announcements(path).claim(GUILD, ROOM, state(two,one))
    assert "О площади" in later.text and "мостах" not in later.text
    assert later.nonce != sent.nonce
    assert Announcements(path).claim(GUILD, ROOM, state(one,two)) is None
