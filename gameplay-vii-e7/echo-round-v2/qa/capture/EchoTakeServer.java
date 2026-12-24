package me.copimine.fabric.test;
import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.WaveSevenCastFrame;import me.copimine.fabric.auth.AuthModule;import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.level.GameType;import net.minecraft.world.level.gamerules.GameRules;import net.minecraft.world.phys.*;
public final class EchoTakeServer implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Vec3 center;boolean started;int age,joined,kick,backFrames,sideHits,late;Vec3 crossFrom,crossTo;boolean consumables;boolean printed,bad;
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,src,raw,dealt,blocked)->{
  if(!(dest instanceof ServerPlayer p)||!(src.getEntity() instanceof RiftMobs.Echo e)||blocked||dealt<=0)return;var eye=e.getEyePosition();var box=p.getBoundingBox().inflate(.075);var v=Vec3.directionFromRotation(e.getXRot(),e.yBodyRot);
  boolean ok=box.contains(eye)||box.clip(eye,eye.add(v.scale(3.1))).isPresent();if(!ok)bad=true;sideHits++;
  System.out.printf("E3_FILM_HIT tick=%d angle=%.1f ray=%b%n",age,angle(p,e),ok);});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 static float angle(ServerPlayer p,RiftMobs.Echo e){var v=p.position().subtract(e.position());return Math.abs(net.minecraft.util.Mth.wrapDegrees(e.yBodyRot-(float)Math.toDegrees(Math.atan2(-v.x,v.z))));}
 void tick(MinecraftServer s){try{var w=s.overworld();if(center==null){center=ArenaR7.install(w);s.getGameRules().set(GameRules.SPAWN_MONSTERS,false,s);if(h.arena()==null)h.setArenaAt(s,center.x,center.y,center.z,56);return;}
  if(s.getPlayerList().getPlayers().size()!=1)return;var p=s.getPlayerList().getPlayers().getFirst();if(!p.getGameProfile().name().equals("EchoReview")||!AuthModule.isAuthenticated(p)||!ServerPlayNetworking.canSend(p,WaveSevenCastFrame.ID)||!p.connection.hasClientLoaded())return;
  if(!started){++joined;double previewPhi=Math.floorMod(p.getUUID().hashCode(),8)*Math.PI/4;float previewYaw=(float)Math.toDegrees(Math.atan2(-Math.cos(previewPhi),Math.sin(previewPhi)));
   if(joined==1)p.connection.teleport(center.x,center.y,center.z,previewYaw,4); // Give the genuine client time to mesh the QA room before spawning the actor.
   if(joined<115)return;consumables=Files.isRegularFile(Path.of("MEALS-REVIEW"));p.setGameMode(GameType.SURVIVAL);p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(28);p.setHealth(28);p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
   if(Files.isRegularFile(Path.of("E6-FORM"))){p.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.IRON_BOOTS));p.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.IRON_LEGGINGS));p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.DIAMOND_CHESTPLATE));p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));}
   if(consumables){p.getInventory().setItem(1,net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.STRONG_HEALING));p.getInventory().setItem(2,net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.STRENGTH));p.getInventory().setItem(3,new ItemStack(Items.COOKED_BEEF,1));}
   double phi=Math.floorMod(p.getUUID().hashCode(),8)*Math.PI/4;float yaw=(float)Math.toDegrees(Math.atan2(-Math.cos(phi),Math.sin(phi)));
   p.connection.teleport(center.x,center.y,center.z,yaw,4);if(h.wave(p,7)!=1)throw new IllegalStateException("normal W7 practice rejected");started=true;System.out.println("E2_TAKE real client scope=W7 normal training actualJoin=1");return;}
  var es=w.getEntitiesOfClass(RiftMobs.Echo.class,new AABB(center,center).inflate(36),Entity::isAlive);if(es.isEmpty())return;
  age++;var e=es.getFirst();
  // This case is a recorded QA maneuver only. We move the defender along a checked curve at 0.39 blocks/tick;
  // the server applies ordinary swept collision for each small step, then reconciles the real client position.
  // Never teleport the Echo. No camera, debug commands or directed motion ship in the mod.
  if(consumables&&age==185)e.setHealth(12);
  // Directed consumables demonstration only: find a real, visible position with floor within the
  // signed room instead of driving the camera backwards into a wall. Never move or stall the Echo.
  if(consumables&&age>=185&&age<470&&age%5==0&&(p.distanceTo(e)<6.65||p.distanceTo(e)>8.9||!p.hasLineOfSight(e))){
   Vec3 best=null;double score=Double.POSITIVE_INFINITY;for(int k=0;k<16;k++){
    double ang=k*Math.PI/8;var ray=e.position().add(7.7*Math.cos(ang),0,7.7*Math.sin(ang));
    var floor=w.clip(new net.minecraft.world.level.ClipContext(ray.add(0,1.05,0),ray.add(0,-1.15,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
    if(floor.getType()!=HitResult.Type.BLOCK||floor.getDirection()!=net.minecraft.core.Direction.UP)continue;
    var dest=new Vec3(ray.x,floor.getLocation().y+.004,ray.z);if(Math.abs(dest.x-center.x)>21||Math.abs(dest.z-center.z)>21||!w.noCollision(p,p.getBoundingBox().move(dest.subtract(p.position()))))continue;
    boolean clear=w.clip(new net.minecraft.world.level.ClipContext(dest.add(0,1.55,0),e.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    if(!clear)continue;double cost=dest.distanceToSqr(p.position())*.27+dest.distanceToSqr(center)*.73;
    if(cost<score){score=cost;best=dest;}
   }if(best!=null)p.connection.teleport(best.x,best.y,best.z,p.getYRot(),p.getXRot());
  }
  if(consumables&&age==360&&e.getHealth()>14)e.setHealth(14); // documented recording-only food setup

  if(consumables&&age%8==0&&e.isUsingItem())System.out.printf("E4_FILM_USE age=%d anim=%s item=%s remaining=%d health=%.1f%n",age,e.getUseItem().getUseAnimation(),net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getUseItem().getItem()),e.getUseItemRemainingTicks(),e.getHealth());
  if(!consumables&&Files.isRegularFile(Path.of("REAR-FEINT"))&&kick==0&&age>=235&&e.distanceTo(p)<2.6&&angle(p,e)<45&&p.onGround()&&!e.isSwinging()){
   Vec3 dv=e.position().subtract(p.position()).multiply(1,0,1).normalize();crossFrom=p.position();crossTo=e.position().add(dv.scale(1.95)).add(dv.z*.24,0,-dv.x*.24);kick=age;
   System.out.println("E4_FILM_LAB defender-course=directed-physical-crossing max-step=0.39");}
  if(kick>0&&age-kick<16){
   var delta=crossTo.subtract(p.position()).multiply(1,0,1);if(delta.length()>.02){
    var step=delta.normalize().scale(Math.min(.39,delta.length()));p.move(MoverType.SELF,step);p.connection.teleport(p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot());}
  }
  if(kick>0&&age-kick<55){float err=angle(p,e);if(err>85)backFrames++;if(age-kick>13&&err<20)late++;
   if(age-kick>=39&&!printed){System.out.printf("E4_FILM_FEINT rearTicks=%d alignedAfter=%d realContacts=%d invalidRay=%b delta=%.2f%n",backFrames,late,sideHits,bad,p.position().distanceTo(crossFrom));printed=true;}}
  if(age==1||age%35==0)System.out.printf("E2_TAKE tick=%d id=%s hp=%.1f playerHP=%.1f invisible=%b active=%b%n",age,e.getUUID(),e.getHealth(),p.getHealth(),e.isInvisible(),h.waveSevenReady(p));
 }catch(Throwable e){e.printStackTrace();s.halt(false);}}
}
