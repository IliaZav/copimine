package me.copimine.fabric;

import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.GuardianPhaseHealth;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.network.syncher.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Every combat actor is a real registered copimine entity. Nothing here is an
 * invisible vanilla carrier: the entity owns its hitbox, health, state and AI.
 */
public final class RiftMobs {
    public static final EntityType<Tower> TOWER=type("siege_tower",Tower::new,5,11,0);
    public static final EntityType<Tower> BASTION=type("siege_bastion",Tower::new,3,3,0);
    public static final EntityType<Ram> RAM=type("rift_ram",Ram::new,(float)SiegeVisualFrame.RAM_BODY_WIDTH,2.2f,180);
    public static final EntityType<Echo> ECHO=type("personal_echo",Echo::new,.6f,1.8f,80);
    public static final EntityType<Guardian> GUARDIAN=type("rift_guardian",Guardian::new,2.6f,5f,900);
    public static final EntityType<Carrier> CARRIER=type("rift_carrier",Carrier::new,.65f,2.9f,44);
    public static final EntityType<Riftling> RIFTLING=type("riftling",Riftling::new,.8f,1.5f,30);
    public static final EntityType<Riftling> RIFT_ENDER=type("rift_ender",Riftling::new,.65f,2.6f,40);
    public static final EntityType<Riftling> RIFT_SPIDER=type("rift_spider",Riftling::new,1.2f,1.0f,34);
    public static final EntityType<Riftling> RIFT_SKELETON=type("rift_skeleton",Riftling::new,.65f,2.0f,34);
    public static final EntityType<Warden> WARDEN=type("rift_warden",Warden::new,1.0f,2.9f,420);
    public static final EntityType<Marksman> MARKSMAN=type("rift_marksman",Marksman::new,.65f,2.1f,120);
    public static final EntityType<Archmage> ARCHMAGE=type("rift_archmage",Archmage::new,.65f,2.0f,260);
    public static final EntityType<Harbinger> HARBINGER=type("spire_harbinger",Harbinger::new,.8f,3.4f,180);
    public static final EntityType<Shade> SHADE=type("fog_shade",Shade::new,.6f,1.9f,24);
    public static final EntityType<Portal> PORTAL=type("rift_portal",Portal::new,5f,7f,0);
    public static final EntityType<Obelisk> OBELISK=type("rift_obelisk",Obelisk::new,1.8f,5f,0);
    public static final EntityType<Seal> SEAL=type("transition_seal",Seal::new,6,.12f,0);
    public static final EntityType<Core> CORE=type("rift_core",Core::new,3f,3f,0);
    public static final EntityType<Tentacle> TENTACLE=type("rift_tentacle",Tentacle::new,1.6f,8f,64);
    public static final EntityType<Statue> STATUE=typePersistent("victory_statue",Statue::new,.6f,1.8f);
    public static final EntityType<Fireball> FIREBALL=type("rift_fireball",Fireball::new,.7f,.7f,0);

    private static <T extends Entity> EntityType<T> type(String path,EntityType.EntityFactory<T> factory,
                                                        float w,float h,double hp) {
        var key=ResourceKey.create(Registries.ENTITY_TYPE,Identifier.fromNamespaceAndPath("copimine",path));
        var built=EntityType.Builder.of(factory,hp>0?MobCategory.MONSTER:MobCategory.MISC)
                .sized(w,h).noSave().clientTrackingRange(10).updateInterval(1).build(key);
        Registry.register(BuiltInRegistries.ENTITY_TYPE,key,built);
        if (hp>0) FabricDefaultAttributeRegistry.register((EntityType<? extends LivingEntity>)(EntityType<?>)built,Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH,hp).add(Attributes.MOVEMENT_SPEED,.28)
                .add(Attributes.ATTACK_DAMAGE,7).add(Attributes.FOLLOW_RANGE,64)
                .add(Attributes.KNOCKBACK_RESISTANCE,.25));
        return built;
    }
    private static <T extends Entity> EntityType<T> typePersistent(String path,EntityType.EntityFactory<T> factory,
                                                                   float w,float h){
        var key=ResourceKey.create(Registries.ENTITY_TYPE,Identifier.fromNamespaceAndPath("copimine",path));
        var built=EntityType.Builder.of(factory,MobCategory.MISC)
                .sized(w,h).clientTrackingRange(10).updateInterval(1).build(key);
        Registry.register(BuiltInRegistries.ENTITY_TYPE,key,built);
        FabricDefaultAttributeRegistry.register((EntityType<? extends LivingEntity>)(EntityType<?>)built,
                Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.1));
        return built;
    }
    public static void register() {}

    /** Shared authoritative event identity and role on every actor. */
    public abstract static class Actor extends PathfinderMob {
        private static final EntityDataAccessor<Long> GENERATION=
                SynchedEntityData.defineId(Actor.class,EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Integer> ROLE=
                SynchedEntityData.defineId(Actor.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> VARIANT=
                SynchedEntityData.defineId(Actor.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> ARMOUR=
                SynchedEntityData.defineId(Actor.class,EntityDataSerializers.INT);
        protected Actor(EntityType<? extends Actor> type,Level world) {
            super(type,world);
            setPersistenceRequired();
            setCanPickUpLoot(false);
        }
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);
            data.define(GENERATION,0L);data.define(ROLE,0);data.define(VARIANT,0);data.define(ARMOUR,0);
        }
        public void bind(long generation,int role,int variant){
            entityData.set(GENERATION,generation);entityData.set(ROLE,role);entityData.set(VARIANT,variant);
        }
        public long generation(){return entityData.get(GENERATION);}
        public int role(){return entityData.get(ROLE);}
        public int variant(){return entityData.get(VARIANT);}
        public void form(int value){entityData.set(VARIANT,value);}
        public int form(){return entityData.get(VARIANT);}
        public int armour(){return entityData.get(ARMOUR);}
        public void armour(int value){entityData.set(ARMOUR,Math.max(0,Math.min(7,value)));}
        /** The event director owns every combat decision. */
        @Override public void tick(){
            super.tick();
            if(!level().isClientSide()) RiftService.get().tickActor(this);
        }
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }

    public static final class Carrier extends Actor {
        public Carrier(EntityType<Carrier> t,Level l){super(t,l);}
        public boolean charging=true;
        @Override public void die(net.minecraft.world.damagesource.DamageSource source){
            super.die(source);
            if(!level().isClientSide()) RiftService.get().carrierDied(this,source);
        }
    }
    public static final class Riftling extends Actor {
        public Riftling(EntityType<Riftling> t,Level l){super(t,l);}
    }
    public static final class Warden extends Monster {
        public long nextStrike; public int strikes; public boolean lastStand;
        public me.copimine.fabric.event.TrialTelegraph prepared;
        public static final byte THRUST=101,SWEEP=102,SONIC=103,CONTACT=104,LAST_STAND=109;
        public final AnimationState trialThrust=new AnimationState();
        public final AnimationState trialSweep=new AnimationState();
        public final AnimationState trialSonic=new AnimationState();
        public final AnimationState trialContact=new AnimationState();
        @Override public void handleEntityEvent(byte event){
            if((event>=THRUST && event<=CONTACT) || event==LAST_STAND){
                trialThrust.stop();trialSweep.stop();trialSonic.stop();trialContact.stop();
                switch(event){
                    case THRUST->trialThrust.start(tickCount);
                    case SWEEP->trialSweep.start(tickCount);
                    case SONIC,LAST_STAND->trialSonic.start(tickCount);
                    case CONTACT->trialContact.start(tickCount);
                    default->{}
                }
            }else super.handleEntityEvent(event);
        }
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount){
            return RiftService.get().trialHurtAllowed(this,source) && super.hurtServer(level,source,amount);
        }
        public Warden(EntityType<Warden> t,Level l){super(t,l);setPersistenceRequired();}
        @Override public void tick(){
            super.tick();
            if(!level().isClientSide())RiftService.get().tickWarden(this);
            else{
                expire(trialThrust,22);expire(trialSweep,29);expire(trialSonic,43);expire(trialContact,24);
            }
        }
        private void expire(AnimationState pose,int ticks){
            if(pose.isStarted() && pose.getTimeInMillis(tickCount)>=ticks*50L)pose.stop();
        }
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){super.defineSynchedData(d);}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }
    public static final class Marksman extends Monster {
        public long nextShot; public int shots; public boolean defender; public me.copimine.fabric.event.TrialTelegraph prepared;
        // A rendered trial weapon is not player farm loot.
        @Override protected void dropEquipment(net.minecraft.server.level.ServerLevel level){}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount){
            return RiftService.get().trialHurtAllowed(this,source) && super.hurtServer(level,source,amount);
        }
        public Marksman(EntityType<Marksman> t,Level l){super(t,l);setPersistenceRequired();}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickMarksman(this);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){super.defineSynchedData(d);}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }
    public static final class Archmage extends Monster {
        public long nextCast; public int spells; public me.copimine.fabric.event.TrialTelegraph prepared;
        public static final byte FANGS=105,SPEARS=106,STEP=107,BEAM=108;
        public int visualCast,visualStart;
        @Override public void handleEntityEvent(byte event){
            if(event>=FANGS && event<=BEAM){visualCast=event;visualStart=tickCount;}
            else super.handleEntityEvent(event);
        }
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount){
            return RiftService.get().trialHurtAllowed(this,source) && super.hurtServer(level,source,amount);
        }
        public Archmage(EntityType<Archmage> t,Level l){super(t,l);setPersistenceRequired();}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickArchmage(this);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){super.defineSynchedData(d);}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }
    public static final class Harbinger extends Monster {
        public long nextShot; public int mode;
        public Harbinger(EntityType<Harbinger> t,Level l){super(t,l);setPersistenceRequired();}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickHarbinger(this);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){super.defineSynchedData(d);}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }
    public static final class Shade extends Monster {
        public long nextHit;
        public Shade(EntityType<Shade> t,Level l){super(t,l);setPersistenceRequired();}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickShade(this);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){super.defineSynchedData(d);}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
    }

    public static final class Tower extends Structure {
        private static final EntityDataAccessor<Long> RISE=SynchedEntityData.defineId(Tower.class,EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Boolean> FALL=SynchedEntityData.defineId(Tower.class,EntityDataSerializers.BOOLEAN);
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);
            data.define(RISE,0L);
            data.define(FALL,false);
        }
        public void animate(boolean fall){
            entityData.set(RISE,level().getGameTime());
            entityData.set(FALL,fall);
        }
        public boolean collapsing(){return entityData.get(FALL);}
        public float progress(float partial){
            return Math.clamp((level().getGameTime()-entityData.get(RISE)+partial)/(collapsing()?38f:50f),0f,1f);
        }
        public int form(){return maxHp()-1;}
        public void form(int stage){setup(generation(),stage+1);}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,net.minecraft.world.damagesource.DamageSource source,float amount){return false;}
        public Tower(EntityType<Tower> type,Level world){super(type,world);}
        @Override public boolean isPushable(){return false;}
        @Override public boolean canBeCollidedWith(Entity other){
            return isAlive() && !collapsing() && progress(0)>.55f;
        }
        @Override public void push(Entity other){}
        @Override public void push(double x,double y,double z){}
    }
    public static final class Ram extends Actor {
        @Override public boolean isPushable(){return false;}
        public void motion(int id){mode(id);entityData.set(START,id==0?-1L:level().getGameTime());}
        private static final EntityDataAccessor<Integer> BEATS=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> START=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Integer> MODE=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.INT);
        public Ram(EntityType<Ram> type,Level level) {super(type,level);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);data.define(START,-1L);data.define(BEATS,5);data.define(MODE,0);
        }
        public int beats(){return entityData.get(BEATS);}
        public int mode(){return entityData.get(MODE);}
        public void mode(int value){entityData.set(MODE,value);}
        public void beginStomp(long tick,int participants){
            mode(0);
            entityData.set(BEATS,me.copimine.endevent.domain.RamMovingEarthquakePolicy.beatsFor(participants));
            entityData.set(START,tick);
        }
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel world,
                                            net.minecraft.world.damagesource.DamageSource source,float amount){
            if(armour()>0 || role()==6 && (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)
                    || !RiftService.get().participant(p)))return false;
            return super.hurtServer(world,source,amount);
        }
        public void stopStomp(){entityData.set(START,-1L);}
        public float stompTime(float partial){
            long start=entityData.get(START);
            return start<0?-1:level().getGameTime()-start+partial;
        }
    }
    public static final class Echo extends Actor {
        public me.copimine.fabric.event.EchoDuel duel;
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount) {
            if(duel==null || !(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)
                    || !duel.owner().equals(p.getUUID()) || !RiftService.get().trialHurtAllowed(this,source))return false;
            boolean hit=super.hurtServer(level,source,amount);
            if(hit)duel.received(p);
            return hit;
        }
        @Override protected void dropEquipment(net.minecraft.server.level.ServerLevel level){}
        public Echo(EntityType<Echo> type,Level level) {super(type,level);xpReward=0;}
        /** Owner id encoded in the variant field; the client resolves the skin. */
        public void owner(int entityId){form(entityId);}
    }
    public static final class Guardian extends Actor {
        private net.minecraft.server.level.ServerPlayer acceptedAttacker;
        private static final EntityDataAccessor<Integer> PHASE=SynchedEntityData.defineId(Guardian.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> CAST=SynchedEntityData.defineId(Guardian.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> CAST_START=SynchedEntityData.defineId(Guardian.class,EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Integer> CAST_TICKS=SynchedEntityData.defineId(Guardian.class,EntityDataSerializers.INT);
        @Override public void die(net.minecraft.world.damagesource.DamageSource source){
            if(acceptedAttacker==null || !RiftService.get().collapse(this,acceptedAttacker))super.die(source);
        }
        public double healthScale=1;
        // Only scoped around a participant's accepted vanilla damage pipeline.
        // Direct health commands and the final-form death scene retain their own paths.
        private float hitHealthFloor;
        @Override public void setHealth(float health){
            if(hitHealthFloor>0 && health<getHealth())health=Math.max(health,hitHealthFloor);
            super.setHealth(health);
        }
        private record Window(int until,float previous){}
        private final java.util.Map<java.util.UUID,Window> windows=new java.util.HashMap<>();
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount) {
            if(!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)
                    || !RiftService.get().participant(p))return false;
            if(!RiftService.get().bossVulnerable(this) || !p.isAlive() || p.isSpectator()
                    || !Float.isFinite(amount) || amount<=0
                    || (source.getDirectEntity()==p && !hasLineOfSight(p)))return false;
            if(RiftService.get().bossShielded(this)){
                RiftService.get().shieldHit(this,p);
                return false;
            }
            float phaseFloor=GuardianPhaseHealth.floor(phase(),getMaxHealth());
            // A second hit before the server enters the next phase cannot chew through it.
            if(phaseFloor>0 && getHealth()<=phaseFloor)return false;
            float scaled=(float)(amount/Math.max(1,healthScale));
            // In 26.4 LivingEntity.hurtServer uses damageCooldownTime, not
            // Entity.invulnerableTime. Keep the matching vanilla damage pair per attacker.
            if(windows.size()>64)windows.values().removeIf(window->window.until()<=tickCount);
            var prior=windows.get(p.getUUID());
            int shared=damageCooldownTime;
            float old=lastHurt;
            damageCooldownTime=prior==null?0:Math.max(0,prior.until()-tickCount);
            lastHurt=prior==null?0:prior.previous();
            float oldFloor=hitHealthFloor;
            hitHealthFloor=phaseFloor;
            var previousAttacker=acceptedAttacker;
            acceptedAttacker=p;
            try{
                float before=getHealth();
                boolean accepted=super.hurtServer(level,source,scaled);
                if(accepted){
                    windows.put(p.getUUID(),new Window(tickCount+damageCooldownTime,lastHurt));
                    if(getHealth()<before)RiftService.get().guardianHit(this,p);
                }
                return accepted;
            }finally{acceptedAttacker=previousAttacker;hitHealthFloor=oldFloor;damageCooldownTime=shared;lastHurt=old;}
        }
        public Guardian(EntityType<Guardian> type,Level level) {super(type,level);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder data){
            super.defineSynchedData(data);data.define(PHASE,0);data.define(CAST,0);data.define(CAST_TICKS,0);data.define(CAST_START,0L);
        }
        public int phase(){return entityData.get(PHASE);}
        public void phase(int value){entityData.set(PHASE,Math.clamp(value,0,3));}
        public int cast(){return entityData.get(CAST);}
        public int castTicks(){return entityData.get(CAST_TICKS);}
        public float castAge(float partial){return level().getGameTime()-entityData.get(CAST_START)+partial;}
        public void cast(int id,int ticks){entityData.set(CAST_START,level().getGameTime());entityData.set(CAST,id);entityData.set(CAST_TICKS,ticks);}
    }

    /** Non-living authored construction. Damage and lifecycle are server-owned. */
    public abstract static class Structure extends Entity {
        private static final EntityDataAccessor<Integer> HP=SynchedEntityData.defineId(Structure.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> MAX=SynchedEntityData.defineId(Structure.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> GENERATION=SynchedEntityData.defineId(Structure.class,EntityDataSerializers.LONG);
        protected Structure(EntityType<? extends Structure> t,Level l){super(t,l);setNoGravity(true);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){
            d.define(HP,0);d.define(MAX,1);d.define(GENERATION,0L);
        }
        public void setup(long generation,int max){entityData.set(GENERATION,generation);entityData.set(MAX,Math.max(1,max));entityData.set(HP,max);}
        public long generation(){return entityData.get(GENERATION);}
        public int hp(){return entityData.get(HP);}
        public int maxHp(){return entityData.get(MAX);}
        public void hp(int v){entityData.set(HP,Math.max(0,Math.min(maxHp(),v)));}
        @Override public boolean isPickable(){return true;}
        @Override public boolean isPushable(){return false;}
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickStructure(this);}
    }

    public static final class Portal extends Structure {
        public long progress; public int index;
        public Portal(EntityType<Portal> t,Level l){super(t,l);}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel w,net.minecraft.world.damagesource.DamageSource s,float a){return false;}
    }
    public static final class Obelisk extends Structure {
        public int index; public long nextFire; public boolean critical;
        public Obelisk(EntityType<Obelisk> t,Level l){super(t,l);}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel w,net.minecraft.world.damagesource.DamageSource s,float a){return false;}
    }
    public static final class Seal extends Structure {
        public Seal(EntityType<Seal> type,Level world){super(type,world);}
        @Override public boolean isPickable(){return false;}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.damagesource.DamageSource source,float amount){return false;}
    }
    public static final class Core extends Structure {
        public int delivered;
        public Core(EntityType<Core> t,Level l){super(t,l);}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel w,net.minecraft.world.damagesource.DamageSource s,float a){return false;}
        @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player,
                net.minecraft.world.InteractionHand hand,Vec3 hit){
            if(level().isClientSide()) return net.minecraft.world.InteractionResult.SUCCESS;
            if(player instanceof net.minecraft.server.level.ServerPlayer p){
                int result=RiftService.get().beginChargeDelivery(p,hand);
                if(result==1)p.startUsingItem(hand);
                return result==1?net.minecraft.world.InteractionResult.CONSUME:net.minecraft.world.InteractionResult.FAIL;
            }
            return net.minecraft.world.InteractionResult.PASS;
        }
    }
    public static final class Tentacle extends Actor {
        private static final EntityDataAccessor<Long> START=SynchedEntityData.defineId(Tentacle.class,EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Float> DX=SynchedEntityData.defineId(Tentacle.class,EntityDataSerializers.FLOAT);
        private static final EntityDataAccessor<Float> DZ=SynchedEntityData.defineId(Tentacle.class,EntityDataSerializers.FLOAT);
        public long nextStrike;
        public boolean pending;
        // Strike the exposed lower stalk instead of an eight-block ghost box
        // after the long decorative part whips away. Same role fields on both peers.
        public static double vulnerableHeight(int role){return role==24?3.15:role==21?1.55:0;}
        @Override public boolean isPickable(){return isAlive() &&
                (role()==24 || role()==21 && (gripStage()<=1 || gripStage()==3));}
        @Override protected EntityDimensions getDefaultDimensions(Pose pose){
            return switch(role()){
                case 24 -> EntityDimensions.scalable(1.6f,3.15f).withEyeHeight(1.25f);
                case 21 -> EntityDimensions.scalable(1.5f,1.55f).withEyeHeight(.85f);
                default -> super.getDefaultDimensions(pose);
            };
        }
        @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){
            super.onSyncedDataUpdated(key);
            if(key.equals(Actor.ROLE))refreshDimensions();
        }
        public Tentacle(EntityType<Tentacle> t,Level l){super(t,l);setNoGravity(true);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder data){
            super.defineSynchedData(data);data.define(START,-100L);data.define(DX,0f);data.define(DZ,0f);
        }
        public void prime(double dx,double dz){
            entityData.set(DX,(float)dx);entityData.set(DZ,(float)dz);
            entityData.set(START,level().getGameTime());pending=true;
        }
        // The temporary grab role already owns variant and START. Reuse
        // those fields; older Fabric clients can still decode the entity.
        public void gripStage(int stage){form(stage);entityData.set(START,level().getGameTime());}
        public int gripStage(){return role()==21?variant():0;}
        public long gripAge(){return Math.max(0,elapsed());}
        public float dx(){return entityData.get(DX);}
        public float dz(){return entityData.get(DZ);}
        public long elapsed(){return level().getGameTime()-entityData.get(START);}
        @Override public boolean isPushable(){return false;}
        @Override public void push(double x,double y,double z){}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                net.minecraft.world.damagesource.DamageSource source,float amount){
            return source.getEntity() instanceof net.minecraft.server.level.ServerPlayer p
                && RiftService.get().canSever(this,p) && super.hurtServer(level,source,amount);
        }
    }
    public static final class Statue extends Actor {
        public Statue(EntityType<Statue> t,Level l){super(t,l);setNoAi(true);setPermanentlyInvulnerable(true);}
        public void owner(int entityId){form(entityId);}
    }

    /** Server-owned projectile with an explicit owner, target and reflect rule. */
    public static final class Fireball extends Entity {
        private static final EntityDataAccessor<Integer> OWNER=SynchedEntityData.defineId(Fireball.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> TARGET=SynchedEntityData.defineId(Fireball.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> BOUNCE=SynchedEntityData.defineId(Fireball.class,EntityDataSerializers.INT);
        public long birth; public boolean reflected,straight;
        public Fireball(EntityType<Fireball> t,Level l){super(t,l);setNoGravity(true);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder d){
            d.define(OWNER,-1);d.define(TARGET,-1);d.define(BOUNCE,0);
        }
        public void fire(int owner,int target,int bounces){entityData.set(OWNER,owner);entityData.set(TARGET,target);entityData.set(BOUNCE,bounces);}
        public void reflectedTo(int owner){entityData.set(TARGET,owner);}
        public int owner(){return entityData.get(OWNER);}
        public int target(){return entityData.get(TARGET);}
        public int bounces(){return entityData.get(BOUNCE);}
        @Override public boolean isPickable(){return true;}
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel w,net.minecraft.world.damagesource.DamageSource s,float a){
            if(level().isClientSide())return false;
            return RiftService.get().reflectFireball(this,s);
        }
        @Override protected void readAdditionalSaveData(ValueInput in){}
        @Override protected void addAdditionalSaveData(ValueOutput out){}
        @Override public void tick(){super.tick();if(!level().isClientSide())RiftService.get().tickFireball(this);}
    }
}