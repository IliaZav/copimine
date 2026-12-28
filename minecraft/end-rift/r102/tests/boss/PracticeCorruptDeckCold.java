package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import java.lang.reflect.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.Blocks;
/** Negative regression for the independent LAB post-combat world: zero terrain writes, ordinary signed guard MUST refuse. Not a game entrypoint. */
public final class PracticeCorruptDeckCold implements DedicatedServerModInitializer {
 static void require(boolean v,String m){if(!v)throw new AssertionError(m);}
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{if(s.getTickCount()!=80)return;try{
  require("127.0.0.1".equals(s.getLocalIp())&&Files.exists(Path.of("private-broken-deck-readonly.marker")),"isolated cold geometry only");
  var r=RiftService.get();var w=s.overworld();var dir=r.dir().resolve("arena-phase-bridge");var p=ArenaPhaseBridge.load(dir,r.arena());for(int x=122;x<=132;x++)for(int z=123;z<=132;z++)w.getChunk(x,z);
  var missing=new BlockPos(2088,71,2073);require(w.getBlockState(missing).isAir(),"original broken snapshot required");
  var before=p.cells().stream().map(c->w.getBlockState(c.pos())).toList();require(before.size()==16053&&before.stream().allMatch(v->v.isAir()),"fully collapsed initial state required");
  var cons=ArenaPhaseBridge.class.getDeclaredConstructor(ArenaPhaseBridge.Plan.class,long.class,Path.class); cons.setAccessible(true);var bridge=cons.newInstance(p,71L,dir);
  var restore=ArenaPhaseBridge.class.getDeclaredMethod("restore",ServerLevel.class);restore.setAccessible(true);
  try{restore.invoke(bridge,w);throw new AssertionError("restore accepted a missing safe deck");}catch(InvocationTargetException e){String m=String.valueOf(e.getCause().getMessage());require(m.contains("signed safe deck drift")&&m.contains("x=2088, y=71, z=2073"),"unexpected refusal: "+m);}
  require(w.getBlockState(missing).isAir()&&p.cells().stream().map(c->w.getBlockState(c.pos())).toList().equals(before),"terrain mutated");
  System.out.println("R104_COLD_DECK_PASS actualPostcombat=2088,71,2073 before=AIR after=AIR nativeRestore=REFUSED cutUnchanged=16053/16053 participants=0 noTerrainRepair=true");
 }catch(Throwable z){System.out.println("R104_COLD_DECK_FAIL "+z);z.printStackTrace();}finally{s.halt(false);}});}
}
