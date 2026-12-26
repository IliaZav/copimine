package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.*;import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.particles.ParticleTypes;import net.minecraft.network.chat.Component;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import net.minecraft.world.level.storage.LevelResource;import me.copimine.endevent.domain.EventPhase;import me.copimine.fabric.world.WorldModule;
/** Opt-in victory pad of a builder-authored room. Never touches the decorative portal, gate or signed prior world.
 * During a write crash the remaining empty interior fills idempotently; an unknown block/frame aborts all edits. */
public final class FinalRoomPortal implements DedicatedServerModInitializer{
 static BlockPos center,gate,arena;static boolean complete;static String lastBlockReason;static int lastWarnTick=Integer.MIN_VALUE/2;static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("CopiMine/FinalRoom");
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(FinalRoomPortal::load);ServerLifecycleEvents.SERVER_STOPPED.register(s->reset());ServerTickEvents.END_SERVER_TICK.register(FinalRoomPortal::tick);}
 static void reset(){center=gate=arena=null;complete=false;lastBlockReason=null;lastWarnTick=Integer.MIN_VALUE/2;}
 static void load(MinecraftServer s){reset();try{var f=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-route/route.properties");if(!Files.isRegularFile(f)||Files.size(f)>8192)return;var q=new Properties();try(var in=Files.newInputStream(f)){q.load(in);}if(!"1".equals(q.getProperty("schema"))||!"minecraft:overworld".equals(q.getProperty("dimension"))||!q.containsKey("victoryPortal")||!q.containsKey("victoryDoor"))return;var a=DungeonRiftEntry.xyz(q.getProperty("center"));var d=DungeonRiftEntry.xyz(q.getProperty("victoryDoor"));var c=DungeonRiftEntry.xyz(q.getProperty("victoryPortal"));int r=Integer.parseInt(q.getProperty("radius"));if(r<12||r>64||c.distSqr(a)<(double)r*r||c.distSqr(a)>256*256||d.distSqr(c)>32*32||Math.abs(c.getY()-a.getY())>16)throw new IllegalArgumentException("pad out of bounds");arena=a;gate=d;center=c;LOG.info("FINAL_ROOM_REGISTERED pad={} signedGate={} dormantUntilVictory=true",c,d);}catch(Exception e){reset();LOG.warn("Final room disabled: invalid local authoring");}}
 static boolean frame(ServerLevel w,BlockPos p,Direction d){var b=w.getBlockState(p);return b.is(Blocks.END_PORTAL_FRAME)&&b.getValue(EndPortalFrameBlock.HAS_EYE)&&b.getValue(EndPortalFrameBlock.FACING)==d;}
 static void blocked(ServerLevel w,BlockPos origin,String reason,BlockPos where,String msg){
  int now=w.getServer().getTickCount();
  if(reason.equals(lastBlockReason)&&now-lastWarnTick<600)return;
  lastBlockReason=reason;lastWarnTick=now;
  LOG.warn("FINAL_ROOM_PORTAL_BLOCKED reason={} at={} state={}",reason,where.toShortString(),w.getBlockState(where));
  for(var p:w.players())if(p.isAlive()&&!p.isSpectator()&&p.blockPosition().distSqr(origin)<=48*48)p.sendOverlayMessage(Component.literal(msg));
 }
 static void tick(MinecraftServer s){if(center==null)return;
  var w=s.overworld();
  if(complete){
   int t=s.getTickCount();
   if(t%4!=0||!loaded(w,center,2))return;
   if(w.players().stream().noneMatch(p->p.isAlive()&&!p.isSpectator()&&p.blockPosition().distSqr(center)<=28*28))return;
   double cx=center.getX()+.5,cy=center.getY(),cz=center.getZ()+.5;
   // Double-helix END_ROD spiral around the open portal rim.
   double angle=(t*.11)%(Math.PI*2);
   double yOff=.55+.75*(.5+.5*Math.sin(t*.07));
   double rad=1.42+.08*Math.sin(t*.13);
   w.sendParticles(ParticleTypes.END_ROD,cx+rad*Math.cos(angle),cy+yOff,cz+rad*Math.sin(angle),1,.03,.05,.03,.004);
   w.sendParticles(ParticleTypes.END_ROD,cx+rad*Math.cos(angle+Math.PI),cy+2.05-yOff*.75,cz+rad*Math.sin(angle+Math.PI),1,.03,.05,.03,.004);
   // Faint PORTAL column + subtle REVERSE_PORTAL shimmer.
   w.sendParticles(ParticleTypes.PORTAL,cx,cy+1.05,cz,3,.55,.55,.55,.04);
   if(t%8==0)w.sendParticles(ParticleTypes.REVERSE_PORTAL,cx,cy+.55,cz,4,.85,.18,.85,.022);
   // Subtle SOUL_FIRE_FLAME rim corners (alternating diagonal pairs every 4t -> all 4 every 8t).
   int flip=((t/4)&1)==0?1:-1;
   w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,cx+1.85*flip,cy+.34,cz+1.85,1,.02,.04,.02,.003);
   w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,cx-1.85*flip,cy+.34,cz-1.85,1,.02,.04,.02,.003);
   return;
  }
  if(s.getTickCount()%5!=0)return;var r=RiftService.get();if(r.phase()!=EventPhase.UNLOCKED||r.state()==null||!r.state().official||!WorldModule.endOpen()||r.arena()==null||!r.arena().world().equals("minecraft:overworld")||Math.abs(r.arena().y()-arena.getY())>.001||Math.abs(r.arena().x()-arena.getX()-.5)>.001||Math.abs(r.arena().z()-arena.getZ()-.5)>.001)return;
  if(!loaded(w,center,2)||!loaded(w,gate,1))return;
  if(!openIfReady(w,center,gate))return;
  complete=true;lastBlockReason=null;
  LOG.info("FINAL_ROOM_PORTAL_OPEN generation={} nativeDestination=the_end",r.bossGeneration());
 }
 static boolean loaded(ServerLevel w,BlockPos origin,int r){
  for(int x:new int[]{-r,r})for(int z:new int[]{-r,r})
   if(!w.hasChunkAt(origin.offset(x,0,z)))return false;
  return true;
 }
 static boolean openIfReady(ServerLevel w,BlockPos center,BlockPos gate){
  for(int z=-1;z<=1;z++)for(int y=0;y<7;y++){var p=gate.offset(0,y,z);if(!w.getBlockState(p).isAir()){blocked(w,center,"gate_obstructed",p,"Портал победы ждёт: проход заблокирован.");return false;}}
  for(int i=-1;i<=1;i++){
   BlockPos[][] checks={{center.offset(-2,0,i),center.offset(2,0,i),center.offset(i,0,-2),center.offset(i,0,2)}};
   Direction[] dirs={Direction.EAST,Direction.WEST,Direction.SOUTH,Direction.NORTH};
   for(int k=0;k<4;k++)if(!frame(w,checks[0][k],dirs[k])){blocked(w,center,"frame_invalid",checks[0][k],"Портал победы ждёт: рамка повреждена или без ока.");return false;}
  }
  for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){var p=center.offset(x,0,z);var b=w.getBlockState(p);
   if(!b.isAir()&&!b.is(Blocks.END_PORTAL)){blocked(w,center,"interior_obstructed",p,"Портал победы ждёт: внутри рамки посторонний блок.");return false;}
   if(!w.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP)){blocked(w,center,"floor_not_sturdy",p.below(),"Портал победы ждёт: под рамкой нет опоры.");return false;}
  }
  int changed=0;for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){var p=center.offset(x,0,z);if(w.getBlockState(p).isAir()){w.setBlockAndUpdate(p,Blocks.END_PORTAL.defaultBlockState());if(!w.getBlockState(p).is(Blocks.END_PORTAL))return false;changed++;}}
  if(changed>0){
   w.playSound(null,center,net.minecraft.sounds.SoundEvents.END_PORTAL_SPAWN,
       net.minecraft.sounds.SoundSource.BLOCKS,.7f,1f);
   w.sendParticles(ParticleTypes.REVERSE_PORTAL,
       center.getX()+.5,center.getY()+.6,center.getZ()+.5,48,1,.25,1,.06);
  }
  return true;
 }
}
