#!/usr/bin/env python3
"""Tiny synthetic one-chunk tests: pack-index order, both palettes, signed properties, closed failure. No third-party deps."""
from pathlib import Path
import tempfile,unittest,struct,zlib,sys
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"tools"))
from preflight_arena_snapshot import World,NBT,rows
be=lambda t,x:struct.pack(">"+t,x)
def st(s):raw=s.encode();return be("H",len(raw))+raw
def tag(k,name,v):return bytes([k])+st(name)+v
def comp(*tags):return b"".join(tags)+b"\x00"
def seq(k,*vs):return bytes([k])+be("i",len(vs))+b"".join(vs)
def state(id,props=None,legacy=False):return comp(tag(8,"Name" if legacy else "id",st(id)),*([] if props is None else [tag(10,"Properties" if legacy else "properties",comp(*(tag(8,k,st(v)) for k,v in props.items())))]))
def mk(dir):
 # 4 bit slots, Y-Z-X iteration. First 2 entries: AIR, sideways froglight.
 values=[0]*256;values[1]=0x100 # index18 -> x=2, z=1, y=0
 pal=tag(9,"palette",seq(10,state("minecraft:air",legacy=True),state("minecraft:ochre_froglight",{"axis":"x"})))
 dat=tag(12,"data",be("i",256)+b"".join(be("Q",x) for x in values))
 sec=comp(tag(1,"Y",be("b",0)),tag(10,"block_states",comp(pal,dat)))
 root=tag(10,"",comp(tag(9,"block_entities",seq(10,comp(tag(8,"should_not_read",st("unrelated"))))),tag(3,"xPos",be("i",0)),tag(3,"zPos",be("i",0)),tag(9,"sections",seq(10,sec))))
 packed=zlib.compress(root);data=bytearray(12288);data[0:4]=b"\0\0\2\1";data[8192:8197]=be("I",len(packed)+1)+b"\2";data[8197:8197+len(packed)]=packed
 p=dir/"dimensions/minecraft/overworld/region/r.0.0.mca";p.parent.mkdir(parents=True);p.write_bytes(data);return root
class Test(unittest.TestCase):
 def test_bits_and_props(self):
  with tempfile.TemporaryDirectory() as d:
   root=mk(Path(d));w=World(Path(d));self.assertTrue(w.matches((2,0,1),"minecraft:ochre_froglight[axis=x]"));self.assertFalse(w.matches((2,0,1),"minecraft:ochre_froglight[axis=y]"));self.assertTrue(w.matches((3,0,1),"minecraft:air"));self.assertNotIn("block_entities",NBT(root).root());self.assertRaises(ValueError,w.state,(16,0,0))
 def test_hash_refuses_changes(self):
  with tempfile.TemporaryDirectory() as d:
   p=Path(d)/"mask.tsv";p.write_text("test\n");self.assertRaises(ValueError,rows,p,"0"*64)
if __name__=="__main__":unittest.main()
