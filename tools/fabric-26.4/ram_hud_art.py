#!/usr/bin/env python3
"""Pixel authoring source for the Wave 6 HUD. Stdlib only for the shipped PNG."""
import argparse
from pathlib import Path
import struct
import zlib

W, H = 256, 192
WIDTH, HEIGHT = 148, 42
PLATE_W, PLATE_H = 18, 16
PALETTES = [
    ("77402a", "bf7951", "f7bc81", "ffdda4"),
    ("475a50", "829771", "c0cc9e", "ffe3a8"),
    ("665636", "b19a52", "efd083", "ffebb3"),
    ("67454a", "b07678", "ecc099", "ffe0b9"),
    ("5d482b", "b58a46", "eac977", "fff0b7"),
    ("4d4054", "956c9b", "d3aacd", "f5d2ed"),
    ("632e3a", "bf4f51", "fa9f80", "ffdb9f"),
]
SIGNS = [
    ("..#..", ".###.", "#.#.#", "..#..", "..#.."),
    ("#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
    ("..#..", ".#.#.", "#...#", ".#.#.", "..#.."),
    ("#.#.#", "#.#.#", ".###.", "..#..", "..#.."),
    ("#####", "...#.", "..#..", ".#...", "#####"),
    ("#...#", "##.##", "#.#.#", "#...#", "#...#"),
    ("..#..", ".#.#.", "#...#", "#...#", ".###."),
]
FAULTS = [
    ((2,4),(5,5),(5,7),(9,9),(8,12),(12,14)),
    ((8,2),(8,5),(10,7),(8,9),(10,14)),
    ((15,4),(11,6),(10,8),(6,9),(6,11),(4,13)),
    ((5,2),(6,5),(7,7),(12,7),(10,10),(10,14)),
    ((12,3),(10,5),(13,8),(8,9),(7,13)),
    ((3,5),(5,5),(8,8),(11,9),(9,11),(10,14)),
    ((10,2),(9,5),(6,7),(10,9),(7,13)),
]
PLATE_SPANS = [(4,13),(2,15),(2,15),(2,15),(2,15),(2,15),(2,15),(2,15),(3,14),
               (3,14),(4,13),(4,13),(5,12),(6,11),(7,10),(8,9)]


def rgb(code, a=255):
    return (*bytes.fromhex(code), a)


class Canvas:
    def __init__(self, width=W, height=H):
        self.w, self.h = width, height
        self.pixels = bytearray(width*height*4)

    def put(self, x, y, color):
        if 0 <= x < self.w and 0 <= y < self.h:
            offset = 4*(y*self.w+x)
            self.pixels[offset:offset+4] = color

    def get(self,x,y):
        off=4*(y*self.w+x)
        return tuple(self.pixels[off:off+4])

    def rect(self,x,y,x1,y1,color):
        for py in range(y,y1):
            for px in range(x,x1):
                self.put(px,py,color)

    def line(self,x0,y0,x1,y1,color, mask=lambda x,y:True):
        dx,dy=abs(x1-x0), -abs(y1-y0)
        step_x,step_y=(1 if x0<x1 else -1),(1 if y0<y1 else -1)
        error=dx+dy
        while True:
            if mask(x0,y0): self.put(x0,y0,color)
            if (x0,y0)==(x1,y1): break
            e=error*2
            if e>=dy: error+=dy;x0+=step_x
            if e<=dx: error+=dx;y0+=step_y

    def copy(self,src,x,y):
        for j in range(src.h):
            for i in range(src.w):
                color=src.get(i,j)
                if color[3]: self.put(x+i,y+j,color)


def panel(a,y,hot):
    palette=("2a1719","5d392e","b77850","efc082","181316","21191c") if hot else (
             "182327","30504c","6caba0","a6e3d2","10171c","1a2529")
    dark, side, rim, high, inner, inner_edge = map(rgb,palette)
    for row in range(HEIGHT):
        outer = 8 if row in (0,41) else 5 if row in (1,40) else 3 if row in (2,39) else 1
        for x in range(outer,WIDTH-outer):
            col = inner
            if row in (0,41) or x in (outer,WIDTH-1-outer): col=dark
            elif row==1 or x in (outer+1,WIDTH-2-outer): col=rim
            elif row==40 or x in (outer+2,WIDTH-3-outer): col=side
            elif row in (2,39): col=inner_edge
            a.put(x,y+row,col)
    # Hammered seams and rivets are discrete pixels, not a gradient.
    a.rect(5,y+14,143,y+15,side)
    a.rect(6,y+15,142,y+16,inner_edge)
    for px in (6,141):
        for py in (5,34):
            a.put(px,y+py,high)
            a.put(px+1,y+py+1,rim)
            a.put(px,y+py+1,side)
    if not hot:
        a.rect(10,y+32,138,y+40,dark)
        a.rect(11,y+33,137,y+40,rim)
        a.rect(12,y+34,136,y+39,rgb("0c1519"))
        a.rect(12,y+38,136,y+39,rgb("1d3637"))
        # Terminal posts are outside the clipped health strip.
        a.put(11,y+34,high)
        a.put(136,y+34,high)
    else:
        a.rect(10,y+32,138,y+40,inner_edge)
        for k in (14,22,126,133):
            a.line(k,y+34,k+2,y+36,side)
    # A shallow basalt ram face, embedded in the cap rather than a portrait card.
    mask = (
        "hss........ssh",
        "shrs......srhs",
        ".shrs....srhs.",
        "..shrhmmhrhs..",
        "...smmmm mms.".replace(" ","m"),
        "....mrmmrmm...",
        "....mEmmEmm...",
        ".....mmnmm....",
        "......srs.....",
        ".......s......",
    )
    icons={"h":high,"s":side,"r":rim,"m":inner_edge,"E":rgb("ffe6a4") if hot else rgb("a4f5dc"),"n":dark}
    for oy,row in enumerate(mask):
        for ox,code in enumerate(row):
            if code in icons:a.put(9+ox,y+3+oy,icons[code])


def plate_pixel(x,y):
    if not 0<=y<PLATE_H:return False
    low,high=PLATE_SPANS[y]
    return low<=x<=high


def shield(index):
    tile=Canvas(PLATE_W,PLATE_H)
    shadow,bronze,bright,mark=map(rgb,PALETTES[index])
    for y,(lo,hi) in enumerate(PLATE_SPANS):
        for x in range(lo,hi+1):
            margin=min(x-lo,hi-x)
            if margin==0 or y in (0,15): color=rgb("181119")
            elif margin==1 or y==1: color=bright if x<9 or y==1 else shadow
            elif x+y>(18+index%3): color=shadow
            else: color=bronze
            if margin>=2 and y in (4,10) and (x*7+y*11+index*3)%17==0: color=bright
            tile.put(x,y,color)
    for ry,row in enumerate(SIGNS[index]):
        for rx,c in enumerate(row):
            if c=="#":tile.put(6+rx,4+ry,mark)
    tile.put(4,3,bright)
    tile.put(13,3,bright)
    return tile


def socket(index):
    tile=Canvas(PLATE_W,PLATE_H)
    for y,(lo,hi) in enumerate(PLATE_SPANS):
        for x in range(lo,hi+1):
            margin=min(x-lo,hi-x)
            if margin==0 or y in (0,15): color=rgb("23252a")
            elif margin==1 or y==1: color=rgb("595458") if x<9 or y==1 else rgb("3b333a")
            else: color=rgb("101418")
            tile.put(x,y,color)
    tile.put(5,3,rgb("76717a"))
    tile.put(12,3,rgb("76717a"))
    tile.put(8+(index&1),11,rgb("39363c"))
    return tile


def cracked(index,intact):
    tile=Canvas(PLATE_W,PLATE_H)
    tile.copy(intact,0,0)
    segments=list(zip(FAULTS[index],FAULTS[index][1:]))
    for (x,y),(u,v) in segments:
        tile.line(x-1,y,u-1,v,rgb(PALETTES[index][-1]),plate_pixel)
        tile.line(x,y,u,v,rgb("20141b"),plate_pixel)
    # Short branch, also cut by that specific plate's outline.
    x,y=FAULTS[index][2]
    tile.line(x,y,x+2,y-2,rgb("20141b"),plate_pixel)
    return tile


def shed(index,fracture,late):
    tile=Canvas(PLATE_W,PLATE_H)
    # Each break sheds inward within its own 18×16 tile, never into its neighbour.
    # No detached pixel can obscure the HP meter; dust is a clipped sparing relic.
    pivot=FAULTS[index][2][0]
    for y in range(PLATE_H):
        for x in range(PLATE_W):
            color=fracture.get(x,y)
            if not color[3] or not (y>=4 and (y<11 or not late)):continue
            noise=(x*17+y*13+index*29)%17
            if late and (noise>=2 or abs(x-pivot)>4):continue
            if not late and (noise>=13 or abs(x-pivot)<1):continue
            u=x+(-1 if x<pivot else 1)*(1 if not late else 2)
            v=y+(1 if not late else 3)
            if plate_pixel(u,v):
                use=rgb(PALETTES[index][-1],180) if late else color
                tile.put(u,v,use)
    if late:
        # Even the narrowest glyph has three visible final embers.
        for u,v,opacity in ((6+index%3,10,160),(10+index%2,12,127),(8+(index&1),14,103)):
            if plate_pixel(u,v):tile.put(u,v,rgb(PALETTES[index][-1],opacity))
    return tile


def make_atlas():
    a=Canvas()
    panel(a,0,True)
    panel(a,42,False)
    for x in range(122):
        for y,c in enumerate(("9be4cb","4cb6ad","67c9b2","287a7b","255962")):
            # One-pixel mineral chipping; not sampled/interpolated from a white bar.
            if x%17 in (3,4) and y==2:c="95d6b1"
            if x%29 in (0,1) and y==3:c="3f8f89"
            a.put(x,85+y,rgb(c))
    for k in range(7):
        intact=shield(k); fracture=cracked(k,intact); u=PLATE_W*k
        for v,tile in [(92,socket(k)),(108,intact),(124,fracture),(140,shed(k,fracture,False)),(156,shed(k,fracture,True))]:
            a.copy(tile,u,v)
    return a


def validate(a):
    assert (a.w,a.h)==(256,192)
    for vy in (0,42):
        assert a.get(0,vy)[3]==0 and a.get(147,vy+41)[3]==0
        assert a.get(30,vy+7)[3]==255 and a.get(110,vy+8)[3]==255
    assert a.get(30,7)!=a.get(30,49)
    for k in range(7):
        assert all(any(a.get(18*k+x,v+y)[3] for x in range(18) for y in range(16))
                   for v in (92,108,124,140,156))
        assert all(a.get(18*k+x,v+y)[3]==0 for v in (92,108,124,140,156)
                   for x in range(18) for y in range(16) if not plate_pixel(x,y))
    assert all(a.get(x,y)[3]==255 for x in range(122) for y in range(85,90))


def encode(canvas):
    def chunk(tag, data):
        return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data)&0xffffffff)
    rows=b"".join(b"\0"+canvas.pixels[y*canvas.w*4:(y+1)*canvas.w*4] for y in range(canvas.h))
    return (b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",canvas.w,canvas.h,8,6,0,0,0))+
            chunk(b"IDAT",zlib.compress(rows,9))+chunk(b"IEND",b""))


def mock_raster(folder, atlas):
    # Pillow is only for a mock screenshot. The shipped asset does not depend on Pillow or fonts.
    from PIL import Image, ImageDraw, ImageFont
    atlas=Image.frombytes("RGBA",(W,H),bytes(atlas.pixels))
    folder.mkdir(parents=True,exist_ok=True)
    font=ImageFont.truetype("DejaVuSans.ttf",9)
    for stem,gui,scale,phase in (("hud-320-native",320,1,"armoured"),("hud-320-2x-shed",160,2,"shed"),
                                 ("hud-320-2x-exposed",160,2,"exposed"),("hud-320-2x-exposed-bright",160,2,"exposed-bright")):
        img=Image.new("RGBA",(gui,96))
        d=ImageDraw.Draw(img)
        for px in range(gui):
            for py in range(96):
                n=((px//3*113)^(py//2*49)^(px//19*123))%22
                background=(181+n,155+n,116+n,255) if phase.endswith("bright") else (26+n,20+n,34+n,255)
                d.point((px,py),fill=background)
        x=(gui-WIDTH)//2;y=7
        exposed=phase.startswith("exposed"); start_y=42 if exposed else 0
        img.alpha_composite(atlas.crop((0,start_y,WIDTH,start_y+HEIGHT)),(x,y))
        d=ImageDraw.Draw(img)
        d.text((x+26,y+4),"Таран Разлома",font=font,fill="#f9e7cf")
        d.text((x+140,y+4),"69%" if exposed else "Броня",font=font,
               anchor="rt",fill="#92e2da" if exposed else "#ffcf85")
        for i in range(7):
            removed=exposed or phase=="shed" and i<4
            u=18*i
            v=92 if removed else 108
            img.alpha_composite(atlas.crop((u,v,u+18,v+16)),(x+11+u,y+16))
            if phase=="shed" and i==3:
                img.alpha_composite(atlas.crop((u,140,u+18,156)),(x+11+u,y+16))
        if exposed:
            img.alpha_composite(atlas.crop((0,85,84,90)),(x+13,y+34))
        else:
            d.text((gui//2,y+32),"Направьте в башню",font=font,anchor="mt",fill="#dfc3a3")
        img=img.resize((gui*scale,96*scale),Image.Resampling.NEAREST)
        img.save(folder/(stem+".png"))


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out",type=Path,default=Path(__file__).parent/"assets"/"ram_hud.png")
    cli.add_argument("--check",action="store_true")
    cli.add_argument("--mock",type=Path)
    args=cli.parse_args()
    canvas=make_atlas()
    validate(canvas)
    data=encode(canvas)
    if args.check:
        if args.out.read_bytes()!=data: raise SystemExit("HUD atlas does not match the pixel source")
    else:
        args.out.write_bytes(data)
    if args.mock: mock_raster(args.mock,canvas)
