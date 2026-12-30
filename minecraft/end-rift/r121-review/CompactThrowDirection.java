package me.copimine.client;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.Entity;import me.copimine.fabric.event.ArenaFrame;
/** Release pose follows the actual victim's replicated movement rather than old forced inward fling. */
final class CompactThrowDirection{
 static Vec3 vector(ArenaFrame frame,Vec3 anchor,Entity victim){
  if(frame.radius()!=41)return frame.center().subtract(anchor);
  if(victim!=null&&victim.isAlive()){
   var v=victim.getDeltaMovement().multiply(1,0,1);if(v.horizontalDistanceSqr()>.025)return v;
   var d=victim.position().subtract(anchor).multiply(1,0,1);if(d.horizontalDistanceSqr()>.18&&d.horizontalDistanceSqr()<1800)return d;
  }
  return anchor.subtract(frame.center());
 }
}
