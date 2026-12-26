package me.copimine.fabric.event;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import static me.copimine.fabric.event.ArenaPhaseBridge.ok;

/** A single reviewed edit list for the December CopiMine arena. Never accepts arbitrary scripts. */
final class HallSurvey {
 static final String HASH="f8dd1676f77f407d2422e4e6ea64576293e60ef0728b6930ba91452621cc342f";
 record Edit(BlockPos p, BlockState before, BlockState after){}
 static void install(MinecraftServer server, Path dir) throws IOException {
  Path file=dir.resolve("install.tsv"),receipt=dir.resolve("installed-r74"),wal=dir.resolve("r74-pending");
  if(!Files.isRegularFile(file)||Files.exists(receipt))return;
  var r=RiftService.get();var a=r.arena();var w=server.overworld();
  ok(a!=null&&a.x()==2048.5&&a.y()==72&&a.z()==2048.5&&a.radius()==34&&!r.active(),"wrong arena");
  var bytes=ArenaPhaseBridge.read(file,600000);
  ok(ArenaPhaseBridge.sha(bytes).equals(HASH),"unapproved map changes");
  var plan=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),a);
  var surfaces=SurfacePlan.load(r.dir().resolve("event-surfaces"),a);
  ok(plan!=null&&surfaces!=null,"missing geometry");
  var cells=new LinkedHashMap<BlockPos,Edit>();boolean replay=Files.exists(wal);
  for(var line:new String(bytes,java.nio.charset.StandardCharsets.US_ASCII).lines().toList()){
   var q=line.split("\t");var p=SurfacePlan.pos(q,0);
   var prev=ArenaPhaseBridge.parse("minecraft:"+q[3]);var next=ArenaPhaseBridge.parse("minecraft:"+q[4]);
   var old=w.getBlockState(p);
   ok(!old.hasBlockEntity()&&(old.equals(prev)||replay&&old.equals(next)),"prior changed "+p+" "+old);
   ok(cells.put(p,new Edit(p,prev,next))==null,"duplicate position");
  }
  for(var c:plan.cells())ok(w.getBlockState(c.pos()).equals(c.before())&&!cells.containsKey(c.pos()),"changed cut "+c.pos());
  for(var e:surfaces.floor.entrySet())ok(w.getBlockState(e.getKey()).equals(e.getValue()),"changed deck");
  var seats=new HashMap<BlockPos,CalderaSurvey.Seat>();
  for(var e:CalderaSurvey.required(a).entrySet()){
   var p=e.getKey();var prev=w.getBlockState(p);
   boolean keep=cells.containsKey(p)||prev.hasBlockEntity()||!prev.getFluidState().isEmpty()||!CalderaBlueprint.priorAllowed(prev)||prev.is(Blocks.LIGHT)||p.getY()==71&&prev.isAir();
   seats.put(p,new CalderaSurvey.Seat(prev,!keep));
  }
  var furnace=FurnaceLease.dir(r);
  if(!Files.exists(furnace)&&Files.isRegularFile(Path.of("loopback-fixture.marker"))&&"127.0.0.1".equals(server.getLocalIp()))
   CalderaSurvey.export(furnace,a,seats);
  var fp=FurnaceLease.load(furnace,a);
  ok(fp!=null,"missing furnace");
  for(var c:fp.rows())ok(w.getBlockState(c.pos()).equals(c.prior())&&!cells.containsKey(c.pos()),"changed forge "+c.pos());
  if(!replay)Files.writeString(wal,HASH,StandardOpenOption.CREATE_NEW);
  else ok(HASH.equals(Files.readString(wal)),"bad installation journal");
  for(var e:cells.values()){
   if(!w.getBlockState(e.p).equals(e.after))w.setBlock(e.p,e.after,ArenaPhaseBridge.FLAGS,0);
   ok(w.getBlockState(e.p).equals(e.after),"could not place "+e.p);
  }
  server.saveEverything(true,true,true);
  Files.move(wal,receipt,StandardCopyOption.ATOMIC_MOVE);
  System.out.println("HALL_R74_INSTALLED cells="+cells.size()+" cut="+plan.cells().size()+" caldera="+fp.rows().size()+" gates="+plan.gates().size()+" deck="+surfaces.floor.size());
 }
}
