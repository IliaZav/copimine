package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.effect.MobEffects;import net.minecraft.world.InteractionHand;import net.minecraft.world.phys.*;
public final class EchoSuppliesWitness implements DedicatedServerModInitializer {
 final RiftService h=RiftService.get();final EchoFieldWitness loc=new EchoFieldWitness();Peer p;boolean done,arranged,hit,interrupted,healed,buffed,ate;
 int t,checks,healFrames,buffFrames,mealFrames,afterMeal;float low,hpDuringMeal;ItemStack potion,buff,steak;final ItemStack[] originals=new ItemStack[36];
 void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}void end(MinecraftServer s){done=true;s.halt(false);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->turn(p));ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);s.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MONSTERS,false,s);p=join(s,loc.w,"E4Supplies",loc.at.add(-8,0,-8));
   var who=p.player();who.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);who.setHealth(40);who.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
   potion=PotionContents.createItemStack(Items.POTION,Potions.STRONG_HEALING);buff=PotionContents.createItemStack(Items.POTION,Potions.STRENGTH);steak=new ItemStack(Items.COOKED_BEEF,1);
   who.getInventory().setItem(1,potion.copy());who.getInventory().setItem(2,buff.copy());who.getInventory().setItem(3,steak.copy());for(int i=0;i<36;i++)originals[i]=who.getInventory().getItem(i).copy();
   ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(who,7)==1,"start");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 85");return;}
  t++;drain(p);ok(t<950,"timeout healFrames="+healFrames+" buffFrames="+buffFrames+" food="+mealFrames+" interrupt="+interrupted+" healed="+healed+" buff="+buffed+" ate="+ate+" low="+low);
  var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null||!(loc.w.getEntity(v.actor()) instanceof RiftMobs.Echo e))return;var who=p.player();
  if(v.state()==EchoRound.State.INTRO){if(v.introLeft()==10){loc.face(p,e,7.4);e.setHealth(15);arranged=true;low=15;}return;}
  ok(arranged,"intro not observed");if(t%2==0)loc.face(p,e,7.4);
  var using=e.isUsingItem()?e.getUseItem():ItemStack.EMPTY;
  if(using.is(Items.POTION))ok(!using.has(net.minecraft.core.component.DataComponents.USE_REMAINDER),"working bottle retained return component");
  if(using.is(Items.POTION)&&java.util.Objects.equals(using.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS),potion.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS))){healFrames++;
    if(healFrames==7&&!hit){float before=e.getHealth();e.hurtServer(loc.w,loc.w.damageSources().playerAttack(who),3.7f);low=e.getHealth();ok(low<before-1.75,"interruption did not do real damage");hit=true;}}
  if(hit&&!interrupted&&!e.isUsingItem()&&e.getHealth()<=low+.02f){interrupted=true;System.out.println("E4_MEAL interrupt_real_hit no_heal=true");}
  if(interrupted&&!healed&&e.getHealth()>=low+7.95f){ok(e.getHealth()<low+8.05f,"double-applied instant health");healed=true;System.out.println("E4_MEAL instant-heal=8.0");}
  if(using.is(Items.POTION)&&java.util.Objects.equals(using.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS),buff.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS)))buffFrames++;
  if(e.hasEffect(MobEffects.STRENGTH)&&!buffed){ok(healed,"buff before available emergency potion");buffed=true;}
  if(using.is(Items.COOKED_BEEF)){ok(buffed,"food before strength");if(mealFrames==0)hpDuringMeal=e.getHealth();mealFrames++;}
  else if(mealFrames>=29&&buffed&&!ate){ate=true;afterMeal=t;ok(Math.abs(hpDuringMeal-e.getHealth())<.05,"ordinary meal instantly healed");}
  for(int i=0;i<36;i++)ok(ItemStack.matches(originals[i],who.getInventory().getItem(i)),"owner charged slot "+i);
  var items=loc.w.getEntitiesOfClass(ItemEntity.class,new AABB(loc.at,loc.at).inflate(60),Entity::isAlive);
  ok(items.isEmpty(),"unexpected live item at t="+t+" (registry only): "+items.stream().map(x->net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(x.getItem().getItem())).toList());
  if(ate&&t-afterMeal>81){ok(hit&&interrupted&&healed&&buffed&&healFrames>=35&&buffFrames>=29,"no real use frames");
   ok(e.getHealth()>=hpDuringMeal+3.99f&&e.getHealth()<=hpDuringMeal+4.01f,"food recovery not capped and paced: "+e.getHealth()+"/"+hpDuringMeal);
   System.out.printf("E4_SUPPLIES_PASS healingDrinkFrames=%d strengthDrinkFrames=%d eatingFrames=%d interrupted=true realPotionHP=8.0 postMealHP=%.1f ownerSlotsUnchanged=36 drops=0 checks=%d%n",healFrames,buffFrames,mealFrames,e.getHealth()-hpDuringMeal,checks);end(s);}
 }catch(Throwable bad){System.err.println("E4_SUPPLIES_FAIL "+bad);bad.printStackTrace();end(s);}}
}
