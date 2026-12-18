"""PNG normalization and a local flat front view using the game's pixel layout."""
from io import BytesIO

from PIL import Image, UnidentifiedImageError
from .security import fail

MAX_BYTES = 64 * 1024


def clean_png(data):
    if not isinstance(data, bytes) or len(data) < 33 or not data.startswith(b"\x89PNG\r\n\x1a\n"):
        fail(400, "invalid_skin", "Нужен корректный файл PNG.")
    if len(data) > MAX_BYTES:
        fail(400, "skin_too_large", "Скин больше 64 КБ.")
    try:
        with Image.open(BytesIO(data), formats=["PNG"]) as source:
            if source.size not in {(64, 64), (64, 32)} or getattr(source, "n_frames", 1) != 1:
                fail(400, "invalid_skin", "Выберите неподвижный PNG 64×64 или 64×32.")
            width, height = source.size
            source.load()
            image = source.convert("RGBA")
            buffer = BytesIO()
            image.save(buffer, "PNG", optimize=True)
            return buffer.getvalue(), width, height
    except (OSError, ValueError, SyntaxError, UnidentifiedImageError, Image.DecompressionBombError):
        fail(400, "invalid_skin", "PNG повреждён. Пересохраните его и попробуйте снова.")


def front(data, slim):
    """Actual front texels, not a third-party skin lookup for uploaded files."""
    with Image.open(BytesIO(data), formats=["PNG"]) as uv:
        if uv.size not in {(64, 32), (64, 64)}:
            return b""
        classic = uv.height == 32
        uv = uv.convert("RGBA")
        arms = 3 if slim and not classic else 4
        image = Image.new("RGBA", (16, 32))

        def part(x, y, w, h, dx, dy, mirror=False, overlay=False):
            area = uv.crop((x, y, x + w, y + h))
            if mirror:
                area = area.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            if not overlay:
                area.putalpha(255)
            image.alpha_composite(area, (dx, dy))

        part(8, 8, 8, 8, 4, 0)
        part(40, 8, 8, 8, 4, 0, overlay=True)
        part(20, 20, 8, 12, 4, 8)
        part(44, 20, arms, 12, 4-arms, 8)
        part(44 if classic else 36, 20 if classic else 52, arms, 12, 12, 8, mirror=classic)
        part(4, 20, 4, 12, 4, 20)
        part(4 if classic else 20, 20 if classic else 52, 4, 12, 8, 20, mirror=classic)
        if not classic:
            part(20, 36, 8, 12, 4, 8, overlay=True)
            part(44, 36, arms, 12, 4-arms, 8, overlay=True)
            part(52, 52, arms, 12, 12, 8, overlay=True)
            part(4, 36, 4, 12, 4, 20, overlay=True)
            part(4, 52, 4, 12, 8, 20, overlay=True)
        b = BytesIO()
        image.resize((96, 192), Image.Resampling.NEAREST).save(b, "PNG")
        return b.getvalue()
