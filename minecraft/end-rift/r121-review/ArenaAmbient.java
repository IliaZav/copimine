package me.copimine.fabric.event;
import me.copimine.endevent.domain.EventPhase;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;
import java.util.*;
/** Only the exact armed encounter volume. Never delete or force-load; exempt event/owned/named mobs. */
public final class ArenaAmbient implements DedicatedServerModInitializer{
 static final Map<Mob,EntitySpawnReason> origin=new WeakHashMap<>();static final Map<UUID,Vec3> moved=new HashMap<>();
 static Set<UUID> initial=new HashSet<>();static ServerLevel owner;static long generation=-1;
 static boolean xyz(ArenaConfig a,double x,double y,double z){return Math.abs(x-a.x())<=a.radius()+.5&&Math.abs(z-a.z())<=a.radius()+.5&&y>=a.y()-4&&y<=a.y()+CompactArena41.height(a);}
 static boolean armed(RiftService r){return r!=null&&r.active()&&r.phase()!=EventPhase.COLLECTING&&r.phase()!=EventPhase.READY_FOR_PLAYERS&&r.phase()!=EventPhase.RECOVERY_REQUIRED&&r.phase()!=EventPhase.UNCONFIGURED;}
 static boolean same(RiftService r,ServerLevel w){return r!=null&&r.arena()!=null&&w.dimension().identifier().toString().equals(r.arena().world());}
 public static boolean blocked(ServerLevel w,BlockPos p){var r=RiftService.get();return armed(r)&&same(r,w)&&xyz(r.arena(),p.getX()+.5,p.getY(),p.getZ()+.5);}
 public static void born(Mob m,EntitySpawnReason k){if(m.level() instanceof ServerLevel w){var r=RiftService.get();if(same(r,w)&&Math.abs(m.getX()-r.arena().x())<=r.arena().radius()+16&&Math.abs(m.getZ()-r.arena().z())<=r.arena().radius()+16&&Math.abs(m.getY()-r.arena().y())<=CompactArena41.height(r.arena())+8)origin.put(m,k);}}
 static boolean eligible(Mob m){
  if(!m.isAlive()||m.hasCustomName()||m.isPersistenceRequired()||m.requiresCustomPersistence()||m.isLeashed()||m.isPassenger()||m.isVehicle()||m instanceof OwnableEntity||m instanceof TamableAnimal||!m.entityTags().isEmpty())return false;
  return m.getType().getCategory()==MobCategory.MONSTER&&BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getNamespace().equals("minecraft")&&m.getClass().getName().startsWith("net.minecraft.");
 }
 static boolean safe(ServerLevel w,Mob m,Vec3 p){
  var feet=BlockPos.containing(p);if(!w.hasChunkAt(feet)||!w.getWorldBorder().isWithinBounds(feet)||!w.getFluidState(feet).isEmpty())return false;
  var floor=w.getBlockState(feet.below());if(!floor.isFaceSturdy(w,feet.below(),Direction.UP)||floor.is(Blocks.MAGMA_BLOCK)||floor.is(Blocks.CAMPFIRE)||floor.is(Blocks.SOUL_CAMPFIRE)||floor.is(Blocks.CACTUS)||w.getBlockState(feet).is(Blocks.FIRE)||w.getBlockState(feet).is(Blocks.SOUL_FIRE))return false;
  var box=m.getBoundingBox().move(p.subtract(m.position()));return w.noCollision(m,box)&&w.getEntities(m,box.inflate(.15),e->e instanceof LivingEntity).isEmpty();}
 static Vec3 outside(ServerLevel w,ArenaConfig a,Mob m){
  double ang=Math.atan2(m.getZ()-a.z(),m.getX()-a.x());for(int j=0;j<20;j++){double dir=ang+(j%2==0?1:-1)*((j+1)/2)*Math.PI/10,dx=Math.cos(dir),dz=Math.sin(dir),f=(a.radius()+6+(j%3)*1.5)/Math.max(Math.abs(dx),Math.abs(dz));int x=(int)Math.floor(a.x()+f*dx),z=(int)Math.floor(a.z()+f*dz),y=(int)Math.floor(m.getY());for(int step=0;step<18;step++){int d=(step%2==0?1:-1)*((step+1)/2);var p=new Vec3(x+.5,y+d,z+.5);if(safe(w,m,p))return p;}}return null;
 }
 static void release(){if(owner!=null)for(var e:moved.entrySet()){var v=owner.getEntity(e.getKey());if(v instanceof Mob m&&eligible(m)&&safe(owner,m,e.getValue()))m.teleportTo(e.getValue().x,e.getValue().y,e.getValue().z);}
 moved.clear();initial.clear();owner=null;generation=-1;}
 public static void tick(ServerLevel w){
  var r=RiftService.get();if(!armed(r)||!same(r,w)){if(owner==w)release();return;}if(w.getGameTime()%15!=0)return;var a=r.arena();var box=new AABB(a.x()-a.radius()-.5,a.y()-4,a.z()-a.radius()-.5,a.x()+a.radius()+.5,a.y()+CompactArena41.height(a),a.z()+a.radius()+.5);
  boolean fresh=owner!=w||generation!=r.state().generation;if(fresh){release();owner=w;generation=r.state().generation;}
  var found=w.getEntitiesOfClass(Mob.class,box,ArenaAmbient::eligible);if(fresh)for(var m:found)if(!origin.containsKey(m))initial.add(m.getUUID());
  // An old, saved hostile whose origin was unavailable may be displaced only before wave actors spawn or in the solo-boss scene. A vanilla actor created by an encounter is never treated as ambient.
  for(var m:found){var reason=origin.get(m);boolean firstOrFinal=initial.contains(m.getUUID())||(reason==null&&r.phase()==EventPhase.BOSS_ACTIVE&&r.bossMob()!=null&&r.bossMob().phase()==3);boolean pre=firstOrFinal&&(r.phase()==EventPhase.START_RITUAL||r.phase()==EventPhase.BOSS_ACTIVE||r.phase()==EventPhase.BOSS_FINISH);
   if(reason!=EntitySpawnReason.NATURAL&&reason!=EntitySpawnReason.CHUNK_GENERATION&&!pre)continue;if(!xyz(a,m.getX(),m.getY(),m.getZ()))continue;
   var to=outside(w,a,m);if(to==null)continue;moved.putIfAbsent(m.getUUID(),m.position());m.teleportTo(to.x,to.y,to.z);m.getNavigation().stop();m.setTarget(null);}
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(server->{var r=RiftService.get();if(r!=null&&r.bossWorld()!=null)tick(r.bossWorld());else if(owner!=null)release();});ServerLifecycleEvents.SERVER_STOPPING.register(s->{release();origin.clear();});}
}
