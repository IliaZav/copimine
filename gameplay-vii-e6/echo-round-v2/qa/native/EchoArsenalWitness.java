package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.artifacts.*;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.effect.*;import net.minecraft.world.InteractionHand;import net.minecraft.world.phys.*;
public final class EchoArsenalWitness implements DedicatedServerModInitializer {
 final RiftService h=RiftService.get();final EchoFieldWitness loc=new EchoFieldWitness();Peer p;boolean done,arranged,armorHit,firstContact,secondContact,acted,physicalHammerOnly,relocated;int t,checks,hits,aged,totems;
 final String mode=System.getProperty("copimine.e4.case","");ItemStack selected,helmet,chest;float raw,low,healthAfterArmour;final ItemStack[] inventory=new ItemStack[36];boolean helmetActive,tankActive,treasuryActive;
 static ItemStack artifact(Artifacts.Ability a){return new ItemStack(Artifacts.ITEMS.values().stream().filter(x->x.ability()==a).findFirst().orElseThrow());}
 void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}void end(MinecraftServer s){done=true;s.halt(false);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->turn(p));
  ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,src,base,actual,blocked)->{if(p!=null&&dest==p.player()&&src.getEntity() instanceof RiftMobs.Echo e&&!blocked&&actual>0){hits++;raw=actual;}});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);p=join(s,loc.w,"E4Arsenal",loc.at.add(-8,0,-8));var who=p.player();who.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);who.setHealth(40);
   helmet=artifact(Artifacts.Ability.HELM);chest=artifact(mode.equals("armorBelt")||mode.equals("scythe")?Artifacts.Ability.TREASURY:Artifacts.Ability.TANK);
   selected=switch(mode){case "dragon"->artifact(Artifacts.Ability.DRAGON);case "duty"->artifact(Artifacts.Ability.DUTY);case "armorBelt"->artifact(Artifacts.Ability.BELT);case "scythe"->artifact(Artifacts.Ability.SCYTHE);case "hammer"->artifact(Artifacts.Ability.HAMMER);default->new ItemStack(Items.IRON_SWORD);};
   who.setItemSlot(EquipmentSlot.MAINHAND,selected.copy());who.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));who.setItemSlot(EquipmentSlot.HEAD,helmet.copy());who.setItemSlot(EquipmentSlot.CHEST,chest.copy());who.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.DIAMOND_LEGGINGS));who.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.NETHERITE_BOOTS));
   int slot=1;for(var a:switch(mode){case "berserk"->List.of(Artifacts.Ability.BERSERK);case "cleanse"->List.of(Artifacts.Ability.CLEANSE);case "cloak"->List.of(Artifacts.Ability.CLOAK);case "totem"->List.of(Artifacts.Ability.TOTEM);case "angle"->List.of(Artifacts.Ability.ANGEL);default->List.<Artifacts.Ability>of();})who.getInventory().setItem(slot++,artifact(a));
   for(int i=0;i<36;i++)inventory[i]=who.getInventory().getItem(i).copy();
   ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(who,7)==1,"start");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 85");return;}
  t++;drain(p);ok(t<850,"timeout mode="+mode+" contact="+hits+" effects="+acted+" helmet="+helmetActive+" tank="+tankActive+" treasury="+treasuryActive+" totem="+totems);
  var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null||!(loc.w.getEntity(v.actor()) instanceof RiftMobs.Echo e))return;var who=p.player();
  if(v.state()==EchoRound.State.INTRO){if(v.introLeft()==12)loc.face(p,e,7.2);return;}aged++;
  boolean spell=Set.of("berserk","cleanse","cloak","totem","angle").contains(mode);if(t%2==0)loc.face(p,e,spell?7.2:2.08);
  if(who.getHealth()<22&&who.isAlive())who.setHealth(40);
  if(!arranged){arranged=true;ok(e.getArmorValue()==who.getArmorValue()&&e.getArmorValue()>=15,"native armor not applied "+e.getArmorValue()+"/"+who.getArmorValue());
   for(var k:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))ok(ItemStack.matches(e.getItemBySlot(k),who.getItemBySlot(k))&&e.getItemBySlot(k)!=who.getItemBySlot(k),"missing worn copy "+k);
   if(mode.equals("angle")){e.snapTo(e.getX(),e.getY()+5.0,e.getZ());}
  }
  if(!armorHit&&aged==4){armorHit=true;var prev=e.getHealth();e.hurtServer(loc.w,loc.w.damageSources().playerAttack(who),8);ok(prev>e.getHealth(),"mitigated contact missing");healthAfterArmour=e.getHealth();
   if(Set.of("scythe","berserk","cloak","totem").contains(mode)){e.setHealth(mode.equals("totem")?6:15);low=e.getHealth();}
   if(mode.equals("cleanse"))e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,180,0));}
  if(e.hasEffect(MobEffects.NIGHT_VISION))helmetActive=true;if(e.hasEffect(MobEffects.RESISTANCE))tankActive=true;if(e.hasEffect(MobEffects.ABSORPTION))treasuryActive=true;
  if(armorHit){switch(mode){
   case "dragon"->acted=who.isOnFire()&&who.hasEffect(MobEffects.WEAKNESS)&&hits>0;
   case "duty"->acted=who.hasEffect(MobEffects.WEAKNESS)&&who.hasEffect(MobEffects.SLOWNESS)&&hits>0;
   case "armorBelt"->acted=who.hasEffect(MobEffects.SLOWNESS)&&hits>0;
   case "scythe"->acted=e.getHealth()>=low+3.99f&&hits>0;
   case "hammer"->acted=hits>0&&raw>3&&!who.hasEffect(MobEffects.SLOWNESS);
   case "berserk"->acted=e.hasEffect(MobEffects.STRENGTH)&&e.hasEffect(MobEffects.SPEED)&&e.getHealth()>=low+5.99f;
   case "cleanse"->acted=aged>=6&&!e.hasEffect(MobEffects.WEAKNESS);
   case "cloak"->acted=e.hasEffect(MobEffects.SPEED)&&e.hasEffect(MobEffects.INVISIBILITY);
   case "angle"->acted=e.hasEffect(MobEffects.SLOW_FALLING)&&e.hasEffect(MobEffects.JUMP_BOOST);
   case "totem"->{if(totems==0&&e.getMainHandItem().getItem() instanceof Artifacts.ArtifactItem i&&i.ability()==Artifacts.Ability.TOTEM&&aged>22){
     e.hurtServer(loc.w,loc.w.damageSources().playerAttack(who),1500);totems++;}acted=totems>0&&e.isAlive()&&e.hasEffect(MobEffects.REGENERATION)&&e.hasEffect(MobEffects.ABSORPTION);}
  }}
  for(int i=0;i<36;i++)ok(ItemStack.matches(inventory[i],who.getInventory().getItem(i)),"owner charged "+i);
  ok(loc.w.getEntitiesOfClass(ItemEntity.class,new AABB(loc.at,loc.at).inflate(60),Entity::isAlive).isEmpty(),"item dropped");
  boolean chestOK=chest.getItem() instanceof Artifacts.ArtifactItem i&&(i.ability()==Artifacts.Ability.TANK?tankActive:treasuryActive);
  if(acted&&chestOK&&helmetActive){System.out.printf("E4_ARSENAL_PASS kind=%s actualHits=%d latestDamage=%.2f wornHPAfterHit=%.2f armor=%d chestPassive=%s helmetNightVision=true copiedVanillaLegsAndBoots=true legalAbility=true ownerInventoryUnchanged=true drops=0 checks=%d%n",mode,hits,raw,healthAfterArmour,e.getArmorValue(),chestOK,checks);end(s);}
 }catch(Throwable bad){System.err.println("E4_ARSENAL_FAIL kind="+mode+" "+bad);bad.printStackTrace();end(s);}}
}
