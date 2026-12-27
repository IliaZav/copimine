"""Generate 11 original 16x16 Minecraft-style pixel-art PNG textures for CopiMine R89 brewing factory.
Zero external or Mojang assets — pure deterministic procedural pixel art matching CopiMine-Workshop sim.js.
"""
import math, struct, zlib
from pathlib import Path


def clamp(v, lo, hi):
    return lo if v < lo else (hi if v > hi else v)


def hash_px(x: int, y: int, s: int) -> float:
    n = (x * 374761393 + y * 668265263 + s * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFFFFFF) / 4294967295.0


def write_png(path: Path, w: int, h: int, pixels):
    """Write an RGBA PNG (pixels is h rows of w (r,g,b,a) tuples)."""
    raw = bytearray()
    for row in pixels:
        raw.append(0)
        for r, g, b, a in row:
            raw.extend((clamp(int(r), 0, 255), clamp(int(g), 0, 255), clamp(int(b), 0, 255), clamp(int(a), 0, 255)))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def hex_rgba(h: str, a: int = 255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def make_grid(w=16, h=16, fill=(0, 0, 0, 255)):
    return [[fill for _ in range(w)] for _ in range(h)]


def fill_rect(g, x0, y0, rw, rh, col):
    for j in range(y0, y0 + rh):
        if 0 <= j < len(g):
            for i in range(x0, x0 + rw):
                if 0 <= i < len(g[0]):
                    g[j][i] = col


def generate_all(out_dir: Path):
    # 1. boiler_iron.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            edge = i in (0, 15) or j in (0, 15)
            inner = i in (1, 14) or j in (1, 14)
            v = 48 + int(hash_px(i, j, 1) * 16)
            if edge:
                v -= 14
            elif inner and (i == 1 or j == 1):
                v += 12
            g[j][i] = (v, v + 3, v + 8, 255)
    for rx, ry in [(2, 2), (13, 2), (2, 13), (13, 13), (7, 2), (8, 13)]:
        fill_rect(g, rx, ry + 1, 2, 1, hex_rgba("#242830"))
        g[ry][rx] = hex_rgba("#8c94a3")
        if rx + 1 < 16:
            g[ry][rx + 1] = hex_rgba("#5c6370")
    write_png(out_dir / "boiler_iron.png", 16, 16, g)

    # 2. copper_pipe.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            seam = i in (0, 15) or j in (0, 15)
            hi = i == 1 or j == 1
            n = int(hash_px(i, j, 2) * 20) - 10
            r, gr, b = 186 + n, 108 + int(n * 0.65), 72 + int(n * 0.5)
            if seam:
                r, gr, b = r - 48, gr - 32, b - 24
            elif hi:
                r, gr, b = r + 28, gr + 20, b + 12
            if hash_px(i, j, 9) > 0.93:
                r, gr, b = 82, 148, 126
            g[j][i] = (clamp(r, 20, 255), clamp(gr, 20, 255), clamp(b, 20, 255), 255)
    for rx, ry in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        fill_rect(g, rx, ry, 2, 2, hex_rgba("#633420"))
        g[ry][rx] = hex_rgba("#e5a268")
    write_png(out_dir / "copper_pipe.png", 16, 16, g)

    # 3. copper_oxidized.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            seam = i in (0, 15) or j in (0, 15)
            n = int(hash_px(i, j, 3) * 20) - 10
            r, gr, b = 74 + n, 150 + n, 130 + n
            if seam:
                r, gr, b = r - 24, gr - 36, b - 30
            elif i == 1 or j == 1:
                r, gr, b = r + 18, gr + 22, b + 18
            if hash_px(i, j, 11) > 0.86:
                r, gr, b = 164, 98, 62
            g[j][i] = (clamp(r, 20, 255), clamp(gr, 20, 255), clamp(b, 20, 255), 255)
    write_png(out_dir / "copper_oxidized.png", 16, 16, g)

    # 4. brass_plate.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            seam = i in (0, 15) or j in (0, 15)
            n = int(hash_px(i, j, 4) * 22) - 11
            r, gr, b = 214 + n, 160 + int(n * 0.8), 76 + int(n * 0.5)
            if seam:
                r, gr, b = r - 56, gr - 44, b - 28
            elif i == 1 or j == 1:
                r, gr, b = r + 26, gr + 22, b + 16
            g[j][i] = (clamp(r, 20, 255), clamp(gr, 20, 255), clamp(b, 20, 255), 255)
    write_png(out_dir / "brass_plate.png", 16, 16, g)

    # 5. valve_iron.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            seam = i in (0, 15) or j in (0, 15)
            n = int(hash_px(i, j, 5) * 18) - 9
            r, gr, b = 172 + n, 60 + int(n * 0.5), 46 + int(n * 0.4)
            if seam:
                r, gr, b = r - 46, gr - 22, b - 18
            elif i == 1 or j == 1:
                r, gr, b = r + 28, gr + 16, b + 12
            g[j][i] = (clamp(r, 20, 255), clamp(gr, 20, 255), clamp(b, 20, 255), 255)
    write_png(out_dir / "valve_iron.png", 16, 16, g)

    # 6. wood_paddle.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            grain = math.sin(i * 1.3 + hash_px(i, j, 6) * 1.2) * 10
            n = int(hash_px(i, j, 7) * 14) - 7 + int(grain)
            r, gr, b = 138 + n, 94 + int(n * 0.7), 56 + int(n * 0.5)
            if i in (0, 15) or j in (0, 15):
                r, gr, b = r - 28, gr - 20, b - 14
            g[j][i] = (clamp(r, 20, 255), clamp(gr, 20, 255), clamp(b, 20, 255), 255)
    fill_rect(g, 0, 6, 16, 3, hex_rgba("#3b404a"))
    fill_rect(g, 2, 7, 2, 1, hex_rgba("#636a78"))
    fill_rect(g, 12, 7, 2, 1, hex_rgba("#636a78"))
    write_png(out_dir / "wood_paddle.png", 16, 16, g)

    # 7. barometer_dial.png (crisp 16x16 Minecraft pixel-art dial!)
    g = make_grid(fill=hex_rgba("#2a221b"))
    fill_rect(g, 1, 1, 14, 14, hex_rgba("#a87432"))
    fill_rect(g, 2, 1, 12, 1, hex_rgba("#d49b4b"))
    fill_rect(g, 1, 2, 1, 12, hex_rgba("#d49b4b"))
    fill_rect(g, 2, 14, 12, 1, hex_rgba("#63411e"))
    fill_rect(g, 14, 2, 1, 12, hex_rgba("#63411e"))
    fill_rect(g, 2, 2, 12, 12, hex_rgba("#3c2f23"))
    fill_rect(g, 3, 3, 10, 10, hex_rgba("#ece3cc"))
    fill_rect(g, 3, 3, 10, 1, hex_rgba("#ddd2b5"))
    fill_rect(g, 3, 3, 1, 10, hex_rgba("#ddd2b5"))
    fill_rect(g, 4, 4, 8, 8, hex_rgba("#f7f2e3"))
    for cx, cy in [(3, 3), (12, 3), (3, 12), (12, 12)]:
        g[cy][cx] = hex_rgba("#63411e")
    for gx, gy in [(4, 8), (4, 7), (4, 6), (5, 5), (6, 4), (7, 4)]:
        g[gy][gx] = hex_rgba("#2ea860")
    for ax, ay in [(8, 4), (9, 4), (10, 5)]:
        g[ay][ax] = hex_rgba("#e59c24")
    for rx, ry in [(11, 6), (11, 7), (11, 8)]:
        g[ry][rx] = hex_rgba("#d63329")
    fill_rect(g, 5, 10, 6, 1, hex_rgba("#5c4a35"))
    g[5][5] = hex_rgba("#ffffff")
    g[5][6] = hex_rgba("#ffffff")
    for rx, ry in [(1, 1), (14, 1), (1, 14), (14, 14)]:
        g[ry][rx] = hex_rgba("#241c15")
    write_png(out_dir / "barometer_dial.png", 16, 16, g)

    # 8. brew_liquid.png (white/grey wavy pixel surface tinted live by vertex color!)
    g = make_grid()
    for j in range(16):
        for i in range(16):
            wave = math.sin((i + j) * 0.75) * 14 + math.cos((i - j) * 0.9) * 10
            n = int(hash_px(i, j, 8) * 20) - 10
            v = clamp(int(218 + wave + n), 165, 255)
            g[j][i] = (v, v, v, 255)
    for fx, fy in [(2, 3), (3, 3), (9, 6), (10, 6), (5, 11), (12, 12), (13, 12)]:
        g[fy][fx] = (255, 255, 255, 255)
    write_png(out_dir / "brew_liquid.png", 16, 16, g)

    # 9. crystal_facet.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            diag = abs(((i + j) % 8) - 4)
            v = clamp(192 + diag * 14 + int(hash_px(i, j, 12) * 16), 155, 255)
            g[j][i] = (v, v, v, 255)
    fill_rect(g, 2, 2, 3, 2, (255, 255, 255, 255))
    fill_rect(g, 10, 8, 2, 3, (255, 255, 255, 255))
    write_png(out_dir / "crystal_facet.png", 16, 16, g)

    # 10. herb_bundle.png
    g = make_grid()
    for j in range(16):
        for i in range(16):
            n = int(hash_px(i, j, 13) * 26) - 13
            vein = 18 if (i + j) % 5 == 0 else 0
            v = clamp(198 + n + vein, 145, 255)
            g[j][i] = (v, v, v, 255)
    fill_rect(g, 0, 7, 16, 2, hex_rgba("#c49a58"))
    write_png(out_dir / "herb_bundle.png", 16, 16, g)

    # 11. soot_stain.png (transparent blocky pixel blotch)
    g = make_grid(fill=(0, 0, 0, 0))
    for j in range(16):
        for i in range(16):
            dx, dy = (i - 7.5) / 7.5, (j - 7.5) / 7.5
            d = math.hypot(dx, dy)
            h = hash_px(i, j, 14)
            if d < 0.85 and h > d * 0.85:
                a = int(clamp(0.85 - d * 0.65, 0.2, 0.85) * 255)
                v = int(70 + h * 55)
                g[j][i] = (v, v + 8, v + 4, a)
    write_png(out_dir / "soot_stain.png", 16, 16, g)
    print(f"GENERATED 11 pixel-art brew textures in {out_dir}")


if __name__ == "__main__":
    generate_all(Path(__file__).resolve().parent / "assets/copimine/textures/brew")
