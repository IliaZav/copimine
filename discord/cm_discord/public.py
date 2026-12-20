"""An anonymous, bounded, allowlisted public-site client. Holds no artwork or player data."""
import asyncio
import json
import math
import time
from email.utils import parsedate_to_datetime
import aiohttp

SITE = "https://copimine.ru"
ROUTES = {"status": ("/api/status", 15), "elections": ("/api/elections", 10), "market": ("/api/v6/state", 60)}
MAX_BYTES = 262_144


class Unavailable(RuntimeError):
    pass


def fields(obj, *keys):
    return {k: obj[k] for k in keys if k in obj}


def projection(kind, obj):
    if kind == "status":
        return fields(obj, "online", "players", "maxPlayers", "version", "map", "bank", "skin")
    if kind == "elections":
        state = fields(obj, "phase", "cycle", "round")
        if obj.get("phase") == "PRESIDENT":
            state.update(fields(obj, "president", "termEnd"))
            laws = obj.get("mandates")
            if isinstance(laws, list):
                state["mandates"] = [fields(row, "title", "createdAt") for row in laws[:5]
                                     if type(row) is dict and row.get("status", "PUBLISHED") == "PUBLISHED"]
        history = obj.get("history")
        if isinstance(history, list):
            state["history"] = [fields(row, "cycle", "round", "outcome") for row in history[:100]
                                if isinstance(row, dict) and row.get("outcome") == "ANNULLED"]
        return state
    listings = obj.get("catalog")
    if not isinstance(listings, list) or len(listings) > 300:
        return {}
    return {"catalog": [
        fields(row, "id", "currency", "enabled", "price") for row in listings
        if isinstance(row, dict) and row.get("currency") == "CM"
    ]}


def retry_delay(raw):
    try:
        try:
            delay = float(raw)
        except (ValueError, TypeError):
            delay = parsedate_to_datetime(raw).timestamp() - time.time()
        return max(delay, 1) if math.isfinite(delay) else 60
    except (ValueError, TypeError, OSError, OverflowError):
        return 60


class PublicSite:
    def __init__(self, *, origin=SITE, clock=time.monotonic):
        # origin seam is used by tests only; no environment/Discord-origin input.
        self.origin, self.clock = origin, clock
        self.lock = {k: asyncio.Lock() for k in ROUTES}
        self.cache, self.until = {}, {}
        self.session = None

    async def __aenter__(self):
        if self.session is not None:
            raise RuntimeError("public client already started")
        self.session = aiohttp.ClientSession(
            cookie_jar=aiohttp.DummyCookieJar(), trust_env=False, auto_decompress=False,
            timeout=aiohttp.ClientTimeout(total=4, connect=2, sock_read=3),
            headers={"Accept": "application/json", "Accept-Encoding": "identity", "User-Agent": "CopiMine-Discord/1.0"})
        return self

    async def __aexit__(self, *exc):
        if self.session:
            await self.session.close()
            self.session = None

    async def get(self, kind):
        if kind not in ROUTES:
            raise ValueError("unlisted public route")
        if self.session is None:
            raise RuntimeError("public client not started")
        route, ttl = ROUTES[kind]
        async with self.lock[kind]:
            now = self.clock()
            if kind in self.cache and now < self.cache[kind][0]:
                return self.cache[kind][1]
            if now < self.until.get(kind, 0):
                raise Unavailable()
            try:
                async with self.session.get(self.origin + route, allow_redirects=False) as response:
                    if response.status in (429, 503):
                        self.until[kind] = self.clock() + retry_delay(response.headers.get("Retry-After"))
                    if response.status != 200 or response.content_type != "application/json":
                        raise Unavailable()
                    if response.content_length is not None and response.content_length > MAX_BYTES:
                        raise Unavailable()
                    body = bytearray()
                    async for chunk in response.content.iter_chunked(16_384):
                        if len(body) + len(chunk) > MAX_BYTES:
                            raise Unavailable()
                        body.extend(chunk)
                    decoded = json.loads(body)
                    if type(decoded) is not dict:
                        raise Unavailable()
                    out = projection(kind, decoded)
            except (Unavailable, TimeoutError, ValueError, RecursionError, aiohttp.ClientError):
                self.until[kind] = max(self.until.get(kind, 0), self.clock() + 10)
                raise Unavailable() from None
            self.until.pop(kind, None)
            self.cache[kind] = self.clock() + ttl, out
            return out
