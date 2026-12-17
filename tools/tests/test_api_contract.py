"""Static and optional live checks for the CopiMine API contract."""
from pathlib import Path
import os
import re

ROOT = Path(__file__).resolve().parents[2]
OPENAPI = ROOT / "docs" / "api" / "openapi.yaml"


def test_openapi_declares_required_routes():
    text = OPENAPI.read_text(encoding="utf-8")
    required = [
        "/api/v1/server/status",
        "/api/v1/economy/leaderboard",
        "/api/v1/elections/current",
        "/api/v1/president/current",
        "/api/v1/events/end-rift",
        "/api/v1/artifacts",
        "/api/v1/worlds/status",
    ]
    missing = [route for route in required if route + ":" not in text]
    assert not missing, missing


def test_private_routes_are_separate():
    text = OPENAPI.read_text(encoding="utf-8")
    assert "/api/v1/private/" in text
    assert "bearer" in text
    assert "ballot" not in text.lower()


def test_no_embedded_tokens_in_sources():
    for path in [ROOT / "examples" / "discord_bot.py", ROOT / "examples" / "site_client.ts"]:
        text = path.read_text(encoding="utf-8")
        assert "COPIMINE_FEED_TOKEN" in text
        assert not re.search(r"Bearer [A-Za-z0-9]{20,}", text)


def test_live_health_when_configured():
    url = os.environ.get("COPIMINE_TEST_API")
    if not url:
        return
    import json
    import urllib.request
    with urllib.request.urlopen(url.rstrip("/") + "/api/v1/health", timeout=5) as response:
        body = json.load(response)
    assert body["status"] == "ok"