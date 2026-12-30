package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.*;import net.minecraft.server.network.CommonListenerCookie;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;
public class WallThrow41Probe implements DedicatedServerModInitializer{
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{try{
   if(!Files.exists(Path.of("wall41-probe.marker"))||s.getPlayerCount()!=0)throw new IllegalStateException("Lab only");
   var w=s.overworld();var a=new ArenaConfig("minecraft:overworld",2048.5,72,2048.5,41,2048.5,72,2048.5);
   for(int ix=124;ix<=131;ix++)for(int iz=124;iz<=131;iz++)w.getChunk(ix,iz);
   var pr=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("ThrowFixture".getBytes()),"ThrowFixture");
   var p=new ServerPlayer(s,w,pr,CommonListenerCookie.createInitial(pr,false).clientInformation());
   Vec3[] origins={new Vec3(2048.5,75,2048.5),new Vec3(2050.5,74,2051.5),new Vec3(2045.5,73.8,2050.5),new Vec3(2055.5,72.8,2045.5)};
   for(int i=0;i<4;i++){var o=origins[i];p.setPos(o.x,o.y,o.z);p.setDeltaMovement(Vec3.ZERO);
    var plan=WallThrowPlanner.side(w,p,a,o,i);if(plan==null)throw new IllegalStateException("no physical throw path side="+i);
    Vec3 vel=plan.nativePlan().velocity();boolean wall=false;double distance=0;int tick=0;
    for(int t=1;t<=plan.nativePlan().ticks()+8;t++){p.move(MoverType.SELF,vel);
      if(!w.noBlockCollision(p,p.getBoundingBox())||a.distanceSqr(p.getX(),p.getZ())>41*41)throw new IllegalStateException("clipped player side="+i);
      if(!wall&&p.horizontalCollision){wall=WallThrowPlanner.actualWall(a,i,p.position());if(!wall)throw new IllegalStateException("unexpected impact side="+i);distance=p.position().subtract(o).horizontalDistance();tick=t;}
      if(p.verticalCollision&&vel.y<0){if(!wall)throw new IllegalStateException("did not reach wall");break;}
      vel=new Vec3(p.horizontalCollision?0:vel.x*.91,p.verticalCollision?-.0784:(vel.y-.08)*.98,p.horizontalCollision?0:vel.z*.91);p.setDeltaMovement(vel);
    }
    if(!wall||Math.abs(distance-plan.nativePlan().distance())>.15)throw new IllegalStateException("actual physics differs");
    System.out.println("WALL41_PROBE PASS side="+i+" actual="+distance+" wallTick="+tick+" planTick="+plan.wallTick()+" origin="+o+" wall="+plan.contact()+" velocity="+plan.nativePlan().velocity());
   }
  }catch(Exception e){e.printStackTrace();}finally{s.halt(false);}});}
}
