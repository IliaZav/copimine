package me.copimine.fabric.artifacts;
import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.entity.*;import net.minecraft.world.effect.*;import net.minecraft.core.Holder;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;
/** Same original combat conditions/numbers. No ShopPowers.use(), no bank, XP, inventory, mining,
 * teleport or world-mutation callback. The copy has its own cooldown clock, never the owner's. */
public final class EchoCombatKit{
 private final Map<String,Long> cooldowns;
 public EchoCombatKit(Map<String,Long> ownCooldowns){cooldowns=Objects.requireNonNull(ownCooldowns);}
 private static String key(Artifacts.ArtifactItem item){return item.ability().name().toLowerCase(Locale.ROOT);}
 public static boolean blade(ItemStack s){return s.getItem() instanceof Artifacts.ArtifactItem item&&switch(item.ability()){case DRAGON,DUTY,SCYTHE,BELT->true;default->false;};}
 private boolean ready(Artifacts.ArtifactItem item,long tick){return tick>=cooldowns.getOrDefault(key(item),0L);}
 private void commit(Artifacts.ArtifactItem item,long tick){cooldowns.put(key(item),tick+Math.max(1,(long)item.seconds*20));}
 private static void effect(LivingEntity who,Holder<MobEffect> what,int ticks,int amp,LivingEntity from){who.addEffect(new MobEffectInstance(what,ticks,amp),from);}
 public static boolean axe(ItemStack st){if(st.is(net.minecraft.tags.ItemTags.AXES))return true;
  return st.getItem() instanceof Artifacts.ArtifactItem a&&switch(a.ability()){case BELT,HAMMER,FOREST->true;default->false;};}
 public static float potionDamage(RiftMobs.Echo e,float base){var str=e.getEffect(MobEffects.STRENGTH);var weak=e.getEffect(MobEffects.WEAKNESS);
  return Math.max(0,base+(str==null?0:3*(1+str.getAmplifier()))-(weak==null?0:4*(1+weak.getAmplifier())));}
 private double rank(RiftMobs.Echo e,ServerPlayer target,ItemStack st,long now){
  if(st.isEmpty())return -100;var mods=st.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
  var a=net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;double damage=mods.compute(a,1,EquipmentSlot.MAINHAND);if(damage<=1)return -80;
  double speed=mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED,4,EquipmentSlot.MAINHAND);double rating=damage*.72+2.15*Math.clamp(speed,.5,4);
  if(st.is(net.minecraft.tags.ItemTags.SWORDS))rating+=1.8;
  if(st.getItem() instanceof Artifacts.ArtifactItem item&&ready(item,now))rating+=switch(item.ability()){
   case DUTY->target.hasEffect(MobEffects.WEAKNESS)?0:16;case DRAGON->target.isOnFire()?0:15;case SCYTHE->e.getHealth()<=e.getMaxHealth()-4?23:0;
   case BELT->target.isBlocking()||target.isSprinting()?15:4;default->0;};return rating;}
 public ItemStack pick(RiftMobs.Echo e,ServerPlayer target,ItemStack[] inventory,ItemStack preferred,long now){ItemStack win=preferred;double high=rank(e,target,preferred,now)+.25;
  for(var st:inventory){double n=rank(e,target,st,now);if(n>high){win=st;high=n;}}return win;}
 private static boolean debuffed(LivingEntity x){return x.hasEffect(MobEffects.POISON)||x.hasEffect(MobEffects.WEAKNESS)||x.hasEffect(MobEffects.SLOWNESS)||x.hasEffect(MobEffects.MINING_FATIGUE);}
 public boolean abilityChoice(RiftMobs.Echo e,ServerPlayer p,ItemStack[] bar,double range,long t){if(!EchoNative.victim(RiftService.get(),e,p))return false;
  boolean low=e.getHealth()<e.getMaxHealth()*.5f;Artifacts.ArtifactItem best=null;ItemStack copy=ItemStack.EMPTY;int high=-1;
  for(var st:bar){if(!(st.getItem() instanceof Artifacts.ArtifactItem item)||!ready(item,t))continue;int n=switch(item.ability()){
   case CLEANSE->debuffed(e)?108:-1;case BERSERK->low?104:-1;
   case TOTEM->e.getHealth()<e.getMaxHealth()*.16?92:-1;
   case CLOAK->low&&range>3.1&&!e.hasEffect(MobEffects.INVISIBILITY)?78:-1;
   case ANGEL->e.fallDistance>2.8&&!e.hasEffect(MobEffects.SLOW_FALLING)?75:-1;
   default->-1;};if(n>high){high=n;best=item;copy=st;}}
  if(best==null)return false;e.stopUsingItem();e.setSprinting(false);e.getNavigation().stop();e.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,copy.copy());
  switch(best.ability()){
   case CLEANSE->{for(var eff:List.of(MobEffects.POISON,MobEffects.WEAKNESS,MobEffects.SLOWNESS,MobEffects.MINING_FATIGUE))e.removeEffect(eff);}
   case BERSERK->{e.heal(6);effect(e,MobEffects.STRENGTH,100,1,e);effect(e,MobEffects.SPEED,80,0,e);}
   case CLOAK->{effect(e,MobEffects.INVISIBILITY,180,0,e);effect(e,MobEffects.SPEED,100,0,e);e.removeEffect(MobEffects.GLOWING);}
   case ANGEL->{effect(e,MobEffects.SLOW_FALLING,300,0,e);effect(e,MobEffects.JUMP_BOOST,300,1,e);}
   case TOTEM->{return true;}default->{return false;}}
  e.swing(net.minecraft.world.InteractionHand.MAIN_HAND,copy.getAttackAnimation(),true);commit(best,t);return true;}
 public boolean legalTotem(RiftMobs.Echo e,net.minecraft.world.damagesource.DamageSource source,long now){
  if(!(e.getMainHandItem().getItem() instanceof Artifacts.ArtifactItem it)||it.ability()!=Artifacts.Ability.TOTEM||!ready(it,now)||source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return false;
  commit(it,now);e.setHealth(2);effect(e,MobEffects.REGENERATION,120,1,e);effect(e,MobEffects.ABSORPTION,200,1,e);e.level().broadcastEntityEvent(e,(byte)35);return true;}
 public void worn(RiftMobs.Echo e,ServerLevel w,long now){if(now%40!=0||w.canSeeSky(e.blockPosition()))return;
  if(e.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof Artifacts.ArtifactItem it&&it.ability()==Artifacts.Ability.HELM)effect(e,MobEffects.NIGHT_VISION,320,0,e);}
 public void strike(RiftMobs.Echo e,ServerPlayer target,long t){if(!(e.getMainHandItem().getItem() instanceof Artifacts.ArtifactItem item)||!blade(e.getMainHandItem())||!ready(item,t)||!EchoNative.victim(RiftService.get(),e,target))return;
  switch(item.ability()){
   case DRAGON->{effect(target,MobEffects.WEAKNESS,65,0,e);target.igniteForSeconds(3);}
   case DUTY->{effect(target,MobEffects.SLOWNESS,60,1,e);effect(target,MobEffects.WEAKNESS,80,1,e);}
   case BELT->{var v=target.position().subtract(e.position()).multiply(1,0,1).normalize();target.push(v.x*.9,.4,v.z*.9);effect(target,MobEffects.SLOWNESS,50,0,e);}
   case SCYTHE->{if(e.getHealth()>=e.getMaxHealth())return;e.heal(4);}
   default->{return;}
  }commit(item,t);
 }
 public void defended(RiftMobs.Echo e,long tick){var s=e.getItemBySlot(EquipmentSlot.CHEST);
  if(!(s.getItem() instanceof Artifacts.ArtifactItem i)||!ready(i,tick))return;
  switch(i.ability()){case TANK->effect(e,MobEffects.RESISTANCE,80,1,e);case TREASURY->effect(e,MobEffects.ABSORPTION,120,1,e);default->{return;}}
  commit(i,tick);
 }
}
