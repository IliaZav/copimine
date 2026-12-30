package me.copimine.fabric.event;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import me.copimine.endevent.domain.EventPhase;
import net.minecraft.world.level.levelgen.Heightmap;
public final class Arena41MergedVerify implements DedicatedServerModInitializer {
 static void ck(boolean ok,String msg){if(!ok)throw new IllegalStateException(msg);}
 static BlockPos p(String[] row){return new BlockPos(Integer.parseInt(row[0]),Integer.parseInt(row[1]),Integer.parseInt(row[2]));}
 @Override public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{try{
  ck(Files.isRegularFile(Path.of("merged-r41-lab-only.marker"))&&"127.0.0.1".equals(s.getLocalIp())&&s.getPlayerCount()==0,"isolated empty verification");
  var r=RiftService.get();var w=s.overworld();var a=r.arena();
  ck(r.state()==null&&r.phase()==EventPhase.UNCONFIGURED&&!r.active(),"native reset restore");
  ck(CompactArena41.exact(a)&&r.bossArena().radius()==41,"new radius absent");
  ck(ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),a)==null,"old large arena still active");
  for(int x=121;x<=134;x++)for(int z=121;z<=134;z++)w.getChunk(x,z);
  int cells=0,roof=0,wall=0;
  byte[] planData=Files.readAllBytes(Path.of("arena-cells.tsv"));
  String planSHA=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(planData));
  boolean centerClear=planSHA.equals("684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840");ck(centerClear||planSHA.equals("16d34df43d53144b4c28f856b97882fec2f512b39875b2807decdc255d1fc8f2"),"unrecognized CAS plan");
  for(var line:Files.readAllLines(Path.of("arena-cells.tsv"))){
   String[] row=line.split("\t");var pos=p(row);
   ck(w.getBlockEntity(pos)==null&&w.getBlockState(pos).equals(ArenaPhaseBridge.parse(row[4])),"native merged expected mismatch "+pos);cells++;
  }
  ck(cells==(centerClear?45919:45918),"exact CAS count");if(centerClear){ck(w.getBlockState(new BlockPos(2048,72,2048)).isAir(),"approved center clearance missing");ck(w.getBlockState(new BlockPos(2048,71,2048)).is(net.minecraft.world.level.block.Blocks.DEEPSLATE_TILES),"real floor changed");}
  var manifest=CompactArena41.checked(r.dir(),a);
  for(var line:Files.readAllLines(manifest.resolve("shell.tsv"))){
   String[] row=line.split("\t");var pos=p(row);
   ck(w.getBlockEntity(pos)==null&&w.getBlockState(pos).equals(ArenaPhaseBridge.parse(row[3])),"native merged shell mismatch "+pos);
   if(pos.getY()==127)roof++;else wall++;
  }
  ck(roof==6889&&wall==17986,"native shell counts");
  int gate=0;for(var line:Files.readAllLines(r.dir().resolve("iv-abyss/iv-victory-gate.tsv"))){
   if(line.startsWith("#")||line.isBlank())continue;
   String[] row=line.split("\t");var pos=p(row);
   ck(w.getBlockEntity(pos)==null&&w.getBlockState(pos).equals(ArenaPhaseBridge.parse(row[3])),"native gate "+pos);
   gate++;
  }
  ck(gate==70,"gate count");
  int entry=0;for(int x=1944;x<2048;x++)for(int y=72;y<=73;y++){
   var pos=new BlockPos(x,y,2048);
   ck(w.getBlockState(pos).getCollisionShape(w,pos).isEmpty()&&w.getBlockState(pos.below(y-71)).isFaceSturdy(w,pos.below(y-71),Direction.UP),"protected entrance "+pos);entry++;
  }
  var repair=new BlockPos(2078,71,2047);
  ck(w.getBlockState(repair).is(net.minecraft.world.level.block.Blocks.DEEPSLATE_TILES),"protected actual repair overwritten");
  int hm=0;
  for(int x=125;x<=130;x++)for(int z=125;z<=130;z++){
   var chunk=w.getChunk(x,z);
   var before=new int[Heightmap.Types.values().length][256];
   for(var type:Heightmap.Types.values()){
    for(int xx=0;xx<16;xx++)for(int zz=0;zz<16;zz++)before[type.ordinal()][xx+16*zz]=chunk.getHeight(type,xx,zz);
   }
   Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
   for(var type:Heightmap.Types.values()){
    if(!type.sendToClient()&&type.name().contains("WG"))continue;
    for(int xx=0;xx<16;xx++)for(int zz=0;zz<16;zz++)ck(before[type.ordinal()][xx+16*zz]==chunk.getHeight(type,xx,zz),"heightmap mismatch "+x+"/"+z+" type="+type);
   }
   hm++;
  }
  var proof="MERGED_R41_NATIVE_PASS cells="+cells+" roof="+roof+" wall="+wall+" gate="+gate+" protectedEntry="+entry+" protectedRepair=true nativeHeightmaps="+hm+" eventUnconfigured=true";
  Files.writeString(Path.of("merged-r41.ok"),proof);System.out.println(proof);
 }catch(Throwable e){System.err.println("MERGED_R41_NATIVE_FAIL "+e.getClass().getName()+": "+e.getMessage());}finally{s.halt(false);}});}
}
