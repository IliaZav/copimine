"""Read the legal grid/bridge columns of a genuine spell. No block writes, no external server."""
def apply(s,runner):
 a='var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();'
 assert s.count(a)==1
 lab="""if(KilnFlood.plan!=null&&KilnFlood.covered.size()>0){var plan=KilnFlood.plan;var grid=plan.grid();var per=plan.legal();var saf=plan.safe();var fp=Files.newBufferedWriter(Path.of("hydro-before.tsv"));
 for(int i=per.nextSetBit(0);i>=0;i=per.nextSetBit(i+1)){int y=grid.floor()[i]/16;var pos=new BlockPos(grid.x(i),y,grid.z(i));fp.write(i+" "+grid.x(i)+" "+y+" "+grid.z(i)+" "+(saf.get(i)?1:0)+" "+(grid.underCore(i)?1:0)+" "+(KilnFlood.ready(w,i)?1:0)+" "+(KilnFlood.covered.contains(pos)?1:0));for(int d=0;d<9;d++){var b=w.getBlockState(pos.below(d));fp.write(" "+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath());}fp.newLine();}fp.close();
 System.out.println("EDGE_HYDRO_PROBE legal="+per.cardinality()+" safe="+saf.cardinality());done=true;s.halt(false);return;}
 """
 s=s.replace(a,a+lab)
 a='assert rc == 0, f"Server exited with {rc}"'
 runner=runner.replace(a,'assert rc == 0 and "EDGE_HYDRO_PROBE" in log and "MAP_NATIVE FAIL" not in log, log[-5000:]\nprint("NATIVE_HYDRO_GRID",trial);sys.exit(0)\n'+a)
 return s,runner
