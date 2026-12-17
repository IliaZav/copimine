"""Minimal read-only CopiMine API client for a Discord bot.

Install: python -m pip install aiohttp
Environment: COPIMINE_API_URL, COPIMINE_FEED_TOKEN
Never expose the token in a Discord message or client-side bundle.
"""
from __future__ import annotations

import os

import aiohttp

BASE = os.environ.get("COPIMINE_API_URL", "http://127.0.0.1:25841")
TOKEN = os.environ["COPIMINE_FEED_TOKEN"]


class CopiMineApi:
    def __init__(self, session: aiohttp.ClientSession) -> None:
        self.session = session

    async def get(self, path: str) -> dict:
        headers = {"Authorization": f"Bearer {TOKEN}"}
        async with self.session.get(f"{BASE}{path}", headers=headers, timeout=5) as response:
            body = await response.json()
            if response.status != 200:
                raise RuntimeError(f"CopiMine API {response.status}: {body}")
            return body["data"]

    async def status(self) -> dict:
        return await self.get("/api/v1/server/status")

    async def end_rift(self) -> dict:
        return await self.get("/api/v1/events/end-rift")

    async def election(self) -> dict:
        return await self.get("/api/v1/elections/current")

    async def leaderboard(self) -> list[dict]:
        return await self.get("/api/v1/economy/leaderboard")


async def example_embed() -> dict:
    async with aiohttp.ClientSession() as session:
        api = CopiMineApi(session)
        status = await api.status()
        return {
            "title": "CopiMine",
            "description": f"Онлайн: {status['online']}/{status['maxPlayers']}",
            "fields": [
                {"name": "Фаза", "value": status["phase"], "inline": True},
                {"name": "Мир", "value": status["world"], "inline": True},
            ],
        }