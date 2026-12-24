package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.waves.cycle.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

/** Fresh R1 attempts only. Does not expose a force-win command, touch the End, call a payment API,
 * drop an ItemStack, synthesize a boss death, spawn the dormant minibosses or mutate arena blocks. */
public final class EchoNative {
 private EchoNative(){}
 private static final Map<RiftService,Stage> active=new WeakHashMap<>(); // native server thread
 private static final class Actor {
  final me.copimine.fabric.artifacts.EchoCombatKit relics;final EchoMeals meals=new EchoMeals();final EchoPouch purse; long utilityUntil;float lastPhysicalHp;final RiftMobs.Echo mob;final UUID owner;final ShadowOutfit gear;final EchoFootwork ai;
  final ArrayDeque<Vec3> history=new ArrayDeque<>();final ArrayDeque<Boolean> coverReads=new ArrayDeque<>();Vec3 lastFeet,lastObserved,seenVelocity=Vec3.ZERO;UUID lastTarget;Vec3 drawn;long guardUntil,shieldCD,nextJump,airUntil,nextStrike,nextPath,movingTo,counterUntil,comboUntil,retreatUntil,retreatCD;
  int landed,combo,aimTicks;float forward,side,bodyYaw,bodyPitch,sentYaw=Float.NaN,sentPitch;long sentAt;boolean trackingBody;boolean priorSwing;final ArrayDeque<Boolean> swings=new ArrayDeque<>();
  Actor(RiftMobs.Echo mob,UUID owner,ShadowOutfit gear,long seed,EchoPouch purse){this.purse=purse;this.relics=new me.copimine.fabric.artifacts.EchoCombatKit(purse.cooldowns);this.mob=mob;this.owner=owner;this.gear=gear;ai=new EchoFootwork(seed);lastPhysicalHp=mob.getHealth();}
 }
 private static final class Stage {
  final EchoEnvelope env;final WaveSevenScenes scenes; final Map<UUID,Actor> actors=new HashMap<>();
  final Map<UUID,Long> blocked=new HashMap<>(),seen=new HashMap<>(),regroup=new HashMap<>();long tick=Long.MIN_VALUE,savedAt=Long.MIN_VALUE;
  Stage(EchoEnvelope env,WaveSevenScenes scenes){this.env=env;this.scenes=scenes;}
 }
 private static final DustParticleOptions INK=new DustParticleOptions(0x563674,.75f);
 private static Stage get(RiftService h){Stage stage=active.get(h);return stage!=null&&h.state()!=null&&stage.env==EchoEnvelope.get(h.state().waveSeven)?stage:null;}
 public static boolean mine(RiftService h){return h!=null&&h.state()!=null&&EchoEnvelope.owns(h.state().waveSeven);}
 private static boolean safetyHooks;
 private static void attachPartyScope(){
  if(safetyHooks)return;safetyHooks=true;
  net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,source,base,amount,blocked)->{
   if(blocked||amount<=0||!(dest instanceof RiftMobs.Echo e))return;var h=RiftService.get();if(!mine(h)||h.wave()!=7)return;var a=actor(get(h),e);if(a!=null){a.relics.defended(e,e.level().getGameTime());}
  });
  net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.register((dest,source,raw)->{
   if(!(dest instanceof RiftMobs.Echo e))return true;var h=RiftService.get();if(!mine(h)||h.wave()!=7)return true;var a=actor(get(h),e);
   if(a!=null&&a.relics.legalTotem(e,source,e.level().getGameTime())){h.waveSevenCheckpoint();return false;}return true;
  });
  net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old,respawned,alive)->{
   if(alive||old==respawned||!old.getUUID().equals(respawned.getUUID()))return;
   var h=RiftService.get();if(!mine(h))return;var stage=get(h);if(stage==null)return;
   var slot=stage.env.round.view(respawned.getUUID());if(slot!=null&&slot.state()==EchoRound.State.LOST)stage.regroup.put(slot.owner(),h.bossTick()+200);
  });
  // Only participating players in the live E2 encounter: outsiders/other worlds/ordinary PvP are unchanged.
  net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((dest,source,amount)->{
   if(source.getEntity() instanceof RiftMobs.Echo from&&from.entityTags().stream().anyMatch(x->x.startsWith("copimine.e2.owner."))){
    var h=RiftService.get();return dest instanceof ServerPlayer intended&&mine(h)&&victim(h,from,intended);
   }
   if(!(dest instanceof ServerPlayer player)||!(source.getEntity() instanceof ServerPlayer other)||other==player)return true;
   var host=RiftService.get();if(!mine(host)||host.wave()!=7||!host.waveSevenReady(player)||!host.waveSevenReady(other))return true;
   var env=EchoEnvelope.get(host.state().waveSeven);return env==null||!env.round.owners().contains(player.getUUID())||!env.round.owners().contains(other.getUUID());
  });
 }
 private static Actor actor(Stage s,Mob e){
  if(s==null||!(e instanceof RiftMobs.Echo echo)||echo.duel==null)return null;
  Actor a=s.actors.get(echo.duel.owner());return a!=null&&a.mob==e&&a.mob.generation()==s.env.round.generation()?a:null;
 }
 public static boolean alive(RiftService h,Mob e){var s=get(h);var a=actor(s,e);return a!=null&&e.level()==h.bossWorld()&&e.isAlive()&&e.entityTags().contains("copimine.gen."+s.env.round.generation());}
 public static boolean canReceivePlayerHit(RiftService h,Mob e,ServerPlayer p){
   var s=get(h);var a=actor(s,e);return a!=null&&p!=null&&e.level()==h.bossWorld()&&h.waveSevenReady(p)
       &&s.env.round.mayFight(h.bossGeneration(),a.owner,e.getUUID(),p.getUUID());
 }
 /** Host's original incoming (player -> Echo) branch retains the party's rescue rights.
  * Outgoing damage/arrow/aftermath always requires the original owner, even during rescue. */
 public static boolean incoming(WaveSevenEncounter original,Mob e,ServerPlayer p){
   var h=RiftService.get();return mine(h)?canReceivePlayerHit(h,e,p):original.victim(e,p);
 }
 public static boolean victim(RiftService h,Mob e,ServerPlayer p){
   Actor a=actor(get(h),e);return a!=null&&p!=null&&a.owner.equals(p.getUUID())&&canReceivePlayerHit(h,e,p);
 }
 // Authoritative ten-second scene clock uses the existing synced ECHO-only armour int.
 // No entity IDs change, no extra packets to other players, no global visual clock.
 public static int markerLimit(RiftMobs.Actor e,int requested){return e instanceof RiftMobs.Echo&&e.role()==7&&requested>=32&&requested<32+EchoRound.INTRO?requested:7;}
 /** Wrapped only around the two specific owner equality checks of RiftMobs.Echo. */
 public static boolean scope(UUID owner,Object who,RiftMobs.Echo e){
  RiftService h=RiftService.get();if(!mine(h))return owner.equals(who);var s=get(h);var a=actor(s,e);
  return a!=null&&e.level()==h.bossWorld()&&a.owner.equals(owner)&&who instanceof UUID u&&s.env.round.spectatorCanSee(h.bossGeneration(),owner,u);
 }
 public static int remaining(RiftService h){
   var q=EchoEnvelope.get(h.state().waveSeven).round;int n=0;for(UUID u:q.owners())switch(q.view(u).state()){
      case INTRO,DUEL,LOST->n++;default->{} }return n;
 }
 public static Mob armed(RiftService h,UUID owner){var s=get(h);var a=s==null?null:s.actors.get(owner);return a==null?null:a.mob;}
 public static boolean cleared(RiftService h,UUID owner){var v=EchoEnvelope.get(h.state().waveSeven).round.view(owner);
   return v!=null&&(v.state()==EchoRound.State.WON||v.state()==EchoRound.State.RESCUED);}
 public static int requestReturn(RiftService h,ServerPlayer p){
   var q=EchoEnvelope.get(h.state().waveSeven).round;
   if(p==null||!q.owners().contains(p.getUUID()))return 0;
   if(h.waveSevenReady(p))return 1;return EchoRally.place(h,q,p)?1:0;
 }
 /** Send no fabricated success when the native host is cancelling, restoring or on an unrelated map. */
 public static boolean tick(RiftService h,WaveSevenScenes scenes,ServerLevel w){
  var state=h.state();if(state==null||!h.waveSevenRunning()||state.wave!=7||h.bossWorld()!=w)return false;
  attachPartyScope();boolean fresh=state.waveSeven==null;
  if(fresh){
   if(state.progress!=0||state.target!=4){h.waveSevenFailure("Нет подтверждённого начала VII. Нужна сохранённая попытка.");return true;}
   try{state.waveSeven=EchoEnvelope.fresh(state.generation,state.roster);}catch(IllegalArgumentException ex){h.waveSevenFailure("Некорректный состав VII волны.");return true;}
   if(!h.waveSevenCheckpoint())return true;
  }
  var env=EchoEnvelope.get(state.waveSeven);if(env==null)return false; // original four-stage attempt
  var q=env.round;if(!q.owners().equals(state.roster)||q.generation()!=h.bossGeneration()){h.waveSevenFailure("Изменился состав или поколение VII.");return true;}
  Stage s=get(h);if(s==null){clear(h);s=new Stage(env,scenes);active.put(h,s);scenes.open(w,q.generation(),1);h.waveSevenPublish();}
  long tick=h.bossTick();if(s.tick==tick)return true;s.tick=tick;
  for(var it=s.regroup.entrySet().iterator();it.hasNext();){var pending=it.next();if(pending.getValue()<tick||q.phase()==EchoRound.Phase.LOST||EchoRally.place(h,q,h.bossPlayer(pending.getKey())))it.remove();}
  if(q.phase()==EchoRound.Phase.WON){state.waveSeven.stage=4;state.progress=4;if(h.waveSevenCheckpoint())h.waveSevenComplete(w);return true;}
  if(q.phase()==EchoRound.Phase.LOST){if(h.waveSevenCheckpoint())h.waveSevenPartyLost();return true;}
  boolean changed=false;
  for(UUID id:q.owners()){
   var v=q.view(id);var a=s.actors.get(id);var p=h.bossPlayer(id);
   if(v.state()==EchoRound.State.WON||v.state()==EchoRound.State.RESCUED){if(a!=null)retire(s,id);continue;}
   if(state.partyDown.containsKey(id)&&q.participantDefeated(q.generation(),id)){changed=true;stop(a);v=q.view(id);}
   if(v.state()==EchoRound.State.LOST&&q.phase()!=EchoRound.Phase.AID){stop(a);continue;}
   boolean present=p!=null&&h.waveSevenReady(p);if(present)s.seen.put(id,tick);
   if(q.phase()==EchoRound.Phase.PERSONAL&&!present || a==null&&!present){
      stop(a);long since=env.absent.computeIfAbsent(id,k->System.currentTimeMillis());
      if(System.currentTimeMillis()-since>=120000){h.waveSevenFailure("Участник VII не вернулся: попытка сохранена без выдуманной победы.");return true;}
      continue;
   }
   if(env.absent.remove(id)!=null)changed=true;
   if(a==null){try{a=spawn(h,w,s,p,id);}catch(RuntimeException bad){h.waveSevenFailure("Снаряжение или сохранение Эха не совместимо. "+bad.getClass().getSimpleName());return true;}
     if(a==null){if(tick-s.blocked.computeIfAbsent(id,k->tick)>=180){h.waveSevenFailure("Нет свободного места для личного Эха.");return true;}continue;}
     s.blocked.remove(id);if(!h.waveSevenCheckpoint())return true;changed=true;
   }
   if(!a.mob.isAlive()||a.mob.isRemoved()){h.waveSevenFailure("Эхо исчезло без засчитанного сервером удара.");return true;}
   calibrateMax(a.mob,a.gear);float hp=a.mob.getHealth();if(v.state()!=EchoRound.State.INTRO)a.relics.worn(a.mob,w,w.getGameTime());a.lastPhysicalHp=hp;Float old=env.hp.put(id,hp);if(old==null||Float.compare(old,hp)!=0)changed=true;
   if(v.state()==EchoRound.State.INTRO){
     if(present){intro(h,w,p,a,q.view(id).introLeft());q.presentTick(q.generation(),id,a.mob.getUUID());changed=true;}continue;
   }
   ServerPlayer opponent=p; // Never select a helper on distance when the owner dies.
   if(opponent==null||!victim(h,a.mob,opponent)){stop(a);continue;}
   if(a.mob.armour()!=EchoTempo.PERSONAL_RENDER)a.mob.armour(EchoTempo.PERSONAL_RENDER);fight(h,w,s,a,opponent,tick);
  }
  if(changed&&(s.savedAt==Long.MIN_VALUE||tick-s.savedAt>=20)){s.savedAt=tick;if(!h.waveSevenCheckpoint())return true;}
  scenes.pulse(h.waveSevenTargets());return true;
 }
 // R1 associates duel ownership and native projectile acceptance with Arrow, not AbstractArrow.
 // Retain that exact authorization (including no pickups) when using the spectral variant.
 private static final class OwnerArrow extends Arrow{
  private final RiftMobs.Echo caster;private final boolean spectral;
  OwnerArrow(ServerLevel w,RiftMobs.Echo e,ItemStack ammo,ItemStack weapon){super(w,e,ammo,weapon);caster=e;spectral=ammo.is(Items.SPECTRAL_ARROW);}
  @Override public boolean shouldBeSaved(){return false;} // A reloaded projectile must not become an unscoped vanilla arrow.
  @Override protected boolean canHitEntity(Entity t){return t instanceof ServerPlayer p&&mine(RiftService.get())&&victim(RiftService.get(),caster,p)&&super.canHitEntity(t);}
  @Override protected void doPostHurtEffects(LivingEntity target){
   if(!(target instanceof ServerPlayer p)||!mine(RiftService.get())||!victim(RiftService.get(),caster,p))return;
   super.doPostHurtEffects(target);if(spectral)p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING,200),caster);
  }
 }
 private static Actor spawn(RiftService h,ServerLevel world,Stage s,ServerPlayer p,UUID id){
  if(p==null)return null;var q=s.env.round;var prev=q.view(id);UUID oldId=prev.actor();
  // On a restart no replacement may coexist with a pre-existing actor. Never discard unknown objects.
  var old=oldId==null?null:world.getEntity(oldId);
  if(oldId!=null)for(var other:world.getServer().getAllLevels())if(other!=world&&other.getEntity(oldId)!=null)throw new IllegalStateException("Prior actor present outside its bound world");
  if(old!=null&&(!(old instanceof RiftMobs.Echo)||!old.isAlive()||!old.entityTags().contains("copimine.e2.owner."+id)
     ||!old.entityTags().contains("copimine.gen."+q.generation())))throw new IllegalStateException("Old actor ownership mismatch");
  byte[] packed=s.env.kits.get(id);ShadowOutfit gear;
  if(packed==null){gear=ShadowOutfit.capture(p);packed=gear.pack(world.registryAccess());}else gear=ShadowOutfit.unpack(world.registryAccess(),packed);
  int offset=Math.floorMod(id.hashCode(),8);RiftMobs.Echo e=(RiftMobs.Echo)old;
  for(int ring=0;ring<3&&e==null;ring++)for(int k=0;k<8&&e==null;k++){double angle=(k+offset)*Math.PI/4,d=3.6+1.25*ring;
   e=h.waveSevenSpawnAt(world,RiftMobs.ECHO,p.getX()+Math.cos(angle)*d,p.getY(),p.getZ()+Math.sin(angle)*d);}
  if(e==null)return null;
  boolean committed=false;
  try{
   e.bind(q.generation(),7,0);e.addTag("copimine.e2.owner."+id);String profile=s.env.nativeProfiles.getOrDefault(id,"");e.duel=new EchoDuel(p,e,profile);e.owner(p.getId());e.armour(prev.state()==EchoRound.State.INTRO?32+EchoRound.INTRO-prev.introLeft():EchoTempo.PERSONAL_RENDER);gear.dress(e);e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(EchoTempo.maxHp(gear.maxHP));calibrateMax(e,gear);

   e.setCustomNameVisible(false);e.setHealth(Math.max(.01f,Math.min(e.getMaxHealth(),s.env.hp.getOrDefault(id,e.getMaxHealth()))));
   if(old!=e&&!(oldId==null?q.bind(q.generation(),id,e.getUUID()):q.rebind(q.generation(),id,oldId,e.getUUID())))throw new IllegalStateException("Duplicate echo");
   s.env.kits.put(id,packed);s.env.nativeProfiles.put(id,e.duel.snapshot());s.env.hp.put(id,e.getHealth());
   Actor a=new Actor(e,id,gear,q.generation()^id.getLeastSignificantBits(),s.env.pouches.computeIfAbsent(id,k->new EchoPouch()));
   s.actors.put(id,a);committed=true;return a;
  }finally{if(!committed&&old!=e)e.discard();}
 }
 // The original owner already included equipped attribute components. Vanilla can apply newly
 // copied equipment on the following simulation tick: resolve its actual linear modifiers once,
 // so a +8 health chestplate does not become an extra +8 for the Echo on top of five hearts.
 private static void calibrateMax(RiftMobs.Echo e,ShadowOutfit gear){
  double goal=EchoTempo.maxHp(gear.maxHP);var attr=e.getAttribute(Attributes.MAX_HEALTH);
  double actual=attr.getValue(),base=attr.getBaseValue();if(Math.abs(actual-goal)<.01)return;
  double probe=base>2?base-1:base+1;attr.setBaseValue(probe);
  double slope=(attr.getValue()-actual)/(probe-base);
  double desired=Math.abs(slope)>.0001?base+(goal-actual)/slope:base+(goal-actual);
  attr.setBaseValue(Math.clamp(desired,1,1024));
  if(e.getHealth()>attr.getValue())e.setHealth((float)attr.getValue());
 }
 private static void intro(RiftService h,ServerLevel w,ServerPlayer p,Actor a,int left){
   var e=a.mob;e.getNavigation().stop();e.getMoveControl().strafe(0,0);
   int age=Math.clamp(EchoRound.INTRO-left,0,EchoRound.INTRO-1);
   // Track the real surface and the owning spectator: not a separately spawned display, so no
   // leftover displays, duplicate bodies or visible graphics in somebody else's personal duel.
   e.armour(32+age);e.setInvisible(false);e.setShiftKeyDown(false);e.setPose(Pose.STANDING);
   Vec3 eye=e.getEyePosition();double blend=Math.clamp((age-99)/43.,0.,1.);blend=blend*blend*(3-2*blend);
   Vec3 target=p.getEyePosition(),aim=target.add(0,-.62*(1-blend),0);
   float yaw=(float)Math.toDegrees(Math.atan2(-(aim.x-eye.x),aim.z-eye.z));
   // Vanilla Mth.approachDegrees reaches Math.clamp(+0,-0) on exact angles in Java 25.
   float delta=net.minecraft.util.Mth.wrapDegrees(yaw-e.getYRot());
   e.setYRot(age==0?yaw:e.getYRot()+Math.clamp(delta,-8f,8f));e.setYHeadRot(e.getYRot());e.setYBodyRot(e.getYRot());
   e.setXRot((float)-Math.toDegrees(Math.atan2(aim.y-eye.y,Math.max(.0001,Math.hypot(aim.x-eye.x,aim.z-eye.z)))));
   if(age==2)h.waveSevenSound(e,p,SoundEvents.ZOMBIE_AMBIENT,.42,.88);
   if(age==26||age==64||age==105)h.waveSevenSound(e,p,SoundEvents.SLIME_SQUISH_SMALL,.28,.66);
   if(age==187)h.waveSevenSound(e,p,SoundEvents.AMETHYST_BLOCK_CHIME,.28,.64);
   // 199 is still the last immune tick. During the next server tick the AI can acquire its owner.

 }
 private static void stop(Actor a){if(a==null)return;a.meals.abandon(a.mob);a.mob.getNavigation().stop();a.mob.getMoveControl().strafe(0,0);a.mob.stopUsingItem();a.ai.reset();a.history.clear();a.coverReads.clear();a.lastFeet=null;a.lastTarget=null;a.drawn=null;a.lastObserved=null;a.seenVelocity=Vec3.ZERO;a.airUntil=0;a.movingTo=0;a.comboUntil=0;a.retreatUntil=0;a.swings.clear();a.priorSwing=false;a.trackingBody=false;a.aimTicks=0;a.sentYaw=Float.NaN;}
 private static boolean clearStep(ServerLevel w,RiftMobs.Echo e,Vec3 dir,float f,float side){
  var box=e.getBoundingBox().move((dir.x*f+dir.z*side)*.58,0,(dir.z*f-dir.x*side)*.58);
  return w.noCollision(e,box)&&(!e.onGround()||!w.noCollision(e,box.move(0,-.55,0)));
 }
 private static void lateral(ServerLevel w,Actor a,Vec3 dir,float forward,float side){
  var e=a.mob;
  if(clearStep(w,e,dir,forward,side))e.getMoveControl().strafe(forward,side);
  else if(side!=0&&clearStep(w,e,dir,forward*.55f,-side*.75f))e.getMoveControl().strafe(forward*.55f,-side*.75f);
  else if(forward!=0&&clearStep(w,e,dir,forward*.5f,0))e.getMoveControl().strafe(forward*.5f,0);
  else e.getMoveControl().strafe(0,0);
 }
 private static void moveFor(ServerLevel w,Actor a,Vec3 dir,float f,float s,long now,int duration){
  a.forward=f;a.side=s;a.movingTo=now+duration;a.mob.getNavigation().stop();a.mob.setSprinting(false);lateral(w,a,dir,f,s);
 }
 private static boolean falling(RiftMobs.Echo e){return EchoTempo.critical(e.onGround(),e.fallDistance,e.getDeltaMovement().y,e.onClimbable(),e.isInWater()||e.isInLava(),e.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)||e.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION)||e.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING),e.isPassenger(),e.isSprinting());}
 // Use a single smoothly advanced orientation for line-of-sight, weapon, body and tracking.
 // Do not infer the hit from the delayed target vector alone: a target can run around the Echo.
 private static void look(ServerLevel w,Actor a,Vec3 observed,long tick){
  var e=a.mob;Vec3 v=observed.add(0,-.23,0).subtract(e.getEyePosition());
  if(!a.trackingBody){a.bodyYaw=e.getYRot();a.bodyPitch=e.getXRot();a.trackingBody=true;}
  float wantYaw=(float)Math.toDegrees(Math.atan2(-v.x,v.z)),wantPitch=(float)-Math.toDegrees(Math.atan2(v.y,Math.max(.0001,v.horizontalDistance())));
  a.bodyYaw+=Math.clamp(net.minecraft.util.Mth.wrapDegrees(wantYaw-a.bodyYaw),-19f,19f);a.bodyPitch+=Math.clamp(net.minecraft.util.Mth.wrapDegrees(wantPitch-a.bodyPitch),-12f,12f);
  e.setYRot(a.bodyYaw);e.setXRot(a.bodyPitch);e.setYHeadRot(a.bodyYaw);e.setYBodyRot(a.bodyYaw);
  // A fast turn visibly completes for at least 2 ticks before a new contact is possible.
  if(Math.abs(net.minecraft.util.Mth.wrapDegrees(wantYaw-a.bodyYaw))<=11&&Math.abs(wantPitch-a.bodyPitch)<=12)a.aimTicks=Math.min(3,a.aimTicks+1);else a.aimTicks=0;
  if(Float.isNaN(a.sentYaw)||tick-a.sentAt>=2&&(Math.abs(net.minecraft.util.Mth.wrapDegrees(a.bodyYaw-a.sentYaw))>3||Math.abs(a.bodyPitch-a.sentPitch)>3))sendLook(w,a,tick);
 }
 private static void sendLook(ServerLevel w,Actor a,long tick){
  var e=a.mob;byte yaw=net.minecraft.util.Mth.packDegrees(a.bodyYaw),pitch=net.minecraft.util.Mth.packDegrees(a.bodyPitch);
  w.getChunkSource().sendToTrackingPlayers(e,new net.minecraft.network.protocol.game.ClientboundMoveEntityPacket.Rot(e.getId(),yaw,pitch,e.onGround()));
  w.getChunkSource().sendToTrackingPlayers(e,new net.minecraft.network.protocol.game.ClientboundRotateHeadPacket(e,yaw));
  a.sentYaw=a.bodyYaw;a.sentPitch=a.bodyPitch;a.sentAt=tick;
 }
 private static boolean contact(Actor a,ServerPlayer target){var e=a.mob;if(a.aimTicks<2)return false;
  Vec3 eye=e.getEyePosition(),axis=Vec3.directionFromRotation(a.bodyPitch,a.bodyYaw);
  var hitbox=target.getBoundingBox().inflate(.075);
  return hitbox.contains(eye)||hitbox.clip(eye,eye.add(axis.scale(3.1))).isPresent();
 }
 private static boolean strike(RiftService h,ServerLevel w,Actor a,ServerPlayer p,Vec3 observed,long tick,boolean axe,boolean spring){
  var e=a.mob;var blade=a.gear.fastBlade();var held=axe?a.gear.axe():tick<a.comboUntil&&!blade.isEmpty()?blade:a.relics.pick(e,p,a.gear.bar,a.gear.melee(),w.getGameTime());equip(e,held);e.stopUsingItem();a.guardUntil=0;a.movingTo=0;
  if(tick<a.nextStrike)return false;
  boolean crit=spring&&falling(e);if(spring&&!crit)return false;
  Vec3 delta=p.position().subtract(e.position()),to=delta.multiply(1,0,1).normalize(),read=observed.subtract(e.getEyePosition()).multiply(1,0,1);
  if((read.lengthSqr()>.008&&read.normalize().dot(to)<.78)||!e.hasLineOfSight(p)||e.distanceTo(p)>3.1||Math.abs(delta.y)>1.65||!contact(a,p)){a.ai.recover(tick,2);return false;}
  var mods=held.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
  int cooldown=EchoTempo.recovery(mods.compute(Attributes.ATTACK_SPEED,4.0,EquipmentSlot.MAINHAND));a.nextStrike=tick+cooldown;a.ai.recover(tick,cooldown);
  sendLook(w,a,tick);e.swingAndResetAttackStrength(InteractionHand.MAIN_HAND,held.getAttackAnimation(),true);
  var src=w.damageSources().mobAttack(e);float base=(float)Math.max(1,mods.compute(Attributes.ATTACK_DAMAGE,1.0,EquipmentSlot.MAINHAND));
  base=a.relics.potionDamage(e,base);
  float modified=net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(w,held,p,src,base);
  // Like player attacks, the 1.5x bonus applies to the physical base, not enchantment damage.
  float amount=modified+(crit?base*.5f:0);boolean rushing=e.isSprinting()&&!crit;
  float shove=net.minecraft.world.item.enchantment.EnchantmentHelper.modifyKnockback(w,held,p,src,axe?.36f:rushing?.43f:.23f);
  var guarding=p.isBlocking()?p.getUseItem():ItemStack.EMPTY;
  boolean ok=h.waveSevenHit(e,p,amount,shove,e.position());
  if(axe&&!guarding.isEmpty()&&p.isBlocking()){var block=guarding.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);var tool=held.get(net.minecraft.core.component.DataComponents.WEAPON);
   var facing=e.position().subtract(p.position()).normalize();if(block!=null&&tool!=null&&tool.disableBlockingForSeconds()>0&&p.getLookAngle().dot(facing)>.05)
    {block.disable(w,p,tool.disableBlockingForSeconds(),guarding);a.comboUntil=tick+Math.max(28,cooldown+13);}}
  if(ok){
   a.landed++;a.combo++;// Do not dispatch arbitrary area-producing enchantment callbacks into other duels.
   // Native attribute/enchantment damage + knockback were resolved above; Fire Aspect is owner-only.
   int fire=held.getEnchantments().getLevel(w.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT));
   if(fire>0&&victim(h,e,p))p.igniteForSeconds(Math.clamp(fire,1,16)*4f);a.relics.strike(e,p,w.getGameTime());
   if(crit){w.sendParticles(p,net.minecraft.core.particles.ParticleTypes.CRIT,false,false,p.getX(),p.getY()+.95,p.getZ(),9,.25,.25,.25,.10);h.waveSevenSound(e,p,SoundEvents.PLAYER_ATTACK_CRIT,.64,1.02);}
   if(!crit&&a.combo%3==2&&a.airUntil==0)moveFor(w,a,to,-.50f,a.ai.style().side()>=0?-.47f:.47f,tick,4);
  }return ok;
 }
 private static void equip(RiftMobs.Echo e,ItemStack wanted){if(!ItemStack.matches(e.getMainHandItem(),wanted))e.setItemSlot(EquipmentSlot.MAINHAND,wanted.copy());}
 private static void fight(RiftService h,ServerLevel w,Stage s,Actor a,ServerPlayer p,long tick){
  var e=a.mob;e.setInvisible(e.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY));
  if(!p.getUUID().equals(a.lastTarget)){stop(a);a.lastTarget=p.getUUID();}
  Vec3 delta=p.position().subtract(e.position()),dir=delta.multiply(1,0,1).normalize();
  double range=delta.horizontalDistance();
  // ServerPlayer velocity need not equal movement for packet-driven clients: measure actual displacement.
  Vec3 motion=a.lastFeet==null?Vec3.ZERO:p.position().subtract(a.lastFeet);a.lastFeet=p.position();if(motion.lengthSqr()>2.25)motion=Vec3.ZERO;
  a.history.addLast(p.getEyePosition());while(a.history.size()>a.ai.delay()+1)a.history.removeFirst();
  var observed=a.history.peekFirst();if(a.lastObserved!=null){var v=observed.subtract(a.lastObserved);if(v.lengthSqr()>.32)v=Vec3.ZERO;a.seenVelocity=a.seenVelocity.scale(.42).add(v.scale(.58));}a.lastObserved=observed;
  a.swings.addLast(p.isSwinging());while(a.swings.size()>a.ai.delay()+1)a.swings.removeFirst();boolean saw=a.swings.size()>a.ai.delay()&&a.swings.getFirst();
  if(saw&&!a.priorSwing)a.counterUntil=tick+8;a.priorSwing=saw;
  if(a.movingTo>tick)lateral(w,a,dir,a.forward,a.side);
  look(w,a,observed,tick);long game=w.getGameTime();
  if(a.airUntil==0&&a.drawn==null&&a.meals.tick(e,a.gear,a.purse,game,range,e.hasLineOfSight(p),h::waveSevenCheckpoint)){a.movingTo=0;if(e.isUsingItem()&&range<4.2)lateral(w,a,dir,-.52f,a.ai.style().side()>=0?-.22f:.22f);return;}
  if(game<a.utilityUntil)return;
  if(a.airUntil==0&&a.drawn==null&&!e.isUsingItem()&&a.relics.abilityChoice(e,p,a.gear.bar,range,game)){a.utilityUntil=game+8;a.movingTo=0;h.waveSevenCheckpoint();return;}
  if(tick>=a.guardUntil&&e.isUsingItem()&&a.drawn==null)e.stopUsingItem();
  var ranged=a.gear.ranged();int drawTicks=ranged.getItem() instanceof CrossbowItem?Math.max(5,CrossbowItem.getChargeDuration(ranged,e)):20;
  var kit=new EchoFootwork.Kit(!ranged.isEmpty(),!a.gear.shield().isEmpty(),!a.gear.axe().isEmpty(),s.env.used.getOrDefault(a.owner,0)<a.gear.arrows,drawTicks);
  boolean sprint=p.isSprinting()&&motion.dot(dir)<-.04;boolean preparing=p.isSwinging()||p.isUsingItem()&&p.getUseItem().getItem() instanceof ProjectileWeaponItem;
  boolean coverRead=p.isBlocking()||p.isUsingItem()&&p.getUseItem().getItem() instanceof ProjectileWeaponItem;
  a.coverReads.addLast(coverRead);while(a.coverReads.size()>a.ai.delay()+1)a.coverReads.removeFirst();
  if(s.env.round.phase()==EchoRound.Phase.PERSONAL&&a.coverReads.size()>a.ai.delay())EchoCoverBridge.tick(e,p,a.coverReads.getFirst());
  var d=a.ai.tick(new EchoFootwork.Seen(tick,range,delta.y,e.hasLineOfSight(p),sprint,p.isBlocking(),preparing,(float)(motion.x*dir.z-motion.z*dir.x)),kit);
  if(a.drawn!=null&&(!e.hasLineOfSight(p)||range>19)){a.drawn=null;e.stopUsingItem();}
  // Create a reachable drinking/eating window rather than immediately eating in melee.
  // Choice uses own health and delayed target location; the physical collision check can veto.
  double readRange=observed.subtract(e.getEyePosition()).horizontalDistance();
  if(a.airUntil==0&&a.drawn==null&&!e.isUsingItem()){
   if(tick<a.retreatUntil){return;}
   if(tick>=a.retreatCD&&a.meals.wantsSpace(e,a.gear,a.purse,game,readRange)&&range<4.7){
    a.retreatUntil=tick+7;a.retreatCD=tick+31;a.ai.recover(tick,8);moveFor(w,a,dir,-.79f,d.left()?.44f:-.44f,tick,7);return;
   }
  }
  if(a.airUntil>0){
   if(tick>a.airUntil||e.onGround()&&tick>=a.airUntil-7){a.airUntil=0;a.ai.recover(tick,2);}
   else{if(falling(e)&&strike(h,w,a,p,observed,tick,false,true))a.airUntil=0;return;}
  }
  switch(d.move()){
   case HOLD->{} // Preserve the committed animation/movement until next decision.
   case CLOSE->{if(tick<a.movingTo)break;e.setSprinting(range>3.25&&!e.isUsingItem());if(tick>=a.nextPath||e.getNavigation().isDone()){
      double bias=range>4.5?Math.clamp(a.seenVelocity.dot(dir)*1.7,-.46,.46):0;double angle=range>3.1&&range<6?(d.left()?.42:-.42):0;
      e.getNavigation().moveTo(observed.x+dir.x*bias+dir.z*angle,observed.y-p.getEyeHeight(),observed.z+dir.z*bias-dir.x*angle,e.isSprinting()?1.13:1.01);a.nextPath=tick+5;}}
   case BACKSTEP,SIDE_LEFT,SIDE_RIGHT->{float f=d.move()==EchoFootwork.Move.BACKSTEP?-.78f:range>2.85?.64f:range>2.42?.33f:range<1.6?-.43f:-.10f;
      float side=d.move()==EchoFootwork.Move.SIDE_LEFT?.78f:d.move()==EchoFootwork.Move.SIDE_RIGHT?-.78f:0;moveFor(w,a,dir,f,side,tick,4);}
   case GUARD->{if(tick<a.shieldCD)break;e.getNavigation().stop();e.setSprinting(false);a.movingTo=0;if(kit.shield()){if(!e.getOffhandItem().is(Items.SHIELD))e.setItemSlot(EquipmentSlot.OFFHAND,a.gear.shield().copy());e.startUsingItem(InteractionHand.OFF_HAND);a.guardUntil=tick+9;a.shieldCD=tick+14;moveFor(w,a,dir,-.24f,d.left()?.21f:-.21f,tick,5);}}
   case DRAW->{e.setSprinting(false);a.movingTo=0;e.getNavigation().stop();e.getMoveControl().strafe(0,0);equip(e,a.gear.ranged());a.drawn=observed;e.startUsingItem(InteractionHand.MAIN_HAND);}
   case CANCEL_DRAW->{a.drawn=null;e.stopUsingItem();moveFor(w,a,dir,-.42f,d.left()?.55f:-.55f,tick,4);}
   case RELEASE->{e.stopUsingItem();if(a.drawn==null)break;Vec3 drift=a.seenVelocity.multiply(1, .32, 1).scale(EchoTempo.leadTicks(range));if(drift.lengthSqr()>1.)drift=drift.normalize();
    // Read observed target at release after real bow draw; limited prediction, never access client intent.
    Vec3 at=observed.add(drift);a.drawn=null;
    int spent=s.env.used.getOrDefault(a.owner,0);var ammo=a.gear.arrowTemplate(spent);if(ammo.isEmpty())break;
    Arrow arrow=new OwnerArrow(w,e,ammo,e.getMainHandItem().copy());arrow.pickup=AbstractArrow.Pickup.DISALLOWED;arrow.setPos(e.getEyePosition());
    var aim=at.subtract(arrow.position());double flight=Math.min(13,aim.length()/1.78);arrow.setDeltaMovement(aim.add(0,.026*flight*flight,0).normalize().scale(1.78));
    arrow.addTag("copimine.event");arrow.addTag("copimine.gen."+h.bossGeneration());arrow.addTag("copimine.echo");
    if(h.waveSevenSpawnArrow(w,e,arrow,WaveSevenCastFrame.ECHO_DRAW,p)){
     boolean infinity=e.getMainHandItem().getItem() instanceof BowItem&&ammo.is(Items.ARROW)&&e.getMainHandItem().getEnchantments().getLevel(w.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.INFINITY))>0;
     if(!infinity)s.env.used.put(a.owner,spent+1);h.waveSevenSound(e,p,SoundEvents.SKELETON_SHOOT,.58,1.08);
    }
   }
   case BREAK_GUARD,SWING->{boolean axe=d.move()==EchoFootwork.Move.BREAK_GUARD;
     if(tick<a.nextStrike)break;e.getNavigation().stop();
     // A visible commitment, not a random crit flag: takeoff, apex, descent and ordinary reach.
     boolean chance=(a.landed%3==2||a.counterUntil>=tick||a.landed==0&&a.ai.style().rush()>.22f)&&Math.abs(a.ai.style().side())<.78f;
     if(!axe&&chance&&tick>=a.nextJump&&range<2.75&&e.onGround()&&!e.onClimbable()&&!e.isInWater()&&!e.isInLava()&&!e.isPassenger()
         &&w.noCollision(e,e.getBoundingBox().move(0,1.4,0))&&Math.abs(delta.y)<.65){
       equip(e,a.gear.melee());e.stopUsingItem();e.setSprinting(false);a.movingTo=0;e.getMoveControl().strafe(0,0);e.jumpFromGround();
       a.airUntil=tick+17;a.nextJump=tick+33;
     }else strike(h,w,a,p,observed,tick,axe,false);
   }
  }
 }
 public static void participantDeath(RiftService h,ServerPlayer p){
   var s=get(h);if(s==null||p==null||p.isAlive()||h.bossPlayer(p.getUUID())!=p||p.level()!=h.bossWorld())return;
   var last=s.seen.get(p.getUUID());if(last==null||h.bossTick()-last>2)return;
   if(s.env.round.participantDefeated(h.bossGeneration(),p.getUUID())){stop(s.actors.get(p.getUUID()));h.waveSevenCheckpoint();}
 }
 public static void death(RiftService h,LivingEntity entity,DamageSource cause){
  if(!(entity instanceof Mob mob))return;var s=get(h);var a=actor(s,mob);if(a==null)return;
  if(!(cause.getEntity() instanceof ServerPlayer p)||!canReceivePlayerHit(h,mob,p)||!s.env.round.acceptedKill(h.bossGeneration(),a.owner,mob.getUUID(),p.getUUID())){
    h.waveSevenFailure("Нет подтверждённого удара участника по Эху.");return;}
  s.scenes.retire(mob);s.actors.remove(a.owner);s.env.hp.remove(a.owner); // The user's actual equipment is never an award.
  if(s.env.round.phase()==EchoRound.Phase.WON){h.state().waveSeven.stage=4;h.state().progress=4;}
  h.waveSevenCheckpoint();
 }
 private static void retire(Stage s,UUID id){var a=s.actors.remove(id);if(a!=null){s.scenes.retire(a.mob);a.mob.discard();}}
 public static void beforeStop(RiftService h){var s=get(h);if(s==null)return;
     for(var a:s.actors.values())if(a.mob.isAlive())s.env.hp.put(a.owner,a.mob.getHealth());h.waveSevenCheckpoint();}
 public static void clear(RiftService h){Stage s=active.remove(h);if(s!=null){for(UUID id:List.copyOf(s.actors.keySet()))retire(s,id);s.scenes.clear();}}
}
