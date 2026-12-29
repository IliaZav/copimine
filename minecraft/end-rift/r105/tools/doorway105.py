"""Prepare two shadow region files for an explicitly authorized six-block restoration.
No edits to input. Only accepts the known geometry in an offline snapshot.
"""
from pathlib import Path
import struct,zlib,os
from preflight_arena_snapshot import World,NBT,sample
from prepare_upper_forge import run

REG=Path("dimensions/minecraft/overworld/region")
POINTS={(2014,y,z) for z in (2046,2050) for y in range(74,77)}
BRICK="minecraft:deepslate_bricks"
def update(raw,z):
    root=NBT(raw).root()
    assert root['xPos']==125 and root['zPos']==z//16
    section,=[s for s in root["sections"] if s["Y"]==4]
    state=section["block_states"]
    def name(x):return x if isinstance(x,str) else x.get("id",x.get("Name",x.get("")))
    palette=list(map(name,state['palette']))
    bits=max(4,(len(palette)-1).bit_length())
    width=64//bits
    values=state["data"]
    fmt=">"+str(len(values))+"Q"
    original=struct.pack(fmt,*values)
    assert raw.count(original)==1
    for y in (74,75,76):
        index=((y%16)*16+z%16)*16+2014%16
        word,part=divmod(index,width)
        offset=part*bits
        mask=(1<<bits)-1
        assert palette[(values[word]>>offset)&mask]=="minecraft:air"
        values[word]=(values[word]&~(mask<<offset))|(palette.index(BRICK)<<offset)
    updated=raw.replace(original,struct.pack(fmt,*values))
    assert NBT(updated).root()==root
    return updated

def prepare(source,shadow,cfg):
    assert __debug__ and source.resolve()!=shadow.resolve()
    before=World(source)
    result=sample(source,cfg)
    assert result["mismatchBlockTypes"]=={"furnace-protect/minecraft:air":6},result['mismatchBlockTypes']
    assert all(before.matches(p,"minecraft:air") for p in POINTS)
    assert run(source,cfg)["realCells"]==9113
    for z in (2046,2050):
        name=f"r.3.{z//512}.mca"
        out=shadow/REG/name
        assert not out.is_symlink() and out.stat().st_nlink==1 and not out.samefile(source/REG/name)
        data=bytearray(out.read_bytes())
        assert data==(source/REG/name).read_bytes()
        i=4*((125%32)+32*((z//16)%32))
        off=int.from_bytes(data[i:i+3],"big")*4096
        cap=data[i+3]*4096
        assert 8192<=off and off+cap<=len(data)
        for k in range(0,4096,4):
            start=int.from_bytes(data[k:k+3],"big")*4096
            assert k==i or not data[k+3] or start>=off+cap or start+data[k+3]*4096<=off
        length,kind=struct.unpack_from(">IB",data,off)
        assert kind==2 and length+4<=cap
        raw=zlib.decompress(data[off+5:off+4+length])
        compressed=zlib.compress(update(raw,z),9)
        assert len(compressed)+5<=cap
        block=struct.pack(">IB",len(compressed)+1,kind)+compressed
        data[off:off+cap]=block.ljust(cap,b"\0")
        with out.open("wb") as f:
            f.write(data);f.flush();os.fsync(f.fileno())
    after=World(shadow)
    changes=set()
    for z0 in (2032,2048):
        for x in range(2000,2016):
            for z in range(z0,z0+16):
                for y in range(64,80):
                    p=(x,y,z)
                    if before.state(p)!=after.state(p):changes.add(p)
    assert changes==POINTS and all(after.matches(p,BRICK) for p in changes)
    assert sample(shadow,cfg)["ready"] and run(shadow,cfg)["realCells"]==9113
    print("DOORWAY105 PASS changed=6 sectionCellsCompared=8192 upper=9113 geometry=ready")
