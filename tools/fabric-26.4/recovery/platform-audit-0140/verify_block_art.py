"""Audit the exact release with a virtual eight-file overlay; does not build/deploy a mod."""
import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
from zipfile import ZipFile
from PIL import Image

ROOT=Path(__file__).parent
ART=ROOT / "resources"
BLOCKS=("bank_terminal","election_tribune")
SIDES=("north","east","south","west")
ALL_FACES=("up","down",*SIDES)
MOD_SHA="468d4d34e4d1c651ac5736b96fac2b61ad771852c3d786582d0da8880cb4c6ac"
CLIENT_SHA="14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3"

def check(ok, detail):
    if not ok:
        raise ValueError(detail)

def digest(path):
    with path.open("rb") as f:
        return sha256(f.read()).hexdigest()

def res(name, category, extension=".json"):
    name= name if ":" in name else "minecraft:"+name
    namespace, path=name.split(":",1)
    check(bool(namespace) and not path.startswith("/") and ".." not in path.split("/"), name)
    return f"assets/{namespace}/{category}/{path}{extension}"

def flatten(get, model):
    chain=[]
    while model:
        check(model not in [n for n,_ in chain], "model parent cycle")
        parent=json.loads(get(res(model,"models")))
        chain.append((model,parent))
        model=parent.get("parent")
    textures={}
    for _,m in reversed(chain):
        textures.update(m.get("textures",{}))
    geometry=next(m["elements"] for _,m in chain if "elements" in m)
    return textures,geometry,chain

def texture_ref(m, reference):
    seen=set()
    while reference.startswith("#"):
        check(reference not in seen, "texture variable cycle")
        seen.add(reference)
        check(reference[1:] in m, "missing texture variable "+reference)
        reference=m[reference[1:]]
    return reference

def same_geometry(a,b):
    def normalized(g):
        return [{**c,"faces":{f:{k:v for k,v in v.items() if k!="texture"}
                 for f,v in c["faces"].items()}} for c in g]
    return normalized(a)==normalized(b)

def verify(mod_path, vanilla_path):
    check(digest(mod_path)==MOD_SHA,"wrong mod baseline")
    check(digest(vanilla_path)==CLIENT_SHA,"wrong client baseline")
    expected={f"assets/copimine/models/block/{b}.json" for b in BLOCKS}
    expected|={f"assets/copimine/textures/block/{b}_{f}.png"
               for b in BLOCKS for f in ("side","top","bottom")}
    actual={p.relative_to(ART).as_posix() for p in ART.rglob("*") if p.is_file()}
    check(actual == expected, f"path allowlist mismatch: {actual ^ expected}")
    with ZipFile(mod_path) as shipped, ZipFile(vanilla_path) as client:
        def before(path):
            return (shipped if path.startswith("assets/copimine/") else client).read(path)
        def after(path):
            return (ART/path).read_bytes() if path in actual else before(path)
        for block in BLOCKS:
            identifier=f"copimine:{block}"
            world_path=res(identifier,"blockstates")
            item_path=res(identifier,"items")
            legacy_path=res("copimine:item/"+block,"models")
            for path in (world_path,item_path,legacy_path):
                check(before(path)==after(path),"shipping entry changed "+path)
            variants=json.loads(after(world_path))["variants"]
            check(list(variants)==[""],"blockstate gained properties")
            world=variants[""]["model"]
            entry=json.loads(after(item_path))["model"]
            check(entry["type"]=="minecraft:model","unexpected held-item model type")
            held=entry["model"]
            check(json.loads(after(res(held,"models")))["parent"]==world,"held item does not inherit world model")
            for model in (world,held):
                old,og,oc=flatten(before,model)
                new,ng,nc=flatten(after,model)
                check(same_geometry(og,ng),"geometry or UV/cullface changed")
                check(len(ng)==1 and ng[0]["from"]==[0,0,0] and ng[0]["to"]==[16,16,16],
                      "full cube changed")
                check(set(ng[0]["faces"])==set(ALL_FACES),"missing face")
                disp=lambda chain: [m["display"] for _,m in chain if "display" in m]
                check(disp(oc)==disp(nc),"item transforms changed")
                values=[]
                for face in ALL_FACES:
                    name={"up":"top","down":"bottom"}.get(face,"side")
                    target=f"copimine:block/{block}_{name}"
                    part=ng[0]["faces"][face]
                    check(texture_ref(new,part["texture"])==target,f"wrong face reference {model} {face}")
                    check(part["cullface"]==face,f"wrong culling {face}")
                    path=res(target,"textures",".png")
                    with Image.open(BytesIO(after(path))) as png:
                        png.load()
                        check(png.format=="PNG" and png.size==(16,16),f"bad PNG {path}")
                        rgba=png.convert("RGBA")
                        check(rgba.getchannel("A").getextrema()==(255,255),f"transparency {path}")
                        colors=png.getcolors()
                        check(colors is not None and 9<=len(colors)<=32, f"unexpected palette {path}")
                        values.append(sha256(rgba.tobytes()).hexdigest())
                check(len(set(values))==3,"side/top/bottom are not distinct")
                check(texture_ref(new,"#particle")==f"copimine:block/{block}_side","wrong block particles")
    print("BLOCK_ART_PASS baselines=2 blocks=2 cube_planes=6 each held_item_chains=2 textures=6 opaque_rgba=16x16 overrides=2 new=6 gameplay_changes=0")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("mod",type=Path);p.add_argument("vanilla",type=Path)
    args=p.parse_args()
    verify(args.mod,args.vanilla)
