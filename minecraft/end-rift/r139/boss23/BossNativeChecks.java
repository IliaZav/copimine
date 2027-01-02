package me.copimine.fabric.event;

import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;

/** Assertions usable from an isolated Fabric-native server fixture; no admin or networking helpers. */
public final class BossNativeChecks {
 private BossNativeChecks(){}
 private static void require(boolean passed,String why){if(!passed)throw new AssertionError(why);}
 public static void warning(ServerLevel w,BlockPos p){
  var state=w.getBlockState(p);
  require(state==Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL,7),"vanilla shallow lava");
  require(w.getFluidState(p).getType()==Fluids.LAVA&&!w.getFluidState(p).isSource(),"real non-source fluid");
  require(((AttachmentTarget)w.getChunkAt(p)).getAttachedOrThrow(WarningLava.JOURNAL).contains(p.asLong()),"missing chunk-local undo");
  // Even an already queued fluid tick must not grow the warning into a new hazard.
  Fluids.LAVA.tick(w,p,state,w.getFluidState(p));require(w.getBlockState(p)==state,"uncontrolled warning tick");
 }
 public static void afterCrashReload(ServerLevel w,BlockPos p){
  var chunk=w.getChunkAt(p);
  require(chunk.getBlockState(p).is(Blocks.AIR),"saved warning not undone");
  require(!((AttachmentTarget)chunk).hasAttached(WarningLava.JOURNAL),"orphaned chunk-local undo");
 }
 public static void kiln(Guardian g){
  require(g.phase()==2,"phase III required");
  g.igniteForTicks(90);g.lavaHurt();
  require(g.fireImmune()&&!g.isOnFire()&&!g.displayFireAnimation(),"guardian is burning");
  require(ForgeRest.outgoing(8,g)==10,"phase III damage ratio");
 }
}