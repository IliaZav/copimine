package me.copimine.fabric.event;
import java.lang.reflect.*;import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;import me.copimine.fabric.RiftMobs.Guardian;
final class LayoutProbe{
 static void log(ServerLevel w,ArenaConfig a,Guardian g,List<ServerPlayer> peers){
  try{
   if(!Boolean.getBoolean("copimine.test.iv"))return;
   var type=SealSceneDirector.class;var layout=type.getDeclaredMethod("layout",ServerLevel.class,ArenaConfig.class,Guardian.class,boolean.class);layout.setAccessible(true);
   var rf=type.getDeclaredMethod("roof",ServerLevel.class,ArenaConfig.class,Guardian.class,Vec3.class);rf.setAccessible(true);
   var p=g.position();var box=g.getBoundingBox();
   System.out.println("ACTUAL_LAYOUT_PROBE pos="+p+" phase="+g.phase()+" bbox="+box+" bodyClear="+SealSceneDirector.clearBody(w,g,p)+" floor="+SealSceneDirector.floorSupport(w,g,p)+" occupied="+SealSceneDirector.occupied(w,g,p)+" roof="+rf.invoke(null,w,a,g,p)+" peers="+peers.size()+" layout="+(layout.invoke(null,w,a,g,true)!=null));
   for(var b:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))){var state=w.getBlockState(b);if(!state.getCollisionShape(w,b).isEmpty())System.out.println("ACTUAL_LAYOUT_BLOCK "+b.toShortString()+" "+state);}
  }catch(Exception e){System.out.println("ACTUAL_LAYOUT_PROBE_FAIL "+e.getClass().getName());}
 }
}
