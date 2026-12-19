"""Paint code-native pixel maps. Coordinates below are asset source, not random noise."""
from pathlib import Path
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).parent
ART = ROOT / "resources/assets/copimine"
TEX = ART / "textures/block"
MODELS = ART / "models/block"

def rgb(s):
    return "#" + s

def paint(canvas, name):
    canvas.im.save(TEX / (name + ".png"), optimize=True)

class Pixel:
    def __init__(self, base):
        self.im = Image.new("RGB", (16, 16), rgb(base))
        self.d = ImageDraw.Draw(self.im)

    def bar(self, x, y, x2, y2, c):
        self.d.rectangle((x,y,x2,y2), fill=rgb(c))

    def fleck(self, c, *xy):
        self.d.point(xy, fill=rgb(c))

    def line(self, c, *xy):
        self.d.line(xy, fill=rgb(c))

def steel():
    p = Pixel("414649")
    p.bar(0,0,15,0,"5c6262")
    p.bar(0,15,15,15,"252a2d")
    p.bar(0,1,0,14,"4e5556")
    p.bar(15,1,15,14,"303537")
    p.fleck("4b5152",(2,2),(3,2),(5,1),(8,2),(9,2),(12,4),(12,5),(2,6),
            (3,7),(4,7),(9,10),(10,10),(13,8),(13,9),(3,12),(4,12),(5,13),(10,13),(11,13))
    p.fleck("373d40",(1,3),(4,4),(10,3),(11,3),(13,6),(2,9),(6,10),(7,10),
            (5,11),(12,11),(6,13),(7,13),(13,13),(14,13))
    return p

def terminal_side():
    p=steel()
    # Lithic heel and cast metal upper frame.
    p.bar(1,13,14,13,"555c5b"); p.bar(1,14,14,14,"303638")
    p.bar(2,2,13,10,"292d2e"); p.bar(3,3,12,9,"494d4b")
    p.bar(3,3,12,3,"62635b"); p.bar(3,9,12,9,"3a3b36")
    # Continuous brass lip and the two-pixel shadow below the slot.
    p.bar(4,4,11,7,"8c7245"); p.bar(4,4,11,4,"bea16a")
    p.bar(5,5,10,6,"272724"); p.bar(6,5,9,5,"171b1c")
    p.fleck("a78b57",(4,5),(11,5),(5,7),(6,7),(8,7))
    p.fleck("665536",(4,7),(10,7),(11,7))
    # Small cast rivets, not light pixels.
    p.fleck("777870",(1,2),(14,2),(1,11),(14,11))
    p.fleck("2c3030",(1,3),(14,3),(1,12),(14,12))
    p.bar(6,11,9,11,"373c3c"); p.fleck("626865",(7,11),(8,11))
    return p

def terminal_top():
    p=steel()
    p.bar(2,2,13,13,"2f3435"); p.bar(3,3,12,12,"515554")
    p.bar(3,3,12,3,"696b63"); p.bar(3,12,12,12,"383c3b")
    # Thin inlaid rim surrounds a dark deposit opening.
    p.bar(4,6,11,9,"92774a"); p.bar(4,6,11,6,"b89b63")
    p.bar(5,7,10,8,"242726"); p.bar(6,7,9,7,"171b1b")
    p.fleck("6f5c3c",(4,9),(10,9),(11,9))
    p.fleck("9e895f",(3,4),(12,4),(3,11),(12,11))
    p.fleck("5b605e",(6,4),(7,4),(9,5),(10,5),(5,10),(6,10),(8,11))
    p.fleck("424744",(5,5),(11,5),(4,10),(10,11))
    return p

def terminal_bottom():
    p=steel()
    p.bar(2,2,13,13,"33393b"); p.bar(3,3,12,12,"45494a")
    p.bar(3,3,12,3,"545b5b"); p.bar(3,12,12,12,"34393a")
    p.bar(7,4,8,11,"3b4142"); p.fleck("505757",(6,5),(6,8),(9,7),(9,10))
    p.fleck("606461",(3,4),(12,4),(3,11),(12,11))
    return p

def wood():
    p=Pixel("533c29")
    for y,c in enumerate(("6a4e34","62472e","5c412a","4a3524","3d2c20","62462c","583e28","65472d","503924","433021","67492e","5c412a","503823","5f4229","4e3522","35271c")):
        p.bar(0,y,15,y,c)
    for x,y,x2,c in ((2,1,6,"6a4e34"),(8,2,12,"503924"),(6,3,10,"5c412a"),
                      (1,5,5,"745237"),(7,6,12,"65472d"),(3,7,5,"503924"),
                      (9,8,13,"62462c"),(5,10,11,"745237"),(2,11,4,"6a4e34"),
                      (8,12,13,"583e28"),(3,13,7,"65472d"),(9,14,12,"503823")):
        p.bar(x,y,x2,y,c)
    return p

def tribune_side():
    p=wood()
    # Joinery, fitments and a modest shield-shaped paper label.
    p.bar(0,1,1,14,"3d2d21"); p.bar(14,1,15,14,"39291d")
    p.bar(1,2,1,13,"694d32"); p.bar(14,2,14,13,"61452d")
    p.bar(0,0,15,0,"785639"); p.bar(0,1,15,1,"61462c")
    p.bar(0,13,15,13,"735033"); p.bar(0,14,15,14,"503723"); p.bar(0,15,15,15,"372519")
    p.bar(4,4,11,10,"38281d"); p.bar(5,5,10,9,"69482e"); p.bar(6,10,9,10,"69482e")
    p.bar(6,5,9,8,"b99b6f"); p.bar(6,5,9,5,"e0c493"); p.bar(7,6,9,7,"cfb488")
    p.bar(7,9,8,9,"9b754e")
    p.fleck("aa8c59",(2,2),(13,2),(2,12),(13,12))
    p.fleck("7a5232",(3,3),(12,3),(3,10),(12,10))
    return p

def tribune_top():
    p=wood()
    p.bar(0,0,15,0,"896343"); p.bar(0,15,15,15,"423022")
    p.bar(0,1,0,14,"725438"); p.bar(15,1,15,14,"493324")
    p.bar(3,3,12,12,"3c2a1e")
    p.bar(4,4,11,11,"806043"); p.bar(4,4,11,4,"a37e52")
    # The paper stops at a shaded slit; slight stepped silhouette reads as a ballot.
    p.bar(6,5,10,8,"d1b489"); p.bar(5,6,5,8,"b7986d")
    p.bar(6,5,9,5,"e5cda0"); p.fleck("a2835f",(10,5),(10,8))
    p.bar(7,6,9,6,"ac8b64")
    p.bar(5,8,10,9,"342721"); p.bar(6,8,9,8,"251f1a")
    p.bar(5,10,10,10,"986f47"); p.fleck("ba9563",(6,10),(7,10))
    p.fleck("aa8c59",(2,2),(13,2),(2,13),(13,13))
    return p

def tribune_bottom():
    p=wood()
    p.bar(0,0,15,0,"715337"); p.bar(0,15,15,15,"34261c")
    p.bar(0,1,1,14,"412f23"); p.bar(14,1,15,14,"412f23")
    p.bar(2,3,13,3,"38281d"); p.bar(2,11,13,11,"38281d")
    p.fleck("775235",(2,2),(13,2),(2,12),(13,12))
    return p

def main():
    TEX.mkdir(parents=True,exist_ok=True)
    MODELS.mkdir(parents=True,exist_ok=True)
    for block,makers in (("bank_terminal",(terminal_side,terminal_top,terminal_bottom)),
                         ("election_tribune",(tribune_side,tribune_top,tribune_bottom))):
        for face,maker in zip(("side","top","bottom"),makers,strict=True):
            paint(maker(),f"{block}_{face}")
        model={"parent":"minecraft:block/cube_bottom_top",
               "textures":{face:f"copimine:block/{block}_{face}" for face in ("side","top","bottom")}}
        (MODELS / f"{block}.json").write_text(json.dumps(model,indent=2)+"\n",encoding="utf-8")

if __name__ == "__main__":
    main()
