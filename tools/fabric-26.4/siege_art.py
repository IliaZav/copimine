"""Hand-authored pixel materials for the native Siege. Source PNGs stay read-only."""
from io import BytesIO
from pathlib import Path
import math
import random

from PIL import Image, ImageDraw

# Basalt, ashlar, bronze, cinders, timber, brass, grate, scale, scoria, bore,
# cordwork, carved stone, void, streaks, steel ribs, soot.
MATERIALS = (
    (38, 40, 45), (67, 63, 62), (118, 79, 45), (77, 51, 42),
    (56, 44, 36), (156, 110, 63), (61, 58, 57), (58, 51, 64),
    (57, 48, 47), (45, 46, 48), (108, 94, 83), (77, 69, 64),
    (23, 24, 29), (88, 65, 53), (79, 81, 80), (36, 34, 39),
)


def tone(c, offset):
    return tuple(max(0, min(255, v + offset)) for v in c)


def png(im):
    stream = BytesIO()
    im.save(stream, format="PNG", optimize=True)
    return stream.getvalue()


def masonry(tile):
    """16 visibly distinct materials. Two-pixel padding is owned by each tile."""
    c = MATERIALS[tile]
    rng = random.Random(1470 + tile)
    image = Image.new("RGB", (32, 32), c)
    p = image.load()
    for y in range(32):
        for x in range(32):
            # Real patches of stone, not television snow.
            d = ((x * 11 ^ y * 7) % 7 - 3) + ((x // 3 * 3 + y // 6 * 5 + tile) % 6 - 3) * 2
            p[x, y] = tone(c, d)
    dr = ImageDraw.Draw(image)
    if tile in (0, 1, 8, 11, 15):
        for row, y in enumerate((5, 14, 23, 31)):
            dr.line((0, y, 31, y), fill=tone(c, -14 if tile != 8 else -8))
            dr.line((0, y + 1, 31, y + 1), fill=tone(c, 9))
            for x in range(6 + row % 2 * 7, 32, 13):
                dr.line((x, max(0, y - 6), x, y), fill=tone(c, -10))
        for _ in range(14):
            x, y = rng.randrange(3, 29), rng.randrange(3, 30)
            dr.line((x, y, x + rng.randrange(1, 4), y), fill=tone(c, rng.choice((-8, 10))))
    elif tile in (2, 5, 9, 14):
        dr.rectangle((1, 1, 30, 30), outline=tone(c, -12))
        dr.line((2, 2, 29, 2), fill=tone(c, 27))
        dr.line((2, 2, 2, 29), fill=tone(c, 16))
        dr.line((2, 27, 29, 27), fill=tone(c, -13))
        for x, y in ((5, 5), (26, 5), (5, 26), (26, 26)):
            dr.rectangle((x, y, x + 1, y + 1), fill=tone(c, -20))
            dr.point((x, y), fill=tone(c, 31))
        for y in (8, 17, 24):
            x = rng.randrange(6, 14)
            dr.line((x, y, x + rng.randrange(7, 13), y), fill=tone(c, 9))
    elif tile == 3:
        # Copper in a fractured seam, deliberately painted material, not emissive.
        seam = [(0, 26), (8, 22), (13, 16), (12, 12), (21, 10), (26, 4), (31, 2)]
        dr.line(seam, fill=(40, 34, 31), width=3)
        dr.line(seam, fill=(130, 82, 47), width=1)
        dr.line(((13, 16), (23, 17), (31, 12)), fill=(86, 54, 36), width=1)
    elif tile in (4, 6, 7, 10, 12, 13):
        for j in range(3, 32, 5):
            if tile == 10:
                dr.line((0, j, 31, j + 4), fill=tone(c, -19), width=1)
                dr.line((0, j + 1, 31, j + 5), fill=tone(c, 13), width=1)
            elif tile == 6:
                dr.line((j, 0, j, 31), fill=(31, 28, 29), width=2)
                dr.line((j+2, 0, j+2, 31), fill=tone(c, 11))
                dr.line((0, j+1, 31, j+1), fill=tone(c, 10))
            elif tile == 7:
                dr.rectangle((1, j, 29, j+4), outline=tone(c, -10))
                dr.line((2, j, 27, j), fill=tone(c, 10))
            else:
                dr.line((1, j, 30, j), fill=tone(c, -12 if j % 2 else 13))
    # Corner/face UVs deliberately stay within this padded tile.
    return image


def tower_atlas():
    image = Image.new("RGB", (128, 128))
    for i in range(16):
        image.paste(masonry(i), (32 * (i % 4), 32 * (i // 4)))
    return image


# Same island starts as RiftRamArmorGeometry.forgeLayer. Coordinates are the
# starts of whole Minecraft box nets, not individually shuffled sampled quads.
# u,v,width,height,depth, material style (main, trim, clasp, plate).
RAM_ISLANDS = (
    (0,132,11,5,2,"main"), (32,132,3,7,2,"trim"), (48,132,2,8,3,"trim"),
    (0,148,3,13,10,"plate"), (32,148,2,13,2,"trim"), (48,148,2,2,2,"clasp"),
    (64,148,3,6,6,"main"), (0,176,11,12,2,"plate"), (32,176,3,12,2,"main"),
    (48,176,3,6,3,"trim"), (72,176,2,5,2,"trim"), (88,176,6,2,8,"main"),
    (128,176,2,6,3,"trim"),
    (0,200,3,11,6,"plate"), (24,200,2,6,5,"main"),
    (0,230,2,6,6,"socket"), (20,230,8,6,2,"socket"),
    (44,230,2,3,6,"socket"), (64,230,2,1,6,"trim"),
)


def net_faces(u,v,w,h,d):
    return (
        (u+d,v,w,d), (u+d+w,v,w,d),
        (u,v+d,d,h), (u+d,v+d,w,h),
        (u+d+w,v+d,d,h), (u+2*d+w,v+d,w,h),
    )


def forge_face(im,x,y,w,h,style,stage,i):
    br = {"main":(65,62,69), "trim":(148,100,58), "clasp":(163,117,75),
          "plate":(73,67,71), "socket":(110,75,56)}[style]
    local=Image.new("RGBA",(w,h),br+(255,))
    dr=ImageDraw.Draw(local)
    for yy in range(h):
        for xx in range(w):
            grain=((xx*13+yy*7+i*11)%9-4)*2+((xx//2+yy//3+i)%3-1)*3
            if yy==0 or xx==0: grain+=15
            if yy==h-1 or xx==w-1: grain-=14
            local.putpixel((xx,yy),tone(br,grain)+(255,))
    if min(w,h)>=4 and style in ("main","plate"):
        edge=(118,79,47,255)
        dr.line((1,1,min(w-2,max(2,w//2+1)),1),fill=edge)
        dr.line((1,1,1,min(h-2,max(2,h//2+1))),fill=edge)
        if w>=7 and h>=7:
            dr.point((w-2,h-2),fill=(156,109,66,255))
        if stage>=3 and max(w,h)>=8:
            y0=max(2,h//2-1); x0=max(2,w//3)
            pts=((x0,1),(min(w-2,x0+1),y0),(max(1,x0-1),min(h-2,y0+2)),(x0,h-2))
            dr.line(pts,fill=(32,28,30,255),width=1)
            if stage>=5:
                dr.point((min(w-2,x0+1),y0),fill=(160,103,54,255))
    if style=="socket" and min(w,h)>=3:
        dr.rectangle((1,1,w-2,h-2),outline=(170,110,66,255))
        if min(w,h)>=5:
            dr.rectangle((2,2,w-3,h-3),fill=(43,42,49,255))
    im.paste(local,(x,y))


def ram_base(original,stage):
    old=original.convert("RGBA")
    if old.size!=(128,128):
        raise ValueError(f"unexpected authored Ram base size: {old.size}")
    im=Image.new("RGBA",(256,256),(0,0,0,0))
    for y in range(128):
        for x in range(128):
            r,g,b,a=old.getpixel((x,y))
            if a==0:continue
            val=(3*r+5*g+2*b)//10
            if r>g+15 and r>b+14:
                shade=(min(184,40+val//2),min(124,24+val*2//5),min(80,21+val//4))
            else:
                seam=((x//4+y//3)%4-2)*2
                n=max(19,min(148,18+val*3//5+seam))
                shade=(n+2,n,n+5)
            im.putpixel((x,y),shade+(a,))
    # Seven local scar strokes. The root geometry also physically sheds
    # one different articulated plate at each stage.
    scars=(
        ((22,43),(26,45),(26,49),(30,52)),
        ((43,44),(40,47),(41,49),(37,53)),
        ((58,66),(64,68),(66,73),(72,76)),
        ((14,89),(18,88),(20,92),(21,97)),
        ((39,88),(42,92),(44,93),(49,94)),
        ((69,84),(66,87),(69,89),(68,95)),
        ((81,37),(77,40),(79,45),(75,51)),
    )
    wounds=Image.new("RGBA",im.size)
    dr=ImageDraw.Draw(wounds)
    for i,points in enumerate(scars[:stage]):
        dr.line(points,fill=(32,24,27,255),width=2)
        dr.line(points,fill=(126+min(6,i)*4,72+i*3,45+i,255),width=1)
    for y in range(128):
        for x in range(128):
            if im.getpixel((x,y))[3] and wounds.getpixel((x,y))[3]:
                im.putpixel((x,y),wounds.getpixel((x,y)))
    for i,(u,v,w,h,d,style) in enumerate(RAM_ISLANDS):
        for j,(a,b,fw,fh) in enumerate(net_faces(u,v,w,h,d)):
            forge_face(im,a,b,fw,fh,style,stage,i*6+j)
    return im


def garrison(original,role):
    """Native W6 skins only: matched clan materials, not a catalog recolor elsewhere."""
    palettes = {
        "blade": ((43,39,49),(116,72,48)),
        "spider": ((51,41,43),(125,83,50)),
        "bow": ((59,56,52),(124,91,65)),
        "spire": ((64,61,65),(180,128,73)),
    }
    coal,bronze=palettes[role]
    original=original.convert("RGBA")
    image=Image.new("RGBA",original.size)
    for y in range(original.height):
        for x in range(original.width):
            r,g,b,a=original.getpixel((x,y));v=(3*r+5*g+2*b)//10
            if a==0:continue
            warm=r>g+12 and r>b+10
            c=bronze if warm else coal
            offset=(v-90)//3+(((x//2+y//3)%4)-2)*3
            image.putpixel((x,y),tone(c,offset)+(a,))
    dr=ImageDraw.Draw(image)
    if role in ("bow","spire","blade"):
        dr.line((9,9,14,9),fill=bronze+(255,))
        dr.point((9,10),fill=tone(bronze,12)+(255,))
        dr.point((14,10),fill=tone(bronze,12)+(255,))
        if role=="spire":
            dr.line((9,8,14,8),fill=tone(bronze,15)+(255,))
            dr.rectangle((11,9,12,12),fill=(39,37,43,255))
            dr.line((20,23,26,23),fill=bronze+(255,))
            dr.line((21,24,25,24),fill=tone(bronze,-15)+(255,))
        elif role=="bow":
            dr.line((21,22,25,22),fill=tone(bronze,9)+(255,))
            dr.line((22,23,24,23),fill=(42,38,43,255))
    else:
        dr.line((34,8,38,8),fill=bronze+(255,))
        dr.point((38,9),fill=tone(bronze,20)+(255,))
    return image


def siege_assets(native_resources:Path, original_resources:Path):
    native_resources,original_resources=Path(native_resources),Path(original_resources)
    prefix=Path("assets/copimineclient/textures/entity")
    def source(name):
        rel=prefix/(name+".png")
        path=native_resources/rel
        return Image.open(path if path.is_file() else original_resources/rel)
    result={"assets/copimine/textures/entity/siege_stonework.png":png(tower_atlas())}
    with source("end_rift_ram_siege") as ram:
        for i in range(8):
            result[(prefix/f"siege_ram_{i}.png").as_posix()]=png(ram_base(ram,i))
    donor={"blade":"end_rift_enderman","spider":"end_rift_spider","bow":"end_rift_skeleton","spire":"end_rift_spire_harbinger"}
    for role,original in donor.items():
        with source(original) as image:
            result[(prefix/f"siege_garrison_{role}.png").as_posix()]=png(garrison(image,role))
    return result
