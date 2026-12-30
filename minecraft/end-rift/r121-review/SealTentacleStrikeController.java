package me.copimine.fabric.event;
import java.util.*;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.*;
import me.copimine.fabric.RiftMobs.Guardian;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.*;
/** Restores ONLY the newly approved massive ground-body attack using the existing rare-slot lifecycle. */
public final class SealTentacleStrikeController{
 public static final int FIRST_READY=160,COOLDOWN=1800,POST_GAP=12;
 static final int RETRY=28,HEARTBEAT=8;
 static final double DAMAGE=12.0;
 static final String KEY="tentacleStrikeCooldown";
 private Lease lease;
 private long readyAt=Long.MIN_VALUE,retryAt=Long.MIN_VALUE;
 private record Lease(SealTentacleStrikeFrame frame,UUID target,UUID owner,ServerLevel level,Set<UUID> viewers,Set<UUID> witnesses,Set<UUID> accepted){}
 static boolean combat(RiftService r,ServerLevel w,Guardian g){return w!=null&&w==r.bossWorld()&&g!=null&&g.isAlive()&&!g.isRemoved()&&g.level()==w&&g==r.bossMob()&&r.phase()==EventPhase.BOSS_ACTIVE&&g.phase()==3&&r.bossGeneration()>0&&CompactArena41.exact(r.bossArena());}
 static boolean eligible(RiftService r,ServerLevel w,ServerPlayer p){return p!=null&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&!p.hasDisconnected()&&p.level()==w&&r.bossParticipant(p);}
 static boolean compatible(ServerPlayer p){return ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE);}
 static boolean allCompatible(RiftService r,ServerLevel w){return r.bossPlayers().stream().allMatch(p->!eligible(r,w,p)||compatible(p));}
 static boolean openFoot(RiftService r,ServerLevel w,double x,double y,double z){
   var a=r.bossArena();if(a.distanceSqr(x,z)>(a.radius()-1)*(a.radius()-1))return false;
   if(!w.hasChunkAt(BlockPos.containing(x,y,z))||!SealTentacleStrikeTerrain.sameDeck(r.bossHazardFloor(x,z,y),y))return false;
   AABB box=new AABB(x-.18,y+.04,z-.18,x+.18,y+2.,z+.18);
   return w.getWorldBorder().isWithinBounds(box)&&w.noBlockCollision(null,box)&&!w.containsAnyLiquid(box);
 }
 static boolean footprint(RiftService r,ServerLevel w,SealTentacleStrikeFrame f){
   Vec3[] pts=GiantTentacleMotion.footprint(f);
   for(int j=0;j<pts.length;j++){
    Vec3 p=pts[j];Vec3 v=pts[Math.min(j+1,pts.length-1)].subtract(pts[Math.max(0,j-1)]).multiply(1,0,1).normalize();
    if(v.horizontalDistanceSqr()<.1)v=new Vec3(Math.cos(f.yaw()),0,Math.sin(f.yaw()));
    Vec3 n=new Vec3(-v.z,0,v.x);double radius=GiantTentacleMotion.width(j);
    for(double d:new double[]{0.,-radius,radius})if(!openFoot(r,w,p.x+n.x*d,f.y(),p.z+n.z*d))return false;
   }
   // The ends have rounded caps and the root is itself wide. No part can exit or pierce the signed shell.
   for(int j:new int[]{0,pts.length-1}){
    for(int k=0;k<8;k++){double a=k*Math.PI/4,d=GiantTentacleMotion.width(j);if(!openFoot(r,w,pts[j].x+Math.cos(a)*d,f.y(),pts[j].z+Math.sin(a)*d))return false;}
   }
   return true;
 }
 static boolean bodyClear(RiftService r,ServerLevel w,SealTentacleStrikeFrame f,double age){
   Vec3[] pts=GiantTentacleMotion.sample(f,age);var a=r.bossArena();double lim=a.radius()-1.;
   for(int j=0;j<pts.length;j++){
    Vec3 p=pts[j];double d=GiantTentacleMotion.width(j);if(p.y+d<f.y()+.04)continue;
    if(Math.abs(p.x-a.x())+d>lim||Math.abs(p.z-a.z())+d>lim||p.y+d>=a.y()+54.95)return false;
    AABB box=new AABB(p.x-d,Math.max(f.y()+.04,p.y-d),p.z-d,p.x+d,p.y+d,p.z+d);
    if(!WallThrowPlanner.loaded(w,box)||!w.noBlockCollision(null,box)||w.containsAnyLiquid(box))return false;
   }return true;
 }
 static SealTentacleStrikeFrame plan(RiftService r,ServerLevel w,Guardian g,ServerPlayer target){
   Vec3 v=target.position().subtract(g.position()).multiply(1,0,1).normalize();if(v.horizontalDistanceSqr()<.9)v=new Vec3(1,0,0);
   double angle=Math.atan2(v.z,v.x);long now=w.getGameTime();
   for(double da:new double[]{0.,.40,-.40,Math.PI*.5,-Math.PI*.5,Math.PI}){
     double yaw=Math.atan2(Math.sin(angle+da),Math.cos(angle+da));Vec3 dir=new Vec3(Math.cos(yaw),0,Math.sin(yaw));
     for(double distance:new double[]{16,13,20}){
       Vec3 root=target.position().subtract(dir.scale(distance));double floor=r.bossHazardFloor(root.x,root.z,target.getY());
       if(!Double.isFinite(floor)||Math.abs(floor-target.getY())>1.3||!openFoot(r,w,root.x,floor,root.z))continue;
       if(Math.hypot(root.x-g.getX(),root.z-g.getZ())<5.5)continue;
       var f=new SealTentacleStrikeFrame(r.bossGeneration(),now+1L,now,g.getId(),SealTentacleStrikeFrame.START,w.dimension().identifier().toString(),root.x,floor,root.z,yaw,GiantTentacleMotion.LENGTH);
       if(!GiantTentacleMotion.intersects(GiantTentacleMotion.footprint(f),target.getBoundingBox().inflate(1.0,0,1.0),true)||!footprint(r,w,f))continue;
       boolean clear=true;for(int t=8;t<=GiantTentacleMotion.RETRACT;t+=8)if(!bodyClear(r,w,f,t)){clear=false;break;}
       if(clear)return f;
     }
   }return null;
 }
 public boolean tryBegin(RiftService r,ServerLevel w,Guardian g){
  if(lease!=null||!combat(r,w,g))return false;long now=r.bossTick();
  if(readyAt==Long.MIN_VALUE)readyAt=now+FIRST_READY;
  if(now<readyAt||now<retryAt)return false;retryAt=now+RETRY;
  if(!allCompatible(r,w))return false;
  var players=r.bossPlayers().stream().filter(p->eligible(r,w,p)&&g.hasLineOfSight(p)).sorted(Comparator.comparingDouble(p->Math.abs(13-g.distanceTo(p)))).toList();
  for(ServerPlayer p:players.stream().limit(3).toList()){
   var f=plan(r,w,g,p);if(f==null)continue;var witnesses=new HashSet<UUID>();for(var q:r.bossPlayers())if(eligible(r,w,q)&&compatible(q))witnesses.add(q.getUUID());
   lease=new Lease(f,p.getUUID(),g.getUUID(),w,new HashSet<>(),witnesses,new HashSet<>());readyAt=now+COOLDOWN;g.cast(5,GiantTentacleMotion.END);hold(r,g,f);sync(r,lease);
   if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_GIANT_START owner="+g.getId()+" root="+new Vec3(f.x(),f.y(),f.z())+" yaw="+f.yaw()+" witnesses="+witnesses.size()+" cooldown="+COOLDOWN+" warningTicks="+(GiantTentacleMotion.RELEASE-GiantTentacleMotion.WARNING));return true;
  }return false;
 }
 static void hold(RiftService r,Guardian g,SealTentacleStrikeFrame f){
   r.holdBoss(g);float yaw=(float)Math.toDegrees(f.yaw())-90f;g.setYRot(yaw);g.setYBodyRot(yaw);g.setYHeadRot(yaw);
 }
 static boolean valid(RiftService r,Lease q,ServerLevel w,Guardian g){return q.level==w&&combat(r,w,g)&&q.owner.equals(g.getUUID())&&q.frame.generation()==r.bossGeneration()&&q.frame.bossId()==g.getId()&&allCompatible(r,w);}
 public boolean holdActive(RiftService r,ServerLevel w,Guardian g){
   var q=lease;if(q==null)return false;if(!valid(r,q,w,g)){stop(r);return false;}long age=w.getGameTime()-q.frame.startTick();
   if(age<0||age>=GiantTentacleMotion.END){stop(r);return false;}
   hold(r,g,q.frame);trim(r,q);
   if(age%HEARTBEAT==0){if(!bodyClear(r,w,q.frame,age)){stop(r);return true;}sync(r,q);}
   if(age==15){var root=BlockPos.containing(q.frame.x(),q.frame.y()-.05,q.frame.z());
     for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)if(dx*dx+dz*dz<=6){var b=root.offset(dx,0,dz);var bs=w.getBlockState(b);if(!bs.isAir())w.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,bs),b.getX()+.5,q.frame.y()+.15,b.getZ()+.5,4,.22,.48,.22,.17);}
   }
   if(age>=GiantTentacleMotion.RELEASE&&age<=GiantTentacleMotion.DAMAGE_END){
     for(var p:r.bossPlayers()){
       if(!eligible(r,w,p)||!q.witnesses.contains(p.getUUID())||q.accepted.contains(p.getUUID())||!compatible(p)||!w.hasChunkAt(p.blockPosition()))continue;
       if(!SealTentacleStrikeTerrain.sameDeck(r.bossHazardFloor(p.getX(),p.getZ(),q.frame.y()),q.frame.y())||!GiantTentacleMotion.hit(q.frame,age,p.getBoundingBox()))continue;
       Vec3[] pts=GiantTentacleMotion.sample(q.frame,age);Vec3 chest=p.position().add(0,.8,0),point=Arrays.stream(pts).min(Comparator.comparingDouble(chest::distanceToSqr)).orElseThrow();
       if(!r.bossClear(g,point,chest)||!r.bossDamage(p,g,DAMAGE))continue;
       q.accepted.add(p.getUUID());if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_GIANT_HIT player="+p.getId()+" age="+age+" damage="+DAMAGE+" actual="+p.position());
     }
   }
   if(age==88)r.bossSound(q.frame.x(),q.frame.y()+.5,q.frame.z(),SoundEvents.WARDEN_ATTACK_IMPACT,1.15f,.64f);
   return true;
 }
 static void sendClear(Lease q,UUID id){
   var p=q.level.getServer().getPlayerList().getPlayer(id);if(p!=null&&!p.hasDisconnected()&&compatible(p))ServerPlayNetworking.send(p,q.frame.clear());
 }
 static void trim(RiftService r,Lease q){q.witnesses.removeIf(id->{var p=r.bossPlayer(id);if(eligible(r,q.level,p)&&compatible(p))return false;if(q.viewers.remove(id))sendClear(q,id);return true;});}
 static void sync(RiftService r,Lease q){var now=new HashSet<UUID>();for(var p:r.bossPlayers())if(eligible(r,q.level,p)&&compatible(p)){now.add(p.getUUID());ServerPlayNetworking.send(p,q.frame);}
  for(var old:q.viewers)if(!now.contains(old))sendClear(q,old);q.viewers.clear();q.viewers.addAll(now);
 }
 public void watchdog(RiftService r){if(lease!=null){if(!valid(r,lease,r.bossWorld(),r.bossMob()))stop(r);else trim(r,lease);}}
 public void stop(RiftService r){var q=lease;if(q==null)return;lease=null;for(var id:q.viewers)sendClear(q,id);
  var g=r.bossMob();if(g!=null&&q.owner.equals(g.getUUID())&&g.cast()==5)g.cast(0,0);
  if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_GIANT_END accepted="+q.accepted.size()+" age="+(q.level.getGameTime()-q.frame.startTick()));
 }
 public void reset(RiftService r){stop(r);readyAt=retryAt=Long.MIN_VALUE;}
 public void snapshot(RiftService r,Map<String,Long> m){if(readyAt!=Long.MIN_VALUE)m.put(KEY,Math.clamp(readyAt-r.bossTick(),0L,(long)COOLDOWN));}
 public void restore(RiftService r,Map<String,Long> m){reset(r);if(m.containsKey(KEY))readyAt=r.bossTick()+Math.clamp(m.get(KEY),0,COOLDOWN);}
}
