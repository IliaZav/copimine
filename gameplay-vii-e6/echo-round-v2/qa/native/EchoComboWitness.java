package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.entity.projectile.arrow.Arrow;import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.InteractionHand;import net.minecraft.world.phys.*;import net.minecraft.world.level.gamerules.GameRules;
public final class EchoComboWitness implements DedicatedServerModInitializer {
 final boolean splash=System.getProperty("copimine.e4.case","").equals("splash");final RiftService h=RiftService.get();final EchoFieldWitness loc=new EchoFieldWitness();Peer p,b;boolean done,swordHit;int t,checks,stage,begin,guardAt,axeAt,swordAt,arrowAt,shots;double minB=100;float splashHP;
 void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}void end(MinecraftServer s){done=true;s.halt(false);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->{turn(p);turn(b);});
  ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,src,raw,actual,blocked)->{if(p!=null&&dest==p.player()&&src.getEntity() instanceof RiftMobs.Echo e&&!blocked&&actual>0&&e.getMainHandItem().is(Items.IRON_SWORD)&&stage==2)swordHit=true;});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);s.getGameRules().set(GameRules.NATURAL_HEALTH_REGENERATION,false,s);p=join(s,loc.w,"E4Combo",loc.at.add(-8,0,-8));var who=p.player();who.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);who.setHealth(40);who.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
   if(splash){who.getInventory().setItem(1,PotionContents.createItemStack(Items.SPLASH_POTION,Potions.STRONG_HEALING));b=join(s,loc.w,"E4Bystander",loc.at.add(-7,0,-8));b.player().setHealth(6);}
   else{who.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));who.getInventory().add(new ItemStack(Items.IRON_AXE));who.getInventory().add(new ItemStack(Items.BOW));who.getInventory().add(new ItemStack(Items.ARROW,7));}
   ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(who,7)==1,"start");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 85");return;}
  t++;drain(p);if(b!=null)drain(b);ok(t<850,"timeout kind="+(splash?"splash":"combo")+" stage="+stage+" shots="+shots+" seenNearby="+minB+" guard="+guardAt+" axe="+axeAt);
  var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null||!(loc.w.getEntity(v.actor()) instanceof RiftMobs.Echo e))return;var who=p.player();
  if(v.state()==EchoRound.State.INTRO){if(v.introLeft()==10){loc.face(p,e,splash?5.8:4.7);if(splash){e.setHealth(14);place(b,e.position().add(1.05,0,0));}}return;}
  if(splash){
   if(t%2==0){loc.face(p,e,5.6);place(b,e.position().add(1.05,0,0));}
   var bs=loc.w.getEntitiesOfClass(ThrownSplashPotion.class,new AABB(loc.at,loc.at).inflate(55),Entity::isAlive);
   for(var bottle:bs)if(bottle.entityTags().contains("copimine.echo.supply")){shots++;minB=Math.min(minB,b.player().distanceTo(bottle));ok(!bottle.shouldBeSaved(),"splash survives restart");}
   ok(who.getInventory().getItem(1).is(Items.SPLASH_POTION)&&who.getInventory().getItem(1).getCount()==1,"owner spent splash");
   ok(b.player().getHealth()==6,"bystander healed");if(e.getHealth()>14.5){splashHP=e.getHealth()-14;
    ok(shots>0&&minB<3&&splashHP<=8.02,"not a real nearby drop");ok(loc.w.getEntitiesOfClass(ItemEntity.class,new AABB(loc.at,loc.at).inflate(55),Entity::isAlive).isEmpty(),"splash item drop");
    System.out.printf("E4_SPLASH_PASS actualFlightSamples=%d nearbyNonParticipant=%.2f bystanderHP=6.0 unchanged=true selfGain=%.1f ownerBottle=1 drops=0 nonpersistent=true checks=%d%n",shots,minB,splashHP,checks);end(s);}return;}
  if(who.getHealth()<20&&who.isAlive())who.setHealth(40);
  if(stage==0){int k=t%26;who.setSprinting(k<16);loc.face(p,e,k<16?4.05-k*.105:4.7);if(e.isUsingItem()&&e.getUseItem().is(Items.SHIELD)){guardAt=t;stage=1;who.setSprinting(false);}}
  else if(stage==1){loc.face(p,e,2.1);if(!who.isUsingItem()&&!who.getCooldowns().isOnCooldown(who.getOffhandItem()))who.startUsingItem(InteractionHand.OFF_HAND);
   if(who.getCooldowns().isOnCooldown(who.getOffhandItem())&&e.getMainHandItem().is(Items.IRON_AXE)){axeAt=t;stage=2;who.stopUsingItem();}}
  else if(stage==2){loc.face(p,e,2.0);if(swordHit){swordAt=t;stage=3;}}
  else if(stage==3){loc.face(p,e,7.5);for(var ar:loc.w.getEntitiesOfClass(Arrow.class,new AABB(loc.at,loc.at).inflate(55),Entity::isAlive))if(ar.getOwner()==e&&ar.pickup==net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED){arrowAt=t;
   ok(guardAt<axeAt&&axeAt<swordAt&&swordAt<arrowAt,"not a single ordered exchange");System.out.printf("E4_COMBO_PASS guard=%d nativeShieldDisabledByAxe=%d actualSwordHit=%d actualScopedArrow=%d checks=%d%n",guardAt,axeAt,swordAt,arrowAt,checks);end(s);return;}}
 }catch(Throwable bad){System.err.println("E4_COMBO_FAIL "+bad);bad.printStackTrace();end(s);}}
}
