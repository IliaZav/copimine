"""Decode a bounded local PNG/JPEG and throw away the source and all metadata."""
from io import BytesIO
from pathlib import Path
import json
from PIL import Image, ImageOps

SIDE=128
PIXELS=SIDE*SIDE
UPPER_BYTES=1024*1024
MAX_SIDE=2048
MAX_AREA=MAX_SIDE*MAX_SIDE
PADDING=(32,34,32)
PALETTE=tuple(None if p is None else tuple(p) for p in json.loads(
    Path(__file__).with_name("photo_palette_264.json").read_text(encoding="ascii")))
if len(PALETTE)!=256:
    raise RuntimeError("Map palette is not the expected version")
_VALID=tuple(i for i,c in enumerate(PALETTE) if c is not None)
_EXPANDED=_VALID+(_VALID[0],)*(256-len(_VALID))
_REMAP=bytes(_EXPANDED)
_PALETTE_RGB=bytes(c for i in _EXPANDED for c in PALETTE[i])
_NATIVE_RGB=bytes(c for n in PALETTE for c in (n or (0,0,0)))
_VALID_SET=frozenset(_VALID)

def normalize(source:bytes, cols=1, rows=1)->bytes:
    if not 0<len(source)<=UPPER_BYTES:
        raise ValueError("Файл должен быть не больше 1 МБ.")
    try:
        # Pillow's format allowlist prevents invoking unrelated decoders.
        with Image.open(BytesIO(source),formats=("PNG","JPEG")) as img:
            width,height=img.size
            if (min(width,height)<1 or max(width,height)>MAX_SIDE or
                    width*height>MAX_AREA or getattr(img,"n_frames",1)!=1):
                raise ValueError("Одно изображение PNG или JPEG размером до 2048 × 2048.")
            img.load()
            rgba=ImageOps.exif_transpose(img).convert("RGBA")
            rgba=rgba.resize((cols*SIDE,rows*SIDE),Image.Resampling.LANCZOS)
            target=Image.new("RGB",rgba.size,PADDING)
            target.paste(rgba,(0,0),rgba.getchannel("A"))
            palette=Image.new("P",(1,1))
            palette.putpalette(_PALETTE_RGB)
            # A restrained ordered source is preferable to a very noisy game map.
            return target.quantize(palette=palette,dither=Image.Dither.NONE).tobytes().translate(_REMAP)
    except (OSError,SyntaxError,Image.DecompressionBombError) as err:
        raise ValueError("Не удалось открыть PNG или JPEG.") from err

def preview(pixels:bytes)->bytes:
    if len(pixels)!=PIXELS or not set(pixels).issubset(_VALID_SET):
        raise ValueError("Некорректная палитра игровой карты.")
    img=Image.frombytes("P",(SIDE,SIDE),pixels)
    img.putpalette(_NATIVE_RGB)
    buf=BytesIO()
    img.convert("RGB").save(buf,"PNG",compress_level=4)
    return buf.getvalue()
