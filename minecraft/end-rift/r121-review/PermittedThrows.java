package me.copimine.fabric.event;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
/** Preserve the original aim/strength whenever allowed. Never teleport a player or bypass the actual swept-volume planner. */
public final class PermittedThrows{
 private PermittedThrows(){}
 public static LastSealTerrain.ThrowPlan fallback(LastSealTerrain.ThrowPlan old,Vec3 from,AABB box,Vec3 fallback,LastSealTerrain.ThrowSpace space){
  if(old!=null)return old;
  var a=RiftService.get().bossArena();
  return a==null?null:around(from,box,new Vec3(a.x()-from.x,0,a.z()-from.z),space);
 }
 static LastSealTerrain.ThrowPlan around(Vec3 from,AABB box,Vec3 center,LastSealTerrain.ThrowSpace space){
  double len=center.horizontalDistance();
  if(len<.01)return null;
  var base=center.scale(1/len);
  for(int angle:new int[]{14,28,42}){
   LastSealTerrain.ThrowPlan best=null;double error=Double.POSITIVE_INFINITY;
   for(int sign:new int[]{1,-1}){
    var axis=base.yRot((float)Math.toRadians(sign*angle));
    for(double rise:LastSealTerrain.THROW_RISE)for(double speed:LastSealTerrain.THROW_SPEED){
     var plan=LastSealTerrain.simulate(from,box,axis.scale(speed).add(0,rise,0),space);
     if(plan==null)continue;
     double d=axis.scale(plan.distance()).subtract(center).horizontalDistanceSqr();
     if(d<len*len && d<error){best=plan;error=d;}
    }
   }
   if(best!=null)return best;
  }
  return null;
 }
}
