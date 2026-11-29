"""Actual generated frame and HUD sampling coordinates must describe the same asset.

The 2026-11-29 owner directive replaced the oversized 360x140 Guardian panel
with a compact 220x24 bar. These tests pin the real shipped PNG, its transparent
health recess and the renderer that samples it; an asset without a renderer (or
a renderer without the asset) is not a boss bar.
"""
from pathlib import Path
import re
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
HUD = ROOT / "tools/minecraft-26.3/client/src/main/java/me/copimine/client/EndRiftBossBarHud.java"
MIXIN = ROOT / "tools/minecraft-26.3/client/src/main/java/me/copimine/client/mixin/EndRiftBossBarHudMixin.java"
CLIENT = ROOT / "tools/minecraft-26.3/client/src/main/java/me/copimine/client/CopiMineClient.java"


def _constants(source: str) -> dict[str, int]:
    return {name: int(value)
            for name, value in re.findall(r"private static final int (\w+) = (\d+);", source)}


def test_compact_frame_is_the_real_transparent_hud_resource():
    source = HUD.read_text(encoding="utf-8")
    name = "end_rift_guardian_compact_frame.png"
    assert name in source, "the compact frame is not used by the actual HUD"
    image = Image.open(
        ROOT / "CopiMineClient/src/main/resources/assets/copimineclient/textures/gui" / name)
    constants = _constants(source)

    # Owner allowance: 210-230 wide by 22-26 high.
    assert 210 <= constants["WIDTH"] <= 230
    assert 22 <= constants["HEIGHT"] <= 26
    assert image.mode == "RGBA"
    assert image.size == (constants["SOURCE_WIDTH"], constants["SOURCE_HEIGHT"])
    assert image.size == (constants["WIDTH"], constants["HEIGHT"])
    assert image.getchannel("A").getextrema() == (0, 255)

    # The health recess is fully transparent, so the renderer's authoritative
    # fill and damage chip are never hidden behind the frame art.
    left = constants["INNER_LEFT"]
    right = constants["INNER_RIGHT"]
    top = constants["INNER_TOP"]
    bottom = constants["INNER_BOTTOM"]
    assert 0 < left < right <= image.width and 0 < top < bottom <= image.height
    histogram = image.getchannel("A").crop((left, top, right, bottom)).histogram()
    assert sum(histogram[:16]) == sum(histogram), "compact frame obscures dynamic health track"
    assert "REAL HP" not in source, "implementation jargon leaked into the player HUD"


def test_portrait_is_rendered_from_the_actual_supplied_head():
    import hashlib
    import json
    assets = ROOT / "CopiMineClient/src/main/resources/assets/copimineclient"
    portrait = assets / "textures/gui/end_rift_guardian_head_portrait.png"
    manifest = json.loads(portrait.with_suffix(".manifest.json").read_text())
    assert manifest["bone"] == "head" and manifest["cubes"] == 37
    assert manifest["geometrySha256"] == hashlib.sha256((assets / "models/entity/end_rift_guardian/geometry.json").read_bytes()).hexdigest()
    assert manifest["textureSha256"] == hashlib.sha256((assets / "textures/entity/end_rift_user_boss.png").read_bytes()).hexdigest()
    assert manifest["portraitSha256"] == hashlib.sha256(portrait.read_bytes()).hexdigest()
    image = Image.open(portrait)
    assert image.size == (128, 128) and image.mode == "RGBA"
    assert image.getchannel("A").getextrema() == (0, 255)
    source = HUD.read_text(encoding="utf-8")
    assert portrait.name in source and 'GUI_TEXTURED, PORTRAIT' in source


def test_compact_bossbar_renderer_is_reachable_from_the_vanilla_slot():
    source = MIXIN.read_text(encoding="utf-8")
    assert "EndRiftBossBarHud.render(context, x, y);" in source, (
        "the compact renderer must be called inside the vanilla boss-bar slot")
    client = CLIENT.read_text(encoding="utf-8")
    # Drawing it from the fixed top HUD anchor would overlay other boss bars.
    assert "EndRiftBossBarHud.render(drawContext);" not in client
