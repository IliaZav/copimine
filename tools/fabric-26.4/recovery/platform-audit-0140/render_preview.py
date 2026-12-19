"""Isometric diagnostic sheet from the actual output PNGs, not an in-game screenshot."""
from PIL import Image,ImageDraw,ImageFont,ImageEnhance
from pathlib import Path
ROOT=Path(__file__).parent
TEX=ROOT/"resources/assets/copimine/textures/block"
W,H=1300,950
im=Image.new("RGBA",(W,H),"#1d2020")
d=ImageDraw.Draw(im)
sans="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
mono="/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
serif="/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf"
def line(x,y,s,size=21,color="#c8c0b3",kind=sans):
    d.text((x,y),s,font=ImageFont.truetype(kind,size),fill=color)
def tile(block, face):
    img=Image.open(TEX/f"{block}_{face}.png")
    return img.convert("RGBA")
def affine(img,origin,v1,v2,brightness):
    # Pillow maps output to input; the texture coordinates span exactly 0–16.
    a,c=v1
    b,e=v2
    x,y=origin
    inv=e/(a*e-b*c),-b/(a*e-b*c),-c/(a*e-b*c),a/(a*e-b*c)
    j,k,l,m=inv
    rgba=ImageEnhance.Brightness(img.convert("RGB")).enhance(brightness).convert("RGBA")
    p=rgba.transform((W,H),Image.Transform.AFFINE,
                     (16*j,16*k,-16*(j*x+k*y),16*l,16*m,-16*(l*x+m*y)),
                     resample=Image.Resampling.NEAREST,fillcolor=(0,0,0,0))
    im.alpha_composite(p)
d.rectangle((0,0,W,7),fill="#8f754f")
line(53,42,"COPIMINE / БЛОКИ СЕРВИСОВ",19,"#c49b63",mono)
line(51,76,"Новые материалы",55,"#eee5d7",serif)
line(54,147,"Два полноразмерных блока · 16 × 16 px на плоскость",21)
d.line((54,193,1246,193),fill="#4e4b42",width=1)
boxes=[
    (54,"Банковский терминал","copimine:bank_terminal","Графитовый металл, латунная щель","bank_terminal"),
    (665,"Избирательная трибуна","copimine:election_tribune","Тёмный дуб, бюллетень в прорези","election_tribune"),
]
for x,title,id_,note,block in boxes:
    d.rectangle((x,220,x+580,817), fill="#252828",outline="#474941")
    line(x+24,244,title,29,"#eee5d7")
    line(x+25,286,id_,15,"#c49b63",mono)
    cx=x+290
    cy=449
    d.polygon(((cx-181,cy+146),(cx+11,cy+242),(cx+199,cy+157),(cx+14,cy+68)),
              fill="#1e2121")
    affine(tile(block,"side"),(cx-138,cy),(138,70),(0,159),.88)
    affine(tile(block,"side"),(cx,cy+70),(138,-70),(0,159),.69)
    affine(tile(block,"top"),(cx,cy-70),(138,70),(-138,70),1.0)
    for i,(face,cap) in enumerate((("side","БОК"),("top","ВЕРХ"),("bottom","НИЗ"))):
        sx=x+95+154*i
        sy=700
        im.alpha_composite(tile(block,face).resize((64,64),Image.Resampling.NEAREST),(sx,sy))
        line(sx,779,cap,13,"#b7b1a6",mono)
    line(x+25,327,note,19,"#bfb6a7")
d.line((54,861,1246,861),fill="#4e4b42",width=1)
line(54,885,"ИЗОМЕТРИЧЕСКОЕ ПРЕВЬЮ ИЗ ФАЙЛОВ РЕСУРСОВ · НЕ СКРИНШОТ ИГРЫ",15,"#a9a092",mono)
im.convert("RGB").save(ROOT/"CopiMine-Vanilla-Service-Blocks.png",optimize=True)
