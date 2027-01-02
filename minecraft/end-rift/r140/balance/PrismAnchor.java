package me.copimine.fabric.event;

import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;

/** One cast-specific lease, acquired only on the actual boss-arena central pedestal. */
public final class PrismAnchor {
 private static Guardian actor;
 private static Vec3 seat;
 private static long generation;
 public static boolean held(Guardian g){
  if(g.phase()!=0 || g.cast()!=1 || g.castAge(0)>=440 || !g.isAlive())return false;
  if(g.level().isClientSide())return true; // synchronized cast is the client's collision authority
  var r=RiftService.get();
  return actor==g && seat!=null && FirstSealBeam.start>=0 && r.state()!=null && r.bossGeneration()==generation && r.bossMob()==g;
 }
 static boolean prepare(Guardian g){
  var r=RiftService.get(); var a=r.bossArena();
  if(g.phase()!=0||r.state()==null||a==null||r.bossMob()!=g||!(g.level() instanceof ServerLevel w))return false;
  // Boss core = center of the boss arena, NOT the off-centre Wave I delivery core.
  var column=BlockPos.containing(a.x(),a.y(),a.z());
  if(!w.hasChunkAt(column))return false;
  var floorHit=w.clip(new net.minecraft.world.level.ClipContext(new Vec3(a.x(),a.y()+7,a.z()),new Vec3(a.x(),a.y()-10,a.z()),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,g)); if(floorHit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK||floorHit.getDirection()!=net.minecraft.core.Direction.UP)return false; double y=floorHit.getLocation().y;
  if(!Double.isFinite(y)||Math.abs(y-a.y())>7)return false;
  var floor=floorHit.getBlockPos();
  if(w.getBlockState(floor).getCollisionShape(w,floor).isEmpty()||!w.getFluidState(floor).isEmpty())return false;
  Vec3 p=new Vec3(a.x(),y+.004,a.z());
  if(!w.getWorldBorder().isWithinBounds(BlockPos.containing(p))||!w.noBlockCollision(g,g.getBoundingBox().move(p.subtract(g.position()))))return false;
  actor=g;seat=p;generation=r.bossGeneration();
  if(g.position().distanceToSqr(p)>1e-10)g.snapTo(p.x,p.y,p.z,g.getYRot(),g.getXRot());
  g.setDeltaMovement(Vec3.ZERO);
  return true;
 }
 // Never use the old off-centre fallback when the middle is unavailable; defer the spell.
 static Vec3 noFallback(Guardian g,ServerLevel w,net.minecraft.server.level.ServerPlayer p){return g.position();}
 static void hold(RiftService r,Guardian g){r.holdBoss(g);enforce(g);}
 public static void enforce(Guardian g){
  if(g.level().isClientSide()||!held(g))return;
  if(g.position().distanceToSqr(seat)>1e-10)g.snapTo(seat.x,seat.y,seat.z,g.getYRot(),g.getXRot());
  g.setDeltaMovement(Vec3.ZERO);g.getNavigation().stop();g.setSpeed(0);
 }
 static boolean after(boolean running,Guardian g){
  if(running){enforce(g);return true;}
  if(actor==g){
   // Also release if the participant list vanished, the arena was stopped or phase progressed.
   if(FirstSealBeam.start>=0){FirstSealBeam.start=-1;FinalBeam.aim=null;if(g.phase()==0&&g.cast()==1)g.cast(0,0);}
   actor=null;seat=null;
  }
  return false;
 }
 public static Vec3 movement(Vec3 wanted,Guardian g){return held(g)?Vec3.ZERO:wanted;}
 public static boolean pushable(boolean vanilla,Guardian g){return vanilla&&!held(g);}
}
