package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.artifacts.Artifacts;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.EchoRound;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.item.enchantment.Enchantments;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.entity.projectile.arrow.Arrow;import net.minecraft.world.effect.MobEffects;import net.minecraft.world.InteractionHand;import net.minecraft.world.phys.*;
public final class EchoTacticsWitness implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Peer p;final EchoFieldWitness loc=new EchoFieldWitness();boolean done;int tick,state,checks,begin,ranged,axe,guard;double before;Vec3 oldPlayer;boolean shifted;ItemStack relic;Set<UUID> arrows=new HashSet<>();
 void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 void end(MinecraftServer s){done=true;s.halt(false);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->turn(p));ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);p=join(s,loc.w,"E2Tactical",loc.at.add(-8,0,-8));p.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);p.player().setHealth(40);
    relic=new ItemStack(Artifacts.ITEMS.values().stream().filter(i->i.ability()==Artifacts.Ability.DUTY).findFirst().orElseThrow());relic.enchant(loc.w.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS),4);
    p.player().setItemSlot(EquipmentSlot.MAINHAND,relic.copy());p.player().setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));p.player().getInventory().add(new ItemStack(Items.BOW));p.player().getInventory().add(new ItemStack(Items.ARROW,7));p.player().getInventory().add(new ItemStack(Items.IRON_AXE));
    ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(p.player(),7)==1,"start");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 90");return;}
  tick++;drain(p);ok(tick<1500,"timeout state="+state+" actorRange="+before);var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null)return;
  var current=loc.w.getEntity(v.actor());if(!(current instanceof RiftMobs.Echo e))return;var who=p.player();if(who.getHealth()<24&&who.isAlive())who.setHealth(40);before=e.distanceTo(who);
  if(v.state()==EchoRound.State.INTRO){if(v.introLeft()==12)loc.face(p,e,7.2);return;}
  if(state==0){if(tick%8==0)loc.face(p,e,7.2);if(e.getMainHandItem().is(Items.BOW))ranged++;
   for(var ar:loc.w.getEntitiesOfClass(Arrow.class,new AABB(loc.at,loc.at).inflate(55),Entity::isAlive))if(ar.entityTags().contains("copimine.echo")&&ar.getOwner()==e&&ar.pickup==net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED){arrows.add(ar.getUUID());state=1;begin=tick;}
  }else if(state==1){if(tick%2==0)loc.face(p,e,2.1);if(who.hasEffect(MobEffects.WEAKNESS)&&who.hasEffect(MobEffects.SLOWNESS)){
   ok(ItemStack.matches(e.getMainHandItem(),relic)&&e.getMainHandItem()!=who.getMainHandItem(),"native combat relic or enchant signature");System.out.println("E2_TACTIC enchanted-duty weak+slow via legal Echo hit");state=2;begin=tick;}}
  else if(state==2){if(tick%2==0)loc.face(p,e,2.1);who.startUsingItem(InteractionHand.OFF_HAND);if(e.getMainHandItem().is(Items.IRON_AXE)){axe++;state=3;begin=tick;who.stopUsingItem();}}
  else if(state==3){int t=(tick-begin)%26;who.setSprinting(t<16);
    // Scripted 1.65 block advance in 15 ticks, then swerve out of contact. The Echo still sees the past stance.
    double dist=t<16?4.05-t*.105:4.7;loc.face(p,e,dist);if(e.isUsingItem()&&e.getUseItem().is(Items.SHIELD))guard++;
    if(guard>0&&ranged>0&&axe>0&&!arrows.isEmpty()){
     int actualAmmo=0;for(int i=0;i<36;i++){var it=who.getInventory().getItem(i);if(it.is(Items.ARROW))actualAmmo+=it.getCount();}ok(actualAmmo==7,"phantom arrow drawn from owner");
     System.out.printf("E2_TACTICS_PASS realBow=%d actual-arrows=%d enchanted-combat-relic=true axe-vs-shield=%d shield-raised=%d owner-ammo=%d checks=%d%n",ranged,arrows.size(),axe,guard,actualAmmo,checks);end(s);}
  }
 }catch(Throwable bad){System.err.println("E2_TACTICS_FAIL stage="+state+" t="+tick+" "+bad);bad.printStackTrace();end(s);}}
}
