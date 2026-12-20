"""Loopback HTTP fixture using the real pinned Discord client and wire payloads."""
import asyncio
import json

import discord
from discord.http import Route
import pytest
from aiohttp import web

from cm_discord.bot import CopiBot, WrongTarget
from cm_discord.config import ConfigError, Settings
from cm_discord.public import PublicSite
from test_contract import APP, ENV, GUILD, ROOM, civic, serve

USER = {"id": str(APP), "username": "Fixture", "discriminator": "0", "avatar": None, "bot": True}
APPDATA = {"id": str(APP), "name": "FixtureApp", "description": "", "icon": None, "bot_public": False,
           "bot_require_code_grant": False, "owner": USER, "verify_key": "test-key"}
GUILDDATA = {"id": str(GUILD), "name": "Fixture", "owner_id": str(GUILD + 100),
             "roles": [{"id": str(GUILD), "name": "@everyone", "permissions": str(1024 | 2048)}],
             "members": [{"user": USER, "roles": [], "flags": 0}]}


def discord_json(data, **options):
    return web.Response(body=json.dumps(data).encode(), content_type="application/json", **options)


def basic(request):
    if request.path in {"/users/@me", "/oauth2/applications/@me"}:
        assert request.headers.get("Authorization") == "Bot fixture-local-only"
        return discord_json(USER if request.path == "/users/@me" else APPDATA)
    return None


def chan(guild):
    return {"id": str(ROOM), "type": 0, "name": "fixture", "guild_id": str(guild), "position": 0, "permission_overwrites": []}


def message(text):
    return {"id": str(ROOM + 1), "channel_id": str(ROOM), "author": USER, "content": text,
        "type": 0, "tts": False, "pinned": False, "mention_everyone": False, "mentions": [],
        "mention_roles": [], "attachments": [], "embeds": [], "timestamp": "2026-01-02T00:00:00Z", "edited_timestamp": None}


async def fixture(handler, patch):
    app = web.Application()
    app.router.add_route("*", "/{path:.*}", handler)
    runner, loc = await serve(app)
    patch.setattr(Route, "BASE", loc)
    return runner


def test_guild_only_registration_and_credential_match(monkeypatch):
    async def verify():
        registration = []
        async def handler(request):
            response = basic(request)
            if response is not None:
                return response
            assert request.path == f"/applications/{APP}/guilds/{GUILD}/commands" and request.method == "PUT"
            registration.append(await request.json())
            return discord_json([])
        runner = await fixture(handler, monkeypatch)
        try:
            expected = {"voice": {"выборы", "итоги", "как-голосовать"}, "guide": {"сервер", "лавка", "справка"},
                        "desk": {"помощь", "жалоба", "апелляция", "правила"}}
            for profile, commands in expected.items():
                async with CopiBot(Settings.read(profile, {**ENV, "COPIMINE_DISCORD_SYNC_COMMANDS": "1"})) as bot:
                    await bot.login(bot.settings.token)
                    assert not bot.intents.members and not bot.intents.message_content and not bot.intents.presences
                    assert not bot.tree.get_commands()
                    assert {row["name"] for row in registration[-1]} == commands
                    for row in registration[-1]:
                        if row["name"] == "справка":
                            assert {x["value"] for x in row["options"][0]["choices"]} == {
                                 "вход", "мир", "банк", "скин", "алхимия", "подземелья", "фотокарты"}
                    for id_ in (None, GUILD + 99):
                        fake = type("InteractionContext", (), {"guild_id": id_})()
                        assert await bot.tree.interaction_check(fake) is False
            async with CopiBot(Settings.read("guide", ENV)) as bot:
                await bot.login(bot.settings.token)
            assert len(registration) == 3
            async with CopiBot(Settings.read("guide", {**ENV, "COPIMINE_DISCORD_APPLICATION_ID": str(APP + 1)})) as bot:
                with pytest.raises(ConfigError, match="APPLICATION_ID"):
                    await bot.login(bot.settings.token)
        finally:
            await runner.cleanup()
    asyncio.run(verify())


def test_notification_checks_target_preserves_nonce_on_discord_429(monkeypatch, tmp_path):
    async def verify():
        attempts = []
        state = {"guild": GUILD, "phase": "APPLICATIONS", "dm": False}
        async def handler(request):
            response = basic(request)
            if response is not None:
                return response
            if request.path == "/api/elections":
                assert "Authorization" not in request.headers
                return discord_json(civic(state["phase"], president="Unapproved", privateBallots={"FixtureMarker": "text"}))
            assert request.headers.get("Authorization") == "Bot fixture-local-only"
            if request.path == f"/channels/{ROOM}":
                return discord_json({"id": str(ROOM), "type": 1, "recipients": []} if state["dm"] else chan(state["guild"]))
            assert request.path == f"/channels/{ROOM}/messages"
            blob = await request.json()
            attempts.append(blob)
            if len(attempts) == 1:
                return discord_json({"retry_after": 0.01, "global": False}, status=429, headers={"Via": "local fixture"})
            return discord_json(message(blob["content"]))
        runner = await fixture(handler, monkeypatch)
        settings = Settings.read("voice", {**ENV, "COPIMINE_DISCORD_CHANNEL_ID": str(ROOM),
                                  "COPIMINE_DISCORD_STATE": str(tmp_path / "test.sqlite3")})
        try:
            async with CopiBot(settings) as bot:
                await bot.login(bot.settings.token)
                bot._connection._add_guild_from_data(GUILDDATA)
                t = [0]
                async with PublicSite(origin=Route.BASE, clock=lambda: t[0]) as public:
                    assert not await bot.announce_once(public)
                    state["phase"] = "VOTING"
                    t[0] += 60
                    state["dm"] = True
                    with pytest.raises(WrongTarget):
                        await bot.announce_once(public)
                    state["dm"], state["guild"] = False, GUILD + 20
                    with pytest.raises(WrongTarget):
                        await bot.announce_once(public)
                    assert not attempts
                    state["guild"] = GUILD
                    assert await bot.announce_once(public)
                    assert not await bot.announce_once(public)
            assert len(attempts) == 2 and attempts[0] == attempts[1]
            msg = attempts[1]
            assert msg["enforce_nonce"] is True and len(msg["nonce"]) == 24 and msg["allowed_mentions"]["parse"] == []
            assert "Голосование открыто" in msg["content"] and "Unapproved" not in msg["content"] and "FixtureMarker" not in msg["content"]
        finally:
            await runner.cleanup()
    asyncio.run(verify())


def test_actual_ephemeral_slash_responses(monkeypatch):
    async def invoke(bot, name):
        raw = {"id": str(ROOM + 1), "application_id": str(APP), "type": 2, "token": "local-interaction",
               "guild_id": str(GUILD), "data": {"type": 1, "id": str(ROOM + 2), "name": name, "guild_id": str(GUILD)},
               "channel": chan(GUILD), "locale": "ru", "version": 1, "attachment_size_limit": 0}
        await bot.tree._call(discord.Interaction(data=raw, state=bot._connection))

    async def verify():
        responses = []
        async def handler(request):
            response = basic(request)
            if response is not None:
                return response
            assert "Authorization" not in request.headers
            if request.path == "/api/status":
                return discord_json({"online": True, "players": 6, "maxPlayers": 12, "version": "0.15.0+26.4",
                                    "playersList": ["PlayerPrivateMarker"], "event": {"phase": "NeverRenderEvent"}})
            data = await request.json()
            responses.append(data)
            if request.path.endswith("/callback"):
                return discord_json({"interaction": {"id": str(ROOM + 1), "type": data["type"]}})
            assert request.path == f"/webhooks/{APP}/local-interaction/messages/@original"
            return discord_json(message(data["content"]))
        runner = await fixture(handler, monkeypatch)
        try:
            async with CopiBot(Settings.read("guide", ENV)) as bot:
                await bot.login(bot.settings.token)
                async with PublicSite(origin=Route.BASE) as site:
                    bot.public, old = site, bot.public
                    try:
                        await invoke(bot, "сервер")
                    finally:
                        bot.public = old
            async with CopiBot(Settings.read("desk", ENV)) as bot:
                await bot.login(bot.settings.token)
                await invoke(bot, "жалоба")
            deferred, final, complaint = responses
            assert deferred["type"] == 5 and deferred["data"]["flags"] & 64
            assert final["allowed_mentions"]["parse"] == [] and "6/12" in final["content"]
            assert "PlayerPrivateMarker" not in final["content"] and "NeverRenderEvent" not in final["content"]
            assert complaint["type"] == 4 and complaint["data"]["flags"] & 64
            assert complaint["data"]["allowed_mentions"]["parse"] == []
            assert "<https://copimine.ru/support>" in complaint["data"]["content"]
        finally:
            await runner.cleanup()
    asyncio.run(verify())
