from fastapi import HTTPException

import pytest

from backend import mapart


def _png():
    import io

    from PIL import Image

    out = io.BytesIO()
    Image.new("RGB", (4, 4), (10, 200, 90)).save(out, format="PNG")
    return out.getvalue()


def test_broken_png_is_a_client_error_not_a_server_crash(monkeypatch):
    # Exercise the actual decoder and its HTTP boundary, including the old CRC case.
    good = _png()
    broken = good[:40] + b"\x00" * 8 + good[48:]
    monkeypatch.setattr(mapart, "scan", lambda raw: None)
    with pytest.raises(HTTPException) as caught:
        mapart.store(None, None, None, "Ошибка", 1, 1, broken)
    assert caught.value.status_code == 422
    assert caught.value.detail["code"] == "invalid"


def test_valid_png_passes_scanner_then_map_palette(monkeypatch):
    raw = _png()
    scanned = []
    monkeypatch.setattr(mapart, "scan", scanned.append)
    monkeypatch.setattr(mapart, "store_pixels", lambda *args: args[-1])
    pixels = mapart.store(None, None, None, "Зелёный", 2, 1, raw)
    assert scanned == [raw]
    assert len(pixels) == 2 * 128 * 128
    tiles = list(mapart.split_tiles(pixels, 2, 1))
    assert [(x,y) for x,y,_ in tiles] == [(0,0),(1,0)]
    for _,_,tile in tiles:
        assert mapart.palette.preview(tile).startswith(b"\x89PNG")


@pytest.mark.parametrize("title", [
    "   ", "___", "A"*27, "Маяк\n", "Тест\u200b", "Дом§a", "Море/залив",
    "<озеро>", "юг&север", "Тест.ру", "Тест{}", "Фото|весна", "а\x00б", 42, None,
])
def test_title_is_restricted_plain_text(title):
    with pytest.raises(HTTPException) as caught:
        mapart.photo_title(title)
    assert caught.value.status_code == 400
    assert caught.value.detail["code"] == "title"


def test_title_keeps_supported_characters_and_normalizes_unicode():
    assert mapart.photo_title("  Е\u0308лка на Cape-2_4  ") == "Ёлка на Cape-2_4"
    assert mapart.photo_title("Я"*26) == "Я"*26
