"""Generate the original W6 munition UV atlas. No billboard or pre-rendered item silhouette."""
import math
from pathlib import Path
import struct
import zlib

SIZE = 128
TILE = 32


def noise(x, y, seed):
    n = (x * 7141) ^ (y * 19217) ^ ((seed + 11) * 2749)
    return ((n ^ (n >> 5)) * 0x45D9F3B >> 11) & 31


def pixel(x, y):
    i = (y // TILE) * 4 + x // TILE
    x = max(1, min(30, x % TILE))
    y = max(1, min(30, y % TILE))
    grain = noise(x, y, i)
    wave = math.sin(y * .37 + math.sin(x * .2) * 1.4)
    if i == 0:  # ash shaft, fine fibres and longitudinal grain
        band = (x + (y // 7) % 2) % 6
        rgb = (131 + grain + band * 6, 79 + grain // 2 + band * 5, 37 + grain // 4 + band * 3)
    elif i == 1:  # pale wrapped bone
        tie = (x + y * 2) % 19 <= 1
        rgb = (197 + grain - 49 * tie, 170 + grain - 43 * tie, 126 + grain - 34 * tie)
    elif i in (2, 3):  # overlapping individual feather barbs and the quill
        side = 15 - x
        barb = (abs(side) + y * 2) % 11
        quill = abs(side) < 2
        if quill:
            rgb = (221 - grain, 165 - grain, 108 - grain)
        elif i == 2:
            rgb = (91 + 7 * barb + grain, 39 + 3 * barb + grain // 3, 32 + 2 * barb)
        else:
            rgb = (39 + 3 * barb + grain // 3, 83 + 6 * barb + grain // 2, 79 + 7 * barb + grain // 3)
    elif i in (4, 5):  # cut iron, with lighter millstripes and a hammered black finish
        brush = (y % 7 == 0) * 23 + (int((x + y) / 8) % 3) * 8
        k = (127 if i == 4 else 69) + brush + grain
        rgb = (k - 6, k + 1, k + 9)
    elif i in (6, 11):  # bronze and copper have visibly different weathering
        scrape = (x + 2 * y) % 23 in (0, 1)
        if i == 6:
            rgb = (146 + grain + scrape * 38, 101 + grain + scrape * 34, 52 + grain // 2 + scrape * 22)
        else:
            patina = (x // 5 + y // 6) % 3 == 2 and grain > 16
            rgb = (104 + grain, 155 + grain // 2, 148 + grain // 2) if patina else (
                172 + grain + 27 * scrape, 88 + grain + 14 * scrape, 56 + grain // 2 + 11 * scrape)
    elif i == 7:  # ring casting, recessed borders, individually peened rivets
        rivet = min(abs(x - 8), abs(x - 23)) ** 2 + (y - 16) ** 2
        if rivet < 8:
            rgb = (117 + grain * 2, 108 + grain * 2, 91 + grain * 2)
        elif rivet < 16 or y in (4, 27):
            rgb = (44 + grain, 43 + grain, 47 + grain)
        else:
            rgb = (89 + grain, 98 + grain, 109 + grain)
    elif i == 8:  # fracture changes direction between neighboring stone strata
        chipped = (x + (y // 8) * 7) % 21 <= 1 or (y % 9 == 0 and x % 9 > 2)
        k = 101 + grain * 2 - 27 * chipped + ((x // 4 + y // 5) % 3) * 8
        rgb = (k + 12, k + 4, k - 10)
    elif i == 9:  # stacked, weathered terracotta retainer
        edge = y in (4, 26) or x in (4, 27)
        gouge = (x - (y // 3) * 2) % 13 < 2
        rgb = (143 + grain + edge * 35, 83 + grain + edge * 27 - gouge * 12, 57 + grain // 2 + edge * 12)
    elif i == 10:  # wick plug woven back on itself, with two pinprick embers
        ember = ((x - 14) ** 2 + (y - 17) ** 2 < 9 or (x - 11) ** 2 + (y - 22) ** 2 < 4)
        weave = (x // 3 + y // 3) % 2
        rgb = (245, 157 + grain, 49) if ember else (92 + grain + weave * 16, 59 + grain + weave * 16, 30 + grain)
    elif i == 12:  # opaque grit flecks over sparse, almost grey ceramic dust
        return (180 + grain, 160 + grain, 130 + grain, 85 + grain * 4)
    elif i == 13:  # cool smoke, softer but cut through by individual vapour rails
        return (111 + grain, 166 + grain, 173 + grain, int(133 + 40 * wave) + grain)
    elif i == 14:  # warm slag and ember filament
        hot = abs(x - 15) <= 4 or ((x + y * 3) % 23 == 0)
        return (249, 183 + grain, 72 + grain, 225) if hot else (225 + grain, 83 + grain * 2, 38 + grain, 145 + grain * 3)
    else:
        quill = abs(x - 15) <= 1
        return (219 + grain, 201 + grain, 160 + grain, 200 + grain) if quill else (172 + grain, 149 + grain, 116 + grain, 100 + grain * 4)
    return (*(max(0, min(255, v)) for v in rgb), 255)


def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data))


def atlas():
    raw = b''.join(b'\0' + bytes(max(0, min(255, n)) for x in range(SIZE) for n in pixel(x, y)) for y in range(SIZE))
    header = struct.pack('>IIBBBBB', SIZE, SIZE, 8, 6, 0, 0, 0)
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', header) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')


if __name__ == '__main__':
    dest = Path(__file__).resolve().parents[2] / 'resourcepacks/src/assets/copimine/textures/effect/siege_munitions.png'
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(atlas())
    print(dest)
