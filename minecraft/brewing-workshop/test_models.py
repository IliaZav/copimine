from pathlib import Path
import json,sys,subprocess
root=Path("../event-2612").resolve()
tests=root/"r102/tests"
output=Path("qa/r102models").resolve()
output.mkdir(parents=True,exist_ok=True)
data=json.loads(Path("presets.json").read_text())
s=(tests/"BrewLabTrial.java").read_text()
s=s.replace("runAll(srv);","validateWorkshop(srv.overworld());")
body="""static void validateWorkshop(ServerLevel w){
  for(int n=0;n<4;n++){
    BlockPos start=new BlockPos(200,150+n*26,203);
    var vats=new ArrayList<BlockPos>();
    for(String line:LAYOUT[n].split(";")){
      var a=line.split(",");
      var p=start.offset(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));
      var block=vanilla(a[3]);
      if(block.hasProperty(BlockStateProperties.LIT))block=block.setValue(BlockStateProperties.LIT,false);
      if(block.hasProperty(BlockStateProperties.HORIZONTAL_FACING))block=block.setValue(BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.SOUTH);
      if(block.is(Blocks.LEVER))block=block.setValue(BlockStateProperties.ATTACH_FACE,net.minecraft.world.level.block.state.properties.AttachFace.WALL);
      if(block.is(Blocks.WATER_CAULDRON)){block=block.setValue(LayeredCauldronBlock.LEVEL,3);if(n!=3||p.getY()==start.getY()+2)vats.add(p);}
      w.setBlock(p,block,2);
    }
    for(var seed:vats){
      var t=BrewGraph.scan(w,seed);
      req(t!=null,"Missing assembly");
      var st=new BrewLabModule.Still(w,t);
      boolean outlet=StillFlow.trace(st.toFrame(false)).spout()!=null;
      if(seed.equals(vats.getFirst()))System.out.println("TEST_WORKSHOP preset="+n+" vats="+t.vatCount()+" heat="+t.heatBeds().size()+" pipes="+t.pipes().size()+" valve="+t.hasPhysicalValve()+" mixer="+t.hasMixer()+" press="+(t.pressPos()!=null)+" powder="+(t.powderPos()!=null)+" barrel="+(t.barrelPos()!=null)+" route="+outlet);
      req(t.vatCount()==new int[]{3,1,9,4}[n]&&!t.heatBeds().isEmpty()&&t.hasPhysicalValve()&&t.barrelPos()!=null&&outlet,"connection "+n);
      req(n!=3||t.hasWaterScrubber(),"no scrubber");
      req(n==1||t.hasMixer()&&t.pressPos()!=null&&t.powderPos()!=null,"modules "+n);
      req(w.getBlockState(t.valvePos()).canSurvive(w,t.valvePos()),"lever support");
    }
  }
}
"""
arr=','.join(json.dumps(';'.join(f"{b['x']},{b['y']},{b['z']},{b['t']}" for b in sorted(bl,key=lambda x:x["y"]))) for bl in data)
s=s.rstrip()[:-1]+body+'static final String[] LAYOUT={'+arr+'};\n}'
(output/"BrewLabTrial.java").write_text(s,encoding="utf-8")
runner=(tests/'run_brew_trial.py').read_text().replace('root = Path(__file__).resolve().parents[2]',f'root = Path({str(root)!r})').replace('root / "brew-qa-classes"',f'Path({str(output/"classes")!r})').replace('root / "brew102Final"',f'Path({str(output/"server")!r})').replace("trial.resolve().parent==root","trial.resolve().parent==Path(__file__).resolve().parent").replace('root / "brew-only.jar"',f'Path({str(output/"fixture.jar")!r})').replace('"r102/tests/BrewLabTrial.java"',repr(str(output/'BrewLabTrial.java')))
(output/'run.py').write_text(runner,encoding='utf-8')
with open(output/'result.txt','w',encoding='utf-8') as log:
 r=subprocess.run([sys.executable,str(output/'run.py')],stdout=log,stderr=subprocess.STDOUT)
print((output/'result.txt').read_text(encoding="utf-8",errors="replace")[-950:]);sys.exit(r.returncode)
