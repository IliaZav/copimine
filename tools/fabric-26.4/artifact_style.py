"""Small original item sprites in the same nearest-neighbour pixel grid as vanilla."""
import struct
import zlib

from gate_assets import chunk

# Eight remedies get distinct colored wax stamps. The recipe bodies remain server-side.
SEALS = {
    "feta": ("6b70a1", "c0ccf1", "cross"), "kola": ("70383a", "dc8060", "bar"),
    "girion": ("336251", "88d3a7", "diamond"), "sbp": ("8a512f", "fbc776", "bar"),
    "sos": ("484966", "bbafea", "cross"), "drun": ("834d68", "ff9ed6", "diamond"),
    "chups": ("853555", "f97a9f", "bar"), "borshevik": ("4c5d31", "c9d674", "cross"),
}
SCULPTURES = {"angel_wings", "night_cloak", "lost_compass", "miner_pickaxe"}
HANDHELD = {
    "batin_remen_sudnogo_dnya", "nu_ty_i_nakopal_blyat_pickaxe", "kosa_nalogovoy_inspekcii",
    "zhilorez_pickaxe", "miner_pickaxe", "smena_bez_perekura_pickaxe", "copimine_miner_pickaxe",
    "zmei_gorynych", "lesnoy_bespredel_axe", "kopatel_transhey_shovel", "fermer_bez_sna_hoe",
    "dezhurniy_argument_sword", "craftsman_hammer",
}


def icon(item):
    size = 24
    pixels = {}
    dark = "231a2b"

    def dot(x, y, color):
        if 0 <= x < size and 0 <= y < size:
            pixels[x, y] = bytes.fromhex(color + "ff")

    def line(color, *path):
        for (x, y), (a, b) in zip(path, path[1:]):
            n = max(abs(a - x), abs(b - y), 1)
            for i in range(n + 1):
                dot(round(x + (a - x) * i / n), round(y + (b - y) * i / n), color)

    def poly(color, *path):
        from math import ceil, floor
        line(color, *path, path[0])
        for y in range(size):
            ends = sorted(x + (a - x) * (y - b) / (d - b)
                          for (x, b), (a, d) in zip(path, path[1:] + path[:1])
                          if min(b, d) <= y < max(b, d))
            for l, r in zip(ends[::2], ends[1::2]):
                for x in range(ceil(l), floor(r) + 1):
                    dot(x, y, color)

    def rect(color, left, top, right, bottom):
        for y in range(top, bottom + 1):
            for x in range(left, right + 1):
                dot(x, y, color)

    if item == "angel_wings":
        for mirror in (False, True):
            def feather(color, *points):
                poly(color, *((23-x if mirror else x, y) for x, y in points))
            feather("312d45",(11,7),(8,5),(2,2),(1,4),(1,10),(4,16),(7,19),(11,19),(12,15))
            feather("798eb1",(11,8),(3,4),(2,9),(5,15),(8,18),(11,17))
            feather("b9d1da",(3,4),(10,8),(10,13),(6,12),(3,9))
            feather("f9edcd",(3,4),(8,7),(8,10),(4,8))
            feather("dce5d9",(4,10),(8,12),(10,11),(10,15),(8,16))
        rect(dark,10,9,13,16)
        rect("bf894d",11,10,12,15); dot(11,10,"ffdf89")
    elif item == "night_cloak":
        poly(dark,(7,2),(17,2),(20,6),(22,18),(18,21),(11,20),(6,22),(2,20),(5,6))
        poly("3b3459",(7,4),(16,4),(19,7),(20,17),(17,20),(10,18),(5,20),(4,19))
        poly("625480",(8,5),(12,5),(11,15),(7,19),(5,20))
        poly("4b416e",(15,5),(18,8),(20,17),(17,18),(15,12))
        poly("171826",(8,4),(16,4),(16,7),(12,9),(8,7))
        line("86b1c2",(7,5),(9,7),(11,8),(14,8),(17,6))
        dot(12,9,"e7dfc7"); dot(12,10,"89c3cd"); dot(18,16,"a8abd0")
    elif item == "lost_compass":
        poly(dark,(9,1),(14,1),(16,4),(20,6),(22,11),(21,17),(17,21),(6,21),(2,17),(1,11),(4,6),(8,4))
        poly("7a7785",(8,5),(15,5),(20,8),(21,13),(18,18),(15,20),(7,20),(3,16),(2,11),(5,7))
        poly("302f45",(8,7),(15,7),(18,10),(18,15),(15,18),(8,18),(5,15),(5,10))
        line("c5c6ce",(8,6),(15,6),(19,9)); line("9aa5b8",(3,12),(5,8),(8,6))
        rect("65818f",10,2,13,4)
        poly("69b8c2",(7,15),(11,10),(16,8),(13,14))
        poly("d79d62",(15,9),(13,14),(7,16),(10,13)); dot(11,12,"fff4d4")
    elif item == "miner_pickaxe":
        poly(dark,(3,18),(12,8),(8,7),(5,8),(3,6),(7,3),(16,3),(20,6),(21,13),(18,15),(16,10),(6,22),(3,22),(2,21))
        line("806249",(4,21),(15,8)); line("ba9667",(3,20),(14,8))
        poly("4f5c69",(4,6),(7,4),(15,4),(19,7),(20,13),(18,13),(16,8),(8,6),(5,7))
        line("a3b6b9",(6,5),(9,4),(14,5),(17,6),(18,8)); line("e6c374",(5,6),(8,5))
        rect("478d77",14,7,16,9); dot(15,7,"a5ecd2")
    elif item.startswith("narcotic_recipe_"):
        wax, shine, mark = SEALS[item.removeprefix("narcotic_recipe_")]
        poly("3d2531",(5,2),(19,3),(21,6),(19,18),(17,22),(3,20),(2,16),(4,9))
        poly("c49666",(6,3),(18,4),(20,6),(18,17),(16,20),(4,19),(4,16),(5,9))
        poly("ecd2a2",(6,4),(17,5),(19,6),(17,15),(15,17),(5,16),(6,12))
        line("9d745c",(8,8),(14,9)); line("9d745c",(7,11),(12,11)); line("9d745c",(7,13),(10,13))
        poly(wax,(13,12),(18,12),(20,15),(19,19),(16,21),(12,19),(11,15))
        if mark == "cross":
            line(shine,(13,16),(18,16));line(shine,(15,14),(15,18))
        elif mark == "bar":
            line(shine,(13,17),(18,16)); dot(17,14,shine)
        else:
            line(shine,(13,16),(15,14),(18,16),(16,18),(13,16))
    else:
        raise ValueError(f"No authored icon for {item}")

    raw = b"".join(b"\0" + b"".join(pixels.get((x,y),b"\0"*4) for x in range(size)) for y in range(size))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR",struct.pack(">IIBBBBB",size,size,8,6,0,0,0))
            + chunk(b"IDAT",zlib.compress(raw,9)) + chunk(b"IEND",b""))


# Standard humanoid outer-layer UV regions, 64x32: head front x8..15/y8..15;
# body front x20..27/y20..31; right shoulder x44..47/y20..31.
EQUIPMENT = ("helmet_foreman", "vest_tank", "vest_treasurer")


def equipment_overlay(asset):
    palette = {
        "helmet_foreman": ("5d5136", "b98441", "fbc776", "fff0ba"),
        "vest_tank": ("273631", "657760", "96a48a", "c6cfa8"),
        "vest_treasurer": ("523a2a", "966542", "dbac59", "fae0aa"),
    }[asset]
    sprite = {
        "helmet_foreman": (8, 8, ["00011000", "00133200", "11233211", "02111120"]),
        "vest_tank": (20, 20, ["21100112", "11222211", "12311321", "12211221",
                              "11322311", "01122110", "00111100", "00011000"]),
        "vest_treasurer": (20, 20, ["21000012", "12022021", "12311321", "00233200",
                                   "01233210", "11122111", "22211222", "01122110"]),
    }[asset]
    width, height = 64, 32
    # Zero in the pattern is transparent; leave the base Minecraft material and trim intact.
    pixels = {}
    x0, y0, rows = sprite
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != "0":
                pixels[x0+x,y0+y]=bytes.fromhex(palette[int(ch)] + "ff")
    if asset == "vest_tank":
        for x, y, color in [(44,21,1),(45,21,2),(46,21,2),(47,21,1),(45,22,3),(46,22,1)]:
            pixels[x,y]=bytes.fromhex(palette[color]+"ff")
    raw=b"".join(b"\0"+b"".join(pixels.get((x,y),b"\0"*4) for x in range(width)) for y in range(height))
    return (b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",width,height,8,6,0,0,0))
            +chunk(b"IDAT",zlib.compress(raw,9))+chunk(b"IEND",b""))
