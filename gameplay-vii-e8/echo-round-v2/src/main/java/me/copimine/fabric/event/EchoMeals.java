package me.copimine.fabric.event;
import net.minecraft.core.Holder;import net.minecraft.core.component.DataComponents;import net.minecraft.server.level.*;import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.*;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.PotionContents;import net.minecraft.world.item.component.Consumable;import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import me.copimine.fabric.RiftMobs;
/** Uses a copied item in the real entity hand. Never exposes player/inventory or ShopPowers mutation. */
final class EchoMeals {
 private int busy=-1,duration;private long start;private float seenHP;private ItemStack held=ItemStack.EMPTY;
 interface Checkpoint{boolean save();}
 private static boolean good(Holder<MobEffect> fx){return fx.equals(MobEffects.INSTANT_HEALTH)||fx.equals(MobEffects.REGENERATION)||fx.equals(MobEffects.STRENGTH)||fx.equals(MobEffects.SPEED)||fx.equals(MobEffects.RESISTANCE)||fx.equals(MobEffects.FIRE_RESISTANCE)||fx.equals(MobEffects.ABSORPTION);}
 private static boolean safeEffects(Consumable c){for(var v:c.onConsumeEffects())if(!(v instanceof ApplyStatusEffectsConsumeEffect a)||a.effects().stream().anyMatch(x->!good(x.getEffect())))return false;return true;}
 static int score(ItemStack st,RiftMobs.Echo e,double distance,boolean visible){
  if(st.isEmpty())return -1;Consumable co=st.get(DataComponents.CONSUMABLE);
  boolean splash=st.is(Items.SPLASH_POTION);if(!splash&&(co==null||co.consumeTicks()<5||co.consumeTicks()>96||!safeEffects(co)))return -1;
  float fraction=e.getHealth()/e.getMaxHealth();boolean safe=distance>=4.5||!visible;
  if(st.is(Items.POTION)||splash){
   PotionContents contents=st.get(DataComponents.POTION_CONTENTS);if(contents==null||!contents.hasEffects())return -1;int priority=-1;
   for(var fx:contents.getAllEffects()){if(!good(fx.getEffect()))return -1;
    var what=fx.getEffect();boolean heal=what.equals(MobEffects.INSTANT_HEALTH)||what.equals(MobEffects.REGENERATION);
    var old=e.getEffect(what);if(old!=null&&old.getAmplifier()>=fx.getAmplifier()&&old.getDuration()>35)continue;
    if(heal&&fraction<.74&&(safe||fraction<.37||splash))priority=Math.max(priority,115+(int)((1-fraction)*30));
    if(!heal&&safe&&(!what.equals(MobEffects.FIRE_RESISTANCE)||e.isOnFire()))priority=Math.max(priority,what.equals(MobEffects.STRENGTH)?88:65);
   }return priority<0?priority:priority+(splash&&distance<4.2?14:0);
  }
  var food=st.get(DataComponents.FOOD);if(food==null||st.getUseAnimation()!=ItemUseAnimation.EAT||!safe||fraction>=.82)return -1;
  // Don't invoke arbitrary items' custom use callbacks. Only food that vanilla consumes as ordinary food.
  var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem());if(!id.getNamespace().equals("minecraft")||st.is(Items.CHORUS_FRUIT)||st.is(Items.SUSPICIOUS_STEW)||st.is(Items.OMINOUS_BOTTLE))return -1;
  return 36+Math.min(16,food.nutrition())+(st.is(Items.GOLDEN_APPLE)||st.is(Items.ENCHANTED_GOLDEN_APPLE)?38:0);
 }
 static final class ScopedBottle extends net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion {
  final RiftMobs.Echo echo;final PotionContents content;final long generation;
  ScopedBottle(ServerLevel w,RiftMobs.Echo e,ItemStack copy){super(w,e,copy.copyWithCount(1));echo=e;generation=e.generation();content=copy.get(DataComponents.POTION_CONTENTS);}
  @Override public boolean shouldBeSaved(){return false;} // A restart cannot release a pending bottle as an ordinary area effect.
  @Override protected boolean canHitEntity(net.minecraft.world.entity.Entity other){return false;} // hits the actual ground, not other duels
  @Override public boolean broadcastToPlayer(ServerPlayer who){return echo!=null&&echo.duel!=null&&EchoNative.scope(echo.duel.owner(),who.getUUID(),echo)&&super.broadcastToPlayer(who);}
  @Override protected void onHit(net.minecraft.world.phys.HitResult hit){
   if(level() instanceof ServerLevel w){
    if(content!=null&&echo!=null&&echo.isAlive()&&echo.level()==w&&echo.generation()==generation&&EchoNative.alive(RiftService.get(),echo)){
     double d=echo.position().distanceTo(hit.getLocation());if(d<4){double strength=1-d/4;
      for(var effect:content.getAllEffects()){if(!good(effect.getEffect()))continue;
       if(effect.getEffect().value().isInstantaneous())effect.getEffect().value().applyInstantaneousEffect(w,this,echo,echo,effect.getAmplifier(),strength);
       else {int len=(int)Math.round(effect.getDuration()*strength);if(len>20)echo.addEffect(new MobEffectInstance(effect.getEffect(),len,effect.getAmplifier()),echo);}}
     }
     var player=w.getServer().getPlayerList().getPlayer(echo.duel.owner());
     if(player!=null)w.sendParticles(player,new net.minecraft.core.particles.DustParticleOptions(content.getColor(),.75f),false,false,getX(),getY()+.1,getZ(),8,.27,.15,.27,.025);
    }
    discard();
   }}
  @Override public void tick(){if(tickCount>14||echo==null||!echo.isAlive()||echo.generation()!=generation){discard();return;}super.tick();}
 }
 private static void offhand(RiftMobs.Echo e,ShadowOutfit g,EchoPouch p,int slot){if(slot==36){var st=g.supplySlot(36);e.setItemInHand(InteractionHand.OFF_HAND,st.copyWithCount(Math.max(0,st.getCount()-p.spent[36])));}}
 void abandon(RiftMobs.Echo e){if(busy>=0){e.stopUsingItem();e.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);}busy=-1;held=ItemStack.EMPTY;}
 boolean wantsSpace(RiftMobs.Echo e,ShadowOutfit gear,EchoPouch purse,long now,double delayedRange){
  if(busy>=0||now<purse.nextUse||delayedRange>=4.7||e.getHealth()>=e.getMaxHealth()*.66f)return false;
  for(int i=0;i<EchoPouch.WIDTH;i++){var st=gear.supplySlot(i);if(!st.isEmpty()&&purse.spent[i]<st.getCount()&&score(st,e,6,true)>=36&&!st.is(Items.SPLASH_POTION))return true;}
  return false;
 }
 boolean tick(RiftMobs.Echo e,ShadowOutfit gear,EchoPouch purse,long now,double range,boolean visible,Checkpoint save){
  if(purse.restHearts>0&&now>=purse.restAt&&range>=3.65&&!e.isOnFire()&&e.getHealth()<e.getMaxHealth()){
   e.heal(1);purse.restHearts--;purse.restAt=now+20; // modest, interruptible post-meal recovery, not an instant heal
  }
  if(busy>=0){
   if(e.getHealth()+1.75f<seenHP&&now-start<duration-2){purse.release(busy);offhand(e,gear,purse,busy);purse.nextUse=now+26;purse.restHearts=0;abandon(e);save.save();return true;}
   seenHP=e.getHealth();
   if(now-start>=duration||!e.isUsingItem()){
    // The full native use already expired OR one tick remains. In the latter case finish the copy exactly once.
    if(e.isUsingItem()){var working=e.getUseItem();e.stopUsingItem();working.finishUsingItem(e.level(),e);}
    else if(now-start<duration-2){purse.release(busy);offhand(e,gear,purse,busy);purse.nextUse=now+20;abandon(e);save.save();return true;}
    var food=held.get(DataComponents.FOOD);if(food!=null){purse.restHearts=Math.min(6,Math.max(1,food.nutrition()/2));purse.restAt=now+20;}
    purse.nextUse=now+(food!=null?95:52);abandon(e);save.save();return true;
   }
   e.setSprinting(false);e.getNavigation().stop();e.getMoveControl().strafe(range<4.2?-.55f:0,0);return true;
  }
  if(now<purse.nextUse||!e.onGround()||e.isPassenger()||e.isUsingItem())return false;
  int pick=-1,high=-1;for(int i=0;i<EchoPouch.WIDTH;i++){var x=gear.supplySlot(i);if(x.isEmpty()||purse.spent[i]>=x.getCount())continue;
   int n=score(x,e,range,visible);if(n>high){pick=i;high=n;}}
  if(pick<0)return false;var item=gear.supplySlot(pick);if(!purse.reserve(pick,item.getCount()))return false;
  // Reserve first: no free infinite healing after a reconnect, crash, or item switch. No live owner inventory changes.
  if(!save.save()){purse.release(pick);return true;}offhand(e,gear,purse,pick);
  if(item.is(Items.SPLASH_POTION)&&e.level() instanceof ServerLevel w){
   var b=new ScopedBottle(w,e,item);b.setPos(e.getX(),e.getY()+.97,e.getZ());b.setDeltaMovement(0,-.54,0);b.addTag("copimine.echo.supply");
   e.setItemInHand(InteractionHand.MAIN_HAND,item.copyWithCount(1));e.swing(InteractionHand.MAIN_HAND,item.getAttackAnimation(),true);
   if(w.addFreshEntity(b)){purse.nextUse=now+50;}else{purse.release(pick);offhand(e,gear,purse,pick);purse.nextUse=now+15;}save.save();return true;
  }
  busy=pick;held=item.copyWithCount(1);start=now;seenHP=e.getHealth();
  duration=held.get(DataComponents.CONSUMABLE).consumeTicks();e.stopUsingItem();e.setSprinting(false);e.getNavigation().stop();// Do not permit a copied component to emit a glass bottle, bowl or a custom use remainder to the world.
  // The actual source stack remains unchanged; only the held, short-lived working copy has this component stripped.
  var working=held.copy();working.remove(DataComponents.USE_REMAINDER);e.setItemInHand(InteractionHand.MAIN_HAND,working);
  e.startUsingItem(InteractionHand.MAIN_HAND);return true;
 }
}
