package me.copimine.fabric.event;
import java.nio.file.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.LevelResource;

public final class RouteTrial implements DedicatedServerModInitializer {
 static void check(boolean value, String test) {
  if(!value)throw new AssertionError(test);
 }
 static void frame(ServerLevel w,BlockPos p,Direction d){
  w.setBlockAndUpdate(p,Blocks.END_PORTAL_FRAME.defaultBlockState()
   .setValue(EndPortalFrameBlock.HAS_EYE,true).setValue(EndPortalFrameBlock.FACING,d));
 }
 public void onInitializeServer(){
  ServerTickEvents.END_SERVER_TICK.register(s->{
   if(s.getTickCount()!=35)return;
   try{
    check("127.0.0.1".equals(s.getLocalIp()) && Files.exists(Path.of("loopback-fixture.marker")),"lab only");
    var w=s.overworld();var r=RiftService.get();
    check(r.setArenaAt(s,.5,63,.5,26)==1,"arena");
    var dir=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-route");
    Files.createDirectories(dir);
    Files.writeString(dir.resolve("route.properties"),"schema=1\ndimension=minecraft:overworld\ncenter=0,63,0\nfirst=gallery\nlast=crypt\nradius=26\nseals=5,63,0;11,63,0\naltar=8,63,0\nvictoryDoor=28,63,0\nvictoryPortal=32,63,0\n");
    DungeonRiftEntry.load(s);FinalRoomPortal.load(s);
    check(DungeonRiftEntry.mapped(w),"route mapping");
    var c=FinalRoomPortal.center;var gate=FinalRoomPortal.gate;
    check(c!=null&&gate!=null,"room");
    var bridge=r.dir().resolve("arena-phase-bridge");
    Files.createDirectories(bridge);
    var file=bridge.resolve(ArenaPhaseBridge.CONFIG);
    Files.writeString(file,"enabled=true\nschema=999\n");
    check(!DungeonRiftEntry.readyForPledge(r,null),"invalid bridge");
    Files.delete(file);
    var furnace=FurnaceLease.dir(r);
    Files.createDirectories(furnace);
    Files.writeString(furnace.resolve(FurnaceLease.CFG),"enabled=true\nschema=999\n");
    check(!DungeonRiftEntry.readyForPledge(r,null),"invalid furnace");
    Files.delete(furnace.resolve(FurnaceLease.CFG));
    check(DungeonRiftEntry.readyForPledge(r,null),"legacy");
    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
     w.setBlockAndUpdate(c.offset(x,-1,z),Blocks.OBSIDIAN.defaultBlockState());
    check(!FinalRoomPortal.openIfReady(w,c,gate),"missing frames");
    for(int i=-1;i<=1;i++){
     frame(w,c.offset(-2,0,i),Direction.EAST);frame(w,c.offset(2,0,i),Direction.WEST);
     frame(w,c.offset(i,0,-2),Direction.SOUTH);frame(w,c.offset(i,0,2),Direction.NORTH);
    }
    w.setBlockAndUpdate(gate,Blocks.IRON_BLOCK.defaultBlockState());
    check(!FinalRoomPortal.openIfReady(w,c,gate),"closed gate");
    w.removeBlock(gate,false);
    var foreign=c.offset(1,0,1);
    w.setBlockAndUpdate(foreign,Blocks.DIAMOND_BLOCK.defaultBlockState());
    check(!FinalRoomPortal.openIfReady(w,c,gate)&&w.getBlockState(c).isAir()&&w.getBlockState(foreign).is(Blocks.DIAMOND_BLOCK),"atomic preflight");
    w.removeBlock(foreign,false);
    w.setBlockAndUpdate(c,Blocks.END_PORTAL.defaultBlockState());
    check(FinalRoomPortal.openIfReady(w,c,gate),"partial recovery");
    check(FinalRoomPortal.openIfReady(w,c,gate),"idempotent");
    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
     check(w.getBlockState(c.offset(x,0,z)).is(Blocks.END_PORTAL),"portal");
    check(!ForgeChains.ventOpen(0)&&!ForgeChains.ventOpen(1),"phantom jet");
    System.out.println("ROUTE_NATIVE PASS invalidBridge invalidFurnace legacy missingFrames closedGate foreignBlock recovery ninePortalCells repeat noPhantomJet");
   }catch(Throwable problem){System.out.println("ROUTE_NATIVE FAIL "+problem);problem.printStackTrace();}
   s.halt(false);
  });
 }
}
