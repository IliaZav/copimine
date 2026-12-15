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


def test_the_four_crowns_atlas_is_the_real_shipped_form_indicator():
    """The compact bar shows one authored crown per approved ground phase.

    The 2026-11-29 redesign replaced the 128x128 head portrait with a four-form
    crown sheet. The sampling rectangle in the renderer and the shipped PNG
    must describe the same grid: a five-frame sheet or a stale 32-pixel step
    would silently shift every form after the first, and a missing file would
    leave the bar with no phase mark at all.
    """
    source = HUD.read_text(encoding="utf-8")
    name = "rift_four_crowns.png"
    assert name in source, "the crown atlas is not sampled by the actual HUD"
    assert re.search(r"GUI_TEXTURED\s*,\s*CROWNS", source), (
        "the HUD must blit the crown atlas, not a removed portrait")
    grid = re.search(r"(\d+)\+2\*pop,(\d+)\+2\*pop,(\d+),(\d+),(\d+),(\d+)\);", source)
    assert grid, "the crown blit must keep an explicit sampling rectangle"
    size, y, frame_w, frame_h, sheet_w, sheet_h = (int(value) for value in grid.groups())

    asset = (ROOT / "tools/minecraft-26.3/client/src/main/resources/assets"
             / "copimineclient/textures/gui" / name)
    image = Image.open(asset)
    assert image.mode == "RGBA"
    assert image.size == (sheet_w, sheet_h), (
        f"the HUD samples {sheet_w}x{sheet_h} but the sheet ships as {image.size}")
    assert sheet_h == frame_h == 32 and sheet_w == 4 * frame_w, (
        "the sheet must hold exactly four 32-pixel crown frames")

    # Four authored marks, not one hue-swapped cell repeated across the sheet.
    cells = {image.crop((index * frame_w, 0, index * frame_w + frame_w, frame_h)).tobytes()
             for index in range(4)}
    assert len(cells) == 4, "the four phase forms are a hue swap, not authored marks"
    assert image.getchannel("A").getextrema() == (0, 255), (
        "the crown marks must be cut out, not a solid plate over the frame")

    forms = re.findall(r'"(?:I|II|III|IV)\s+[А-ЯЁ ]+"', source)
    assert len(forms) == 4, f"four form names must pair with four frames, got {forms}"


def test_compact_bossbar_renderer_is_reachable_from_the_vanilla_slot():
    source = MIXIN.read_text(encoding="utf-8")
    assert "EndRiftBossBarHud.render(context, x, y);" in source, (
        "the compact renderer must be called inside the vanilla boss-bar slot")
    client = CLIENT.read_text(encoding="utf-8")
    # Drawing it from the fixed top HUD anchor would overlay other boss bars.
    assert "EndRiftBossBarHud.render(drawContext);" not in client
