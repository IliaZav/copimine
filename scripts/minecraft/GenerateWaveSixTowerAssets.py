"""Generate the Wave 6 siege tower display meshes and their shared pixel atlas."""
import argparse
import io
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[2] / "tools/minecraft-26.3/client/src/main/resources/assets/copimineclient"
DIRECTIONS = ("north", "south", "east", "west", "up", "down")
TILES = {
    "stone": (0, 0, (57, 48, 71), (113, 96, 130)),
    "metal": (1, 0, (45, 37, 56), (130, 116, 144)),
    "amethyst": (2, 0, (102, 47, 150), (232, 179, 255)),
    "ember": (3, 0, (162, 50, 25), (255, 204, 100)),
    "bone": (0, 1, (116, 107, 124), (222, 209, 195)),
    "fracture": (1, 1, (61, 43, 73), (224, 122, 240)),
    "brass": (2, 1, (111, 73, 56), (231, 154, 87)),
    "bore": (3, 1, (27, 21, 33), (75, 58, 84)),
}


def box(lo, hi, material, angle=0, axis="z"):
    u, v, *_ = TILES[material]
    data = {"from": lo, "to": hi, "faces": {
        side: {"texture": "#siege", "uv": [u * 4, v * 4, u * 4 + 4, v * 4 + 4]}
        for side in DIRECTIONS
    }}
    if angle:
        data["rotation"] = {"angle": angle, "axis": axis, "origin": [8, 8, 8]}
    return data


def studs(x1, x2, y1, y2, z=13):
    return [box([x, y, z], [x + 1, y + 1, z + 1], "bone")
            for x in (x1, x2) for y in (y1, y2)]


def plate(tile, frame):
    return [box([0, 1, 1], [16, 15, 7], "stone"),
            box([1, 2, 7], [15, 14, 11], frame),
            box([3, 4, 11], [13, 12, 13], tile)] + studs(2, 13, 3, 12, 10)


def models():
    return {
        "rib": [
            box([1, 0, 0], [15, 16, 6], "stone"),
            box([0, 0, 6], [3, 16, 11], "metal"),
            box([13, 0, 6], [16, 16, 11], "metal"),
            box([5, 1, 5], [11, 15, 12], "fracture"),
            *[box([2, y, 7], [14, y + 1, 13], "metal") for y in (0, 5, 10, 15)],
        ],
        "crest": [
            box([0, 1, 0], [16, 15, 8], "metal"),
            box([3, 3, 5], [13, 13, 12], "stone", 45),
            box([5, 5, 9], [11, 11, 16], "amethyst", 45),
            *studs(1, 14, 2, 13, 8),
        ],
        "forge": plate("ember", "brass") + [
            *[box([x, 3, 12], [x + 1, 13, 16], "metal") for x in (4, 7, 10)],
            box([1, 0, 7], [15, 2, 16], "brass"),
        ],
        "fracture": plate("fracture", "metal") + [
            box([3, 6, 12], [7, 8, 14], "stone", 22.5),
            box([9, 9, 12], [12, 13, 15], "stone", -22.5),
        ],
        "brace": [
            box([1, 0, 0], [4, 16, 10], "metal"),
            box([12, 0, 0], [15, 16, 10], "metal"),
            box([7, 0, 8], [9, 16, 13], "brass", 45),
            box([7, 0, 8], [9, 16, 13], "brass", -45),
            box([5, 6, 10], [11, 10, 15], "bone"),
            *studs(2, 13, 1, 14, 10),
        ],
        "cannon": [
            box([2, 2, 0], [14, 14, 8], "stone"),
            box([3, 4, 7], [13, 12, 10], "bore"),
            box([2, 2, 7], [14, 5, 16], "metal"),
            box([2, 11, 7], [14, 14, 16], "metal"),
            box([2, 5, 7], [5, 11, 16], "metal"),
            box([11, 5, 7], [14, 11, 16], "metal"),
            box([1, 1, 13], [15, 3, 16], "brass"),
            box([1, 13, 13], [15, 15, 16], "brass"),
            box([1, 3, 13], [3, 13, 16], "brass"),
            box([13, 3, 13], [15, 13, 16], "brass"),
        ],
        "ledge": plate("amethyst", "metal") + [box([1, 13, 6], [15, 16, 15], "bone")],
    }


def texture():
    rng = random.Random(6306)
    image = Image.new("RGB", (64, 64), (43, 34, 51))
    for name, (column, row, base, trim) in TILES.items():
        tile = Image.new("RGB", (16, 16))
        tile_draw = ImageDraw.Draw(tile)
        for y in range(16):
            for x in range(16):
                noise = rng.randint(-10, 10) + (4 if y < 5 else -5 if y >= 12 else 0)
                tile.putpixel((x, y), tuple(max(0, min(255, shade + noise)) for shade in base))
        if name != "bore":
            tile_draw.line([(1, 13), (1, 1), (14, 1)], fill=trim)
            tile_draw.line([(14, 2), (14, 14), (2, 14)], fill=tuple(shade // 2 for shade in base))
        if name in {"fracture", "ember", "amethyst"}:
            tile_draw.line([(2, 10), (6, 5), (8, 9), (12, 4), (13, 5)], fill=trim, width=2)
            tile_draw.line([(8, 9), (7, 12), (10, 13)], fill=trim)
        elif name == "stone":
            tile_draw.line([(2, 6), (14, 6)], fill=(37, 30, 43))
            tile_draw.line([(2, 11), (14, 11)], fill=(37, 30, 43))
            tile_draw.line([(5, 2), (5, 5)], fill=(40, 35, 44))
            tile_draw.line([(10, 7), (10, 10)], fill=(40, 35, 44))
        elif name in {"metal", "brass", "bone"}:
            for x, y in ((3, 4), (12, 4), (3, 12), (12, 12)):
                tile_draw.point((x, y), fill=trim)
        image.paste(tile, (column * 16, row * 16))
    out = io.BytesIO()
    image.save(out, format="PNG")
    return out.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    check = parser.parse_args().check
    outputs = {"textures/item/end_rift_siege_tower.png": texture()}
    for part, elements in models().items():
        name = f"siege_{part}"
        outputs[f"models/item/{name}.json"] = {
            "textures": {"siege": "copimineclient:item/end_rift_siege_tower", "particle": "#siege"},
            "elements": elements,
        }
        outputs[f"items/{name}.json"] = {
            "model": {"type": "minecraft:model", "model": f"copimineclient:item/{name}"},
        }
    for name, data in outputs.items():
        path = ASSETS / name
        if isinstance(data, bytes):
            raw = data
        elif "elements" in data:
            rows = ",\n".join("    " + json.dumps(part, separators=(",", ":")) for part in data["elements"])
            raw = ('{\n  "textures": ' + json.dumps(data["textures"]) + ',\n  "elements": [\n'
                   + rows + "\n  ]\n}\n").encode()
        else:
            raw = (json.dumps(data, indent=2) + "\n").encode()
        if check:
            if not path.is_file() or path.read_bytes() != raw:
                raise SystemExit(f"stale siege tower asset: {name}")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(raw)


if __name__ == "__main__":
    main()
