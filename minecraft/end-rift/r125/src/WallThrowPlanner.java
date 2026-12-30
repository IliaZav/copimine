package me.copimine.fabric.event;
import java.util.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.particles.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.*;import me.copimine.fabric.RiftMobs.Guardian;
/** Author-approved long throws: the vanilla swept collision solver and real wall/ground contacts;
 * never teleport or increase the original 12 HP throw damage. */
final class WallThrowPlanner{
 static final double MAX=3.79;static final Vec3[] DIRECTIONS={new Vec3(1,0,0),new Vec3(0,0,1),new Vec3(-1,0,0),new Vec3(0,0,-1)};
 record Plan(LastSealTerrain.ThrowPlan nativePlan,int side,Vec3 origin,Vec3 contact,int wallTick){}
 record Flight(Plan plan,long start,long expire,UUID boss,boolean hitWall){}
 static final Map<UUID,Plan> pending=new HashMap<>();static final Map<UUID,Flight> active=new HashMap<>();static long groupStart=-1;static final Set<Integer> used=new HashSet<>();static final Map<UUID,Integer> reserved=new HashMap<>();
 static boolean enabled(){var r=RiftService.get();return r!=null&&CompactArena41.exact(r.bossArena());}
 static boolean loaded(ServerLevel w,AABB a){for(int x=(int)Math.floor(a.minX)>>4;x<=((int)Math.floor(a.maxX)>>4);x++)for(int z=(int)Math.floor(a.minZ)>>4;z<=((int)Math.floor(a.maxZ)>>4);z++)if(!w.hasChunk(x,z))return false;return w.getWorldBorder().isWithinBounds(a);}
 static boolean actualWall(ArenaConfig a,int side,Vec3 point){double x=point.x-a.x(),z=point.z-a.z();return switch(side){case 0->x>a.radius()-1.30&&Math.abs(z)<8;case 1->z>a.radius()-1.30&&Math.abs(x)<8;case 2->x<-a.radius()+1.30&&Math.abs(z)<8;default->z<-a.radius()+1.30&&Math.abs(x)<8;};}
 static BlockPos wallBlock(ArenaConfig a,int side,Vec3 p){Vec3 d=DIRECTIONS[side];return BlockPos.containing(d.x==0?p.x:a.x()+d.x*a.radius(),p.y+1.,d.z==0?p.z:a.z()+d.z*a.radius());}
 static Plan simulate(ServerLevel w,ServerPlayer p,ArenaConfig a,Vec3 origin,Vec3 vel,int side){
   AABB box=p.getDimensions(Pose.STANDING).makeBoundingBox(origin);Vec3 pos=origin,v=vel;int hit=-1;Vec3 contact=null;
   if(!loaded(w,box)||!w.noBlockCollision(p,box))return null;
   for(int t=1;t<=92;t++){
     AABB swept=box.expandTowards(v);if(!loaded(w,swept)||w.containsAnyLiquid(swept))return null;
     Vec3 m=Entity.collideBoundingBox(p,v,box,w,List.of());boolean horizontal=Math.abs(v.x-m.x)>.0001||Math.abs(v.z-m.z)>.0001;boolean vertical=Math.abs(v.y-m.y)>.0001;
     pos=pos.add(m);box=box.move(m);
     if(a.distanceSqr(pos.x,pos.z)>a.radius()*a.radius()||pos.y<a.y()-.5||box.maxY>a.y()+55.01)return null;
     if(horizontal&&hit<0){
       if(!actualWall(a,side,pos)||w.getBlockState(wallBlock(a,side,pos)).getCollisionShape(w,wallBlock(a,side,pos)).isEmpty())return null;
       hit=t;contact=pos;
     }else if(horizontal&&hit>=0&&!actualWall(a,side,pos))return null;
     if(vertical&&v.y<0){
       if(hit<1||contact==null)return null;
       double dist=origin.subtract(contact).horizontalDistance();if(dist<8)return null;
       return new Plan(new LastSealTerrain.ThrowPlan(vel,dist,t),side,origin,contact,hit);
     }
     if(hit>=0)v=new Vec3(0,vertical?0:(v.y-.08)*.98,0);
     else v=new Vec3(v.x*.91,(vertical?-.08:(v.y-.08))*.98,v.z*.91);
   }
   return null;
 }
 static Plan side(ServerLevel w,ServerPlayer p,ArenaConfig a,Vec3 origin,int side){return side(w,p,a,origin,side,false);}
 static Plan side(ServerLevel w,ServerPlayer p,ArenaConfig a,Vec3 origin,int side,boolean group){
    Vec3 d=DIRECTIONS[side],per=new Vec3(-d.z,0,d.x);
    double cross=Math.clamp(origin.subtract(a.x(),0,a.z()).dot(per),-4.5,4.5);
    // Opposite opening and all corners are excluded by the signed contact check.
    Vec3 aim=new Vec3(a.x(),origin.y,a.z()).add(d.scale(a.radius()+.45)).add(per.scale(cross));
    Vec3 v=aim.subtract(origin).multiply(1,0,1);double distance=v.horizontalDistance();
    if(distance<8.5)return null;v=v.normalize();
    for(int n:new int[]{16,20,24,28,32,36,40,44,48,54,60,66}){
       double k=distance/((1-Math.pow(.91,n))/.09),vx=v.x*k,vz=v.z*k;
       if(Math.max(Math.abs(vx),Math.abs(vz))>MAX)continue;
       for(double height:group?new double[]{3.79,3.70,3.55,3.3,2.85,2.4,1.9}:new double[]{2.85,3.3,2.4,1.9,3.70}){
         var plan=simulate(w,p,a,origin,new Vec3(vx,height,vz),side);if(plan!=null)return plan;
       }
    }
    return null;
 }
 static LastSealTerrain.ThrowPlan plan(LastSealController lc,ServerLevel w,ServerPlayer p,Guardian g,Vec3 origin,Vec3 dir){
   var r=RiftService.get();var a=r.bossArena();if(!CompactArena41.exact(a)||p==null||!p.isAlive()||p.isCreative()||p.isSpectator()||p.level()!=w||!r.bossParticipant(p))return null;
   Vec3 preferred=origin.subtract(g.position()).multiply(1,0,1).normalize();if(preferred.lengthSqr()<.05)preferred=dir.multiply(1,0,1).normalize();
   int slot=-1;for(var grip:RaidHands.grips())if(grip.target()==p.getId()){slot=grip.slot();break;}
   if(slot>=0){
     // Distinct four directions assigned to actual four artist sockets (not linearly to a fixed target).
     int yawSide=Math.floorMod((int)Math.round((g.getYRot()+90)/90.),4);
     preferred=DIRECTIONS[Math.floorMod(yawSide+new int[]{-1,1,2,0}[slot],4)];
   }
   if(lc.cast!=null&&lc.cast.start!=groupStart){groupStart=lc.cast.start;used.clear();reserved.clear();}
   if(slot>=0&&reserved.containsKey(p.getUUID())){var result=side(w,p,a,origin,reserved.get(p.getUUID()),true);if(result==null)return null;pending.put(p.getUUID(),result);return result.nativePlan;}
   final Vec3 bias=preferred;final boolean group=slot>=0;
   List<Integer> order=new ArrayList<>(List.of(0,1,2,3));order.sort(Comparator.comparingDouble(i->(group&&slotUsed(i)?3:0)-DIRECTIONS[i].dot(bias)));
   for(int i:order){var result=side(w,p,a,origin,i,group);if(result!=null){pending.put(p.getUUID(),result);return result.nativePlan;}}return null;
 }
 /** Reserve the same real wall direction before the windup. This does not launch or damage. */
 static Vec3 reserve(LastSealController lc,ServerLevel w,ServerPlayer p,Guardian g,Vec3 finalOrigin,Vec3 direction){
   var r=RiftService.get();if(!enabled()||lc.cast==null)return direction;
   if(lc.cast.start!=groupStart){groupStart=lc.cast.start;used.clear();reserved.clear();}
   Integer old=reserved.get(p.getUUID());if(old!=null)return DIRECTIONS[old];
   int slot=-1;for(var grip:RaidHands.grips())if(grip.target()==p.getId()){slot=grip.slot();break;}
   if(slot<0)return direction;
   int yawSide=Math.floorMod((int)Math.round((g.getYRot()+90)/90.),4),wanted=Math.floorMod(yawSide+new int[]{-1,1,2,0}[slot],4);
   Vec3 preferred=DIRECTIONS[wanted];var occupied=new HashSet<Integer>(used);occupied.addAll(reserved.values());
   List<Integer> order=new ArrayList<>(List.of(0,1,2,3));order.sort(Comparator.comparingDouble(i->(occupied.contains(i)?3:0)-DIRECTIONS[i].dot(preferred)));
   for(int side:order){
      if(WallThrowPlanner.side(w,p,r.bossArena(),finalOrigin,side,true)==null)continue;
      reserved.put(p.getUUID(),side);if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_GRIP_WINDUP player="+p.getId()+" side="+side+" finalOrigin="+finalOrigin);return DIRECTIONS[side];
   }
   return direction;
 }
 static boolean slotUsed(int n){return used.contains(n);}
 static void launch(LastSealController lc,LastSealController.Cast c,ServerPlayer p,Guardian g){
  if(!enabled())return;Plan plan=pending.remove(p.getUUID());if(plan==null||plan.origin.distanceToSqr(p.position())>.02||plan.nativePlan.velocity().distanceToSqr(p.getDeltaMovement())>.01)return;
  long now=RiftService.get().bossTick();active.put(p.getUUID(),new Flight(plan,now,now+plan.nativePlan.ticks()+12L,g.getUUID(),false));used.add(plan.side);
  if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_WALL_THROW_LAUNCH player="+p.getId()+" hand="+(c==CompactHands.grip)+" side="+plan.side+" distance="+plan.nativePlan.distance()+" wallTick="+plan.wallTick+" velocity="+plan.nativePlan.velocity()+" contact="+plan.contact);
 }
 static void clear(){pending.clear();active.clear();used.clear();reserved.clear();groupStart=-1;}
 static boolean flying(ServerPlayer p){return active.containsKey(p.getUUID());}
 static void vanilla(ServerLevel w,ServerPlayer p,BlockPos block,boolean impact){
   BlockState bs=w.getBlockState(block);if(bs.isAir())return;
   w.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,bs),p.getX(),p.getY()+(impact?.9:.15),p.getZ(),impact?20:12,.28,.35,.28,.15);
   w.sendParticles(ParticleTypes.POOF,p.getX(),p.getY()+(impact?.9:.13),p.getZ(),impact?8:4,.22,.20,.22,.04);
 }
 static void tick(Guardian g){
   if(active.isEmpty())return;var r=RiftService.get();if(r==null||!enabled()||g.phase()!=3||r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE||r.bossMob()!=g){active.clear();pending.clear();used.clear();return;}
   var a=r.bossArena();if(!(g.level() instanceof ServerLevel w))return;long now=r.bossTick();
   for(var e:new ArrayList<>(active.entrySet())){
     var id=e.getKey();var flight=e.getValue();var p=r.bossPlayer(id);
     if(p==null||p.level()!=w||!p.isAlive()||p.isCreative()||p.isSpectator()||!r.bossParticipant(p)||now>=flight.expire||!g.getUUID().equals(flight.boss)){active.remove(id);continue;}
     p.resetFallDistance();
     if(!flight.hitWall&&now>flight.start+1&&actualWall(a,flight.plan.side,p.position())&&(p.horizontalCollision||p.position().subtract(flight.plan.contact).horizontalDistance()<=.5)){
       var wall=wallBlock(a,flight.plan.side,p.position());if(!w.getBlockState(wall).isAir()){
       vanilla(w,p,wall,true);active.put(id,new Flight(flight.plan,flight.start,flight.expire,flight.boss,true));
       if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_WALL_THROW_CONTACT player="+p.getId()+" side="+flight.plan.side+" actual="+flight.plan.origin.subtract(p.position()).horizontalDistance()+" pos="+p.position()+" age="+(now-flight.start)+" actualWall="+wall.toShortString());
       }
     }
     if(now>flight.start+3&&p.onGround()){
       vanilla(w,p,BlockPos.containing(p.getX(),p.getY()-.05,p.getZ()),false);active.remove(id);
     }
   }
 }
}

