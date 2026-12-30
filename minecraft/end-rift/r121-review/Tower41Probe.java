package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.phys.*;import net.minecraft.world.level.ClipContext;
public class Tower41Probe implements DedicatedServerModInitializer{
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{try{
  if(!Files.exists(Path.of("tower41-probe.marker"))||s.getPlayerCount()!=0)throw new IllegalStateException("Lab only");
  var w=s.overworld();var a=new ArenaConfig("minecraft:overworld",2048.5,72,2048.5,41,2048.5,72,2048.5);
  for(int ix=124;ix<=131;ix++)for(int iz=124;iz<=131;iz++)w.getChunk(ix,iz);
  var plan=SurfacePlan.load(Path.of("surface"),a);
  for(var site:plan.sites(5)){var seat=BlockPos.containing(site.base());int slot=plan.sockets.entrySet().stream().filter(e->e.getValue().equals(seat)).findFirst().orElseThrow().getKey();
   var parts=plan.tower(slot);for(var p:parts){if(!w.getBlockState(p.pos()).equals(p.before()))throw new IllegalStateException("source drift");w.setBlock(p.pos(),p.shape(),2|16);}
  }
  for(var site:plan.sites(5)){
   var seat=BlockPos.containing(site.base());int slot=plan.sockets.entrySet().stream().filter(e->e.getValue().equals(seat)).findFirst().orElseThrow().getKey();double dx=seat.getX()+.5-a.x(),dz=seat.getZ()+.5-a.z();
   int x=Math.abs(dx)>Math.abs(dz)?(dx>0?1:-1):0,z=x==0?(dz>0?1:-1):0;var lamp=seat.offset(x,8,z);
   for(double n:new double[]{1.16,1.35,1.55,1.75,2.1}){
    var mouth=new Vec3(seat.getX()+.5-x*n,seat.getY()+8.43,seat.getZ()+.5-z*n);if(!w.getBlockState(lamp).is(Blocks.SHROOMLIGHT))mouth=site.base().add(0,2.22,0);
    int out=0,back=0;var detail=new ArrayList<String>();
    for(int q=0;q<8;q++){
     Vec3 target=new Vec3(a.x()+2*Math.cos(q),73.1,a.z()+2*Math.sin(q));
     var vx=WaveFourFlight.initial(mouth,target);var pos=mouth;var ret=WaveFourFlight.Kind.NONE;int t=0;
     for(;t<60;t++){var v=pos.add(vx);var c=WaveFourFlight.first(w,a,pos,v,List.of(),null);if(c.kind()!=WaveFourFlight.Kind.NONE){ret=c.kind();detail.add("out:"+c.kind()+"@"+c.at());break;}pos=v;if(pos.distanceTo(target)<=vx.length()){out++;break;}}
     var start=target;var bvel=WaveFourFlight.returning(start,mouth);var bx=new AABB(mouth,mouth).inflate(.64,.65,.64);
     for(t=0;t<60;t++){var v=start.add(bvel);var c=WaveFourFlight.first(w,a,start,v,List.of(),bx);if(c.kind()!=WaveFourFlight.Kind.NONE){if(c.kind().name().equals("SOCKET"))back++;else detail.add("ret:"+c.kind()+"@"+c.at());break;}start=v;}
    }
    System.out.println("TOWER41_PROBE slot="+slot+" nozzle="+n+" mouth="+mouth+" lamp="+w.getBlockState(lamp)+" outbound="+out+"/8 return="+back+"/8 details="+detail);
   }
  }
  System.out.println("TOWER41_PROBE_DONE");
 }catch(Exception e){e.printStackTrace();}finally{s.halt(false);}});}
}
