"""Orthographic depth-buffer preview from actual baked vertex/UV exports. No Minecraft renderer."""
from __future__ import annotations

import argparse
from io import BytesIO
from pathlib import Path
import sys
import hashlib
import numpy as np
from PIL import Image, ImageDraw, ImageFont

SRC=Path(__file__).resolve().parents[1]
ROOT=SRC.parents[1]
sys.path.insert(0,str(SRC))
from siege_art import siege_assets as generate_assets, RAM_ISLANDS, net_faces

FONT_FILE="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
BOLD_FILE="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def font(size,bold=False):
    return ImageFont.truetype(BOLD_FILE if bold else FONT_FILE,size)

def parse(path):
    models={}
    current=None
    for line in path.read_text().splitlines():
        if line.startswith("M "):
            current=line[2:]
            models[current]=[]
        else:
            models[current].append([float(i) for i in line.split()])
    return {name:np.asarray(v,dtype=np.float32).reshape(-1,4,8) for name,v in models.items()}

def textures(output):
    prefix="assets/copimineclient/textures/entity/"
    native=ROOT/"tools/minecraft-26.3/client/src/main/resources"
    original=ROOT/"CopiMineClient/src/main/resources"
    inputs=parse_source_signatures(native,original)
    all_tex=generate_assets(native,original)
    assert all_tex==generate_assets(native,original),"non-reproducible pixel atlas"
    assert inputs==parse_source_signatures(native,original),"original input changed"
    assert len({all_tex[f"{prefix}siege_ram_{i}.png"] for i in range(8)})==8
    for path,data in all_tex.items():
        im=Image.open(BytesIO(data))
        im.load()
        assert im.size==(256,256) if "siege_ram_" in path else im.size in ((128,128),(64,32))
    seen=set()
    for u,v,w,h,d,_ in RAM_ISLANDS:
        for x,y,fw,fh in net_faces(u,v,w,h,d):
            face={(i,j) for i in range(x,x+fw) for j in range(y,y+fh)}
            assert not seen.intersection(face),"overlapping native Ram UV islands"
            assert all(i<256 and 128<=j<256 for i,j in face)
            seen.update(face)
    for path,data in all_tex.items():
        f=output/"atlas"/Path(path).name
        f.parent.mkdir(parents=True,exist_ok=True)
        f.write_bytes(data)
    sprites={(Path(path).stem[6:] if Path(path).stem.startswith("siege_") else Path(path).stem):
         np.array(Image.open(BytesIO(data)).convert("RGBA")) for path,data in all_tex.items()}
    for i in (0,7):
        assert np.all(np.asarray(sprites[f"ram_{i}"])[132,2,3]==255)
    print(f"SIEGE PNG PASS {len(all_tex)} decoded and reproducible, {len(seen)} non-overlapping native armor texels, donor unchanged")
    return sprites

def parse_source_signatures(native,original):
    stem=Path("assets/copimineclient/textures/entity")
    selected=[]
    for name in ("end_rift_ram_siege","end_rift_enderman","end_rift_spider","end_rift_skeleton","end_rift_spire_harbinger"):
        file=native/stem/(name+".png")
        if not file.exists():
            file=original/stem/(name+".png")
        selected.append((file,hashlib.sha256(file.read_bytes()).hexdigest()))
    return selected

def normal(v):
    return v/np.linalg.norm(v)

def paint(mesh,atlas,size,camera,extent=None):
    """UV-interpolated quads rasterized as triangles with one opaque z-buffer."""
    fw,fh=size
    sight=normal(np.array(camera))
    right=normal(np.cross((0,1,0),sight))
    up=np.cross(sight,right)
    pos=mesh[:,:,:3].astype(np.float64)
    project=np.stack((pos@right,pos@up,pos@sight),axis=-1)
    lo,hi=project[:,:,:2].reshape(-1,2).min(0),project[:,:,:2].reshape(-1,2).max(0)
    if extent:
        lo,hi=extent
    scale=min((fw-22)/(hi[0]-lo[0]),(fh-28)/(hi[1]-lo[1]))
    mid=(hi+lo)/2
    project[:,:,0]=(project[:,:,0]-mid[0])*scale+fw/2
    project[:,:,1]=fh/2-(project[:,:,1]-mid[1])*scale
    rgba=np.zeros((fh,fw,4),dtype=np.uint8)
    z=np.full((fh,fw),-np.inf)
    light=normal(np.array([-.65,.88,-.5]))
    for q,uvq,nq in zip(project,mesh[:,:,3:5],mesh[:,:,5:8]):
        n=nq[0]
        if np.dot(n,sight)<1e-4:
            continue
        diffuse=.62+.38*max(0,np.dot(n,light))
        highlights=np.array([1.13,1.10,1.09])*diffuse
        for tri in ((0,1,2),(0,2,3)):
            i,j,k=tri
            ax,ay,az=q[i];bx,by,bz=q[j];cx,cy,cz=q[k]
            d=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
            if abs(d)<1e-5:
                continue
            x0=max(0,math_floor(min(ax,bx,cx))); x1=min(fw,math_ceil(max(ax,bx,cx))+1)
            y0=max(0,math_floor(min(ay,by,cy))); y1=min(fh,math_ceil(max(ay,by,cy))+1)
            if x1<=x0 or y1<=y0:
                continue
            u,v=np.meshgrid(np.arange(x0,x1)+.5,np.arange(y0,y1)+.5)
            wa=((by-cy)*(u-cx)+(cx-bx)*(v-cy))/d
            wb=((cy-ay)*(u-cx)+(ax-cx)*(v-cy))/d
            wc=1-wa-wb
            depth=wa*az+wb*bz+wc*cz
            current=z[y0:y1,x0:x1]
            mask=(wa>=-np.finfo(float).eps)&(wb>=-np.finfo(float).eps)&(wc>=-np.finfo(float).eps)&(depth>current)
            if not np.any(mask):
                continue
            tu=np.clip(((wa[mask]*uvq[i,0]+wb[mask]*uvq[j,0]+wc[mask]*uvq[k,0])*atlas.shape[1]).astype(int),0,atlas.shape[1]-1)
            tv=np.clip(((wa[mask]*uvq[i,1]+wb[mask]*uvq[j,1]+wc[mask]*uvq[k,1])*atlas.shape[0]).astype(int),0,atlas.shape[0]-1)
            rgb=atlas[tv,tu]
            good=rgb[:,3]>=128
            py,px=np.where(mask)
            current[py[good],px[good]]=depth[py[good],px[good]]
            slot=rgba[y0:y1,x0:x1]
            slot[py[good],px[good],:3]=np.clip(rgb[good,:3]*highlights,0,255)
            slot[py[good],px[good],3]=255
    assert np.count_nonzero(rgba[:,:,3])>min(fw,fh), "empty scene"
    return Image.fromarray(rgba,"RGBA")

from math import floor as math_floor, ceil as math_ceil

def gallery(output,models,sprites,label,title,desc,cards,card_w,card_h,camera,fix_scale,both_views=False):
    pad=32; gap=12; columns=4
    rows=(len(cards)+columns-1)//columns
    w=pad*2+columns*card_w+(columns-1)*gap
    h=154+rows*card_h+(rows-1)*gap+45
    canvas=Image.new("RGB",(w,h),(229,224,214))
    draw=ImageDraw.Draw(canvas)
    draw.text((pad,21),label,font=font(14,True),fill=(114,69,37))
    draw.text((pad,47),title,font=font(34,True),fill=(38,38,43))
    draw.text((pad,100),desc,font=font(17),fill=(65,61,61))
    range_xy=None
    if fix_scale:
        sight=normal(np.array(camera));right=normal(np.cross((0,1,0),sight));up=np.cross(sight,right)
        vertices=np.concatenate([models[name][:,:,:3].reshape(-1,3) for name,_,_ in cards])
        xy=np.stack((vertices@right,vertices@up),axis=-1)
        range_xy=(xy.min(0),xy.max(0))
    for idx,(key,caption,atlas) in enumerate(cards):
        c=idx%columns;row=idx//columns
        x=pad+c*(card_w+gap); y=145+row*(card_h+gap)
        draw.rectangle((x,y,x+card_w,y+card_h),fill=(210,204,192))
        draw.line((x,y,x+card_w,y),fill=(155,150,143))
        draw.text((x+12,y+10),str(idx+1).zfill(2),font=font(12,True),fill=(114,69,37))
        if both_views:
            width=card_w//2-2
            tile=paint(models[key],sprites[atlas],(width,card_h-45),camera,range_xy)
            canvas.paste(tile,(x+2,y+22),tile)
            other=paint(models[key],sprites[atlas],(width,card_h-45),(-camera[0],camera[1],camera[2]))
            canvas.paste(other,(x+width+4,y+22),other)
        else:
            tile=paint(models[key],sprites[atlas],(card_w-4,card_h-45),camera,range_xy)
            canvas.paste(tile,(x+2,y+22),tile)
        draw.text((x+11,y+card_h-29),caption,font=font(15,True),fill=(42,40,44))
    draw.text((pad,h-34),"CopiMine / отдельный офлайн-превью-чертёж: фактические грани и UV из Java, без графического клиента.",font=font(13),fill=(78,75,72))
    canvas.save(output/f"{label.lower()}.png")

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("geometry",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    args.output.mkdir(parents=True,exist_ok=True)
    by_name=parse(args.geometry)
    sprites=textures(args.output)
    tower_names=("Казарма","Гнездо","Дозорная","Мортира","Батарея","Шпиль","Резерв","Бастион")
    gallery(args.output,by_name,sprites,"01-SIEGE","Осада Разлома / башни",
        "Одна физическая сетка коллизий. Семь различимых сооружений и отдельный низкий бастион.",
        [(f"tower{i}",label,"stonework") for i,label in enumerate(tower_names)],
        226,254,(.78,.41,-.98),True)
    gallery(args.output,by_name,sprites,"02-RAM","Таран Разлома / потеря брони",
        "Восемь состояний; в ячейке оба ракурса. На месте сбитых пластин остаются открытые крепления.",
        [(f"ram{i}",f"Пластины: {7-i} из 7",f"ram_{i}") for i in range(8)],
        280,204,(.85,.32,-1),True,True)
    gallery(args.output,by_name,sprites,"03-DETAIL","Осада / действия и оснащение",
        "Фактические узлы отката, раскрытия и удара плюс отдельный гарнизон шестой волны.",
        [("tower_mortar_loading","Мортира: раскрытие","stonework"),
         ("tower_cannon_recoil","Батарея: отдача","stonework"),
         ("ram_brace","Таран: перед рывком","ram_0"),("ram_impact","Таран: после удара","ram_7"),
         ("garrison_blade","Боец","garrison_blade"),("garrison_spider","Гнездо","garrison_spider"),
         ("garrison_bow","Стрелок","garrison_bow"),("garrison_spire","Защитник Шпиля","garrison_spire")],
         226,204,(1,.47,-.82),False)
    print("SIEGE PREVIEW PASS three offline sheets; no interactive client used")

if __name__=="__main__":
    main()
