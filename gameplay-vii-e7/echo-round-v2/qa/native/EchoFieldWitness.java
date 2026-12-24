package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.RiftService;
import java.util.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;import net.minecraft.core.component.DataComponents;import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;import net.minecraft.world.level.gamerules.GameRules;import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;import net.minecraft.world.entity.projectile.arrow.Arrow;import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
public final class EchoFieldWitness implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Peer a,b,guest;ServerLevel w;Vec3 at;boolean done,group,ownKill,blockedAssist,blockedIntro,sawOutfit;
 int activeTicks; int partyKits; final Set<UUID> arrows=new HashSet<>(); int beforeDeath,checks,gameTicks;
 void ck(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test"))throw new IllegalStateException("loopback witness only");ServerTickEvents.START_SERVER_TICK.register(s->{turn(a);turn(b);turn(guest);});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void finish(MinecraftServer s){done=true;if(a!=null)leave(a);if(b!=null&&!b.player().hasDisconnected())leave(b);if(guest!=null)leave(guest);s.halt(false);}
 void setup(MinecraftServer s)throws Exception{
  w=s.overworld();at=ArenaR7.install(w);
  s.getGameRules().set(GameRules.SPAWN_MONSTERS,false,s);
  a=join(s,w,"E2OwnerA",at.add(-7,0,-5));b=join(s,w,"E2OwnerB",at.add(7,0,5));
  a.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);a.player().setHealth(40);b.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);b.player().setHealth(20);
  var hat=new ItemStack(Items.DIAMOND_HELMET);hat.set(DataComponents.CUSTOM_NAME,Component.literal("E2 phantom only"));hat.enchant(w.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION),3);
  a.player().setItemSlot(EquipmentSlot.HEAD,hat);a.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));a.player().getInventory().add(new ItemStack(Items.ARROW,16));a.player().getInventory().add(new ItemStack(Items.NETHERITE_SWORD));
  b.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.NETHERITE_AXE));
  ck(h.setArenaAt(s,at.x,at.y,at.z,56)==1&&h.wave(a.player(),7)==1,"W7 practice did not start");
  guest=join(s,w,"E2Observer",at.add(0,0,-13));ck(h.state().roster.size()==2&&!h.state().roster.contains(guest.id()),"frozen roster");
  s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 80");
 }
 List<RiftMobs.Echo> echoes(){return w.getEntitiesOfClass(RiftMobs.Echo.class,new AABB(at,at).inflate(43),Entity::isAlive);}
 RiftMobs.Echo own(List<RiftMobs.Echo> q,Peer p){return q.stream().filter(e->e.duel!=null&&e.duel.owner().equals(p.id())).findFirst().orElse(null);}
 boolean face(Peer p,RiftMobs.Echo e,double d){
  Vec3 out=e.position().subtract(at).multiply(1,0,1).normalize();if(out.lengthSqr()<.5)out=new Vec3(0,0,1);double base=Math.atan2(out.z,out.x);
  for(int n=0;n<16;n++){int k=n%2==0?n/2:-(n+1)/2;double angle=base+k*Math.PI/8;
   Vec3 v=e.position().add(d*Math.cos(angle),0,d*Math.sin(angle));
   if(Math.abs(v.x-at.x)>26||Math.abs(v.z-at.z)>26)continue;
   double y=FogFixtureTerrain.top(w,new Vec3(v.x,at.y,v.z));if(!Double.isFinite(y))continue;v=new Vec3(v.x,y,v.z);
   if(!FogFixtureTerrain.free(w,v))continue;
   var sight=w.clip(new net.minecraft.world.level.ClipContext(v.add(0,1.52,0),e.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p.player()));
   if(sight.getType()!=HitResult.Type.MISS)continue;
   place(p,v);p.player().lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,e.getEyePosition());return true;
  }return false;
 }
 void tick(MinecraftServer s){if(done)return;try{
  if(w==null){if(s.getTickCount()<12)return;setup(s);return;}gameTicks++;drain(a);if(!b.player().hasDisconnected())drain(b);drain(guest);
  ck(gameTicks<1450,"timeout "+h.statusLine()+" active="+activeTicks+" arrows="+arrows.size()+" own="+ownKill+" group="+group+" B="+b.player().getHealth());
  if(h.wave()!=7){ck(ownKill&&blockedAssist&&blockedIntro&&sawOutfit&&group&&!arrows.isEmpty(),"left without evidence "+h.statusLine()+" own="+ownKill+" blockedAssist="+blockedAssist+" intro="+blockedIntro+" armor="+sawOutfit+" group="+group+" arrows="+arrows.size());
    ck(w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(at,at).inflate(43),e->e.getItem().has(DataComponents.CUSTOM_NAME)&&e.getItem().getHoverName().getString().contains("phantom")).isEmpty(),"phantom gear dropped");
    System.out.printf("COPIMINE_E2_PASS ticks=%d active=%d checks=%d arrows=%d native kills=2 phase=%s guestExcluded=true%n",gameTicks,activeTicks,checks,arrows.size(),h.phase());finish(s);return;}
  List<RiftMobs.Echo> q=echoes();if(q.isEmpty())return;activeTicks++;
  ck(h.waveSevenTrialIndex()==1,"dormant trial launched");ck(w.getEntitiesOfClass(RiftMobs.Warden.class,new AABB(at,at).inflate(43),Entity::isAlive).isEmpty()
     &&w.getEntitiesOfClass(RiftMobs.Archmage.class,new AABB(at,at).inflate(43),Entity::isAlive).isEmpty()&&w.getEntitiesOfClass(RiftMobs.Marksman.class,new AABB(at,at).inflate(43),Entity::isAlive).isEmpty(),"template spawned");
  var ea=own(q,a);var eb=own(q,b);if(ea!=null&&!sawOutfit){var cp=ea.getItemBySlot(EquipmentSlot.HEAD);ck(ItemStack.matches(cp,a.player().getItemBySlot(EquipmentSlot.HEAD))&&cp!=a.player().getItemBySlot(EquipmentSlot.HEAD),"enchant/name/not-alias");sawOutfit=true;}
  if(ea!=null){ck(!ea.broadcastToPlayer(guest.player()),"nonparticipant saw personal actor");if(activeTicks<135&&activeTicks%11==0){
    var hp=ea.getHealth();face(a,ea,1.9);playerAttack(a,ea);ck(ea.getHealth()==hp,"owner could hit introduction");blockedIntro=true;
   }else if(activeTicks==135||activeTicks==164)face(a,ea,7.2);
  }
  for(var ar:w.getEntitiesOfClass(Arrow.class,new AABB(at,at).inflate(43),Entity::isAlive))if(ar.entityTags().contains("copimine.echo")){ck(ar.pickup==AbstractArrow.Pickup.DISALLOWED,"phantom arrow pickup");arrows.add(ar.getUUID());}
  // The B peer stands in real melee range after the introduction, allowing a real loss, not an administrative victory.
  if(eb!=null&&b.player().isAlive()&&activeTicks>=143){if(beforeDeath==0){beforeDeath=activeTicks;b.player().setHealth(2);}face(b,eb,2);}
  if(eb!=null&&!b.player().isAlive()&&!ownKill&&!blockedAssist){face(a,eb,1.8);float hp=eb.getHealth();playerAttack(a,eb);ck(eb.getHealth()==hp&&!eb.broadcastToPlayer(a.player()),"premature assist");blockedAssist=true;}
  // Use real vanilla attack packets, a drawn weapon and normal cooldowns rather than modifying actor health.
  if(ea!=null&&activeTicks>=252&&blockedAssist&&activeTicks%24==0){if(!a.player().getMainHandItem().is(Items.NETHERITE_SWORD))a.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.NETHERITE_SWORD));face(a,ea,1.8);float before=ea.getHealth();playerAttack(a,ea);System.out.println("E2 contact owner before="+before+" after="+ea.getHealth()+" ready="+h.waveSevenReady(a.player())+" at="+a.player().position()+" echo="+ea.position()+" member="+h.participant(a.player())+" range="+ea.distanceTo(a.player()));if(!ea.isAlive())ownKill=true;}
  if(eb!=null&&ownKill&&activeTicks%24==0){ck(eb.broadcastToPlayer(a.player()),"group actor not visible to cleared participant");group=true;face(a,eb,1.9);playerAttack(a,eb);}
  if(a.player().getHealth()<12){ck(a.player().isAlive(),"fixture owner A died");a.player().setHealth(a.player().getMaxHealth());}
 }catch(Throwable failure){System.err.println("COPIMINE_E2_FAIL "+h.statusLine()+" tick="+gameTicks+" intro="+blockedIntro+" assist="+blockedAssist+" own="+ownKill+" group="+group+" arrows="+arrows.size());failure.printStackTrace();finish(s);}}
}
