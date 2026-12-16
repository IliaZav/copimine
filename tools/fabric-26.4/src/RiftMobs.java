package me.copimine.fabric;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.network.syncher.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

public final class RiftMobs {
    public static final EntityType<Tower> TOWER=type("siege_tower",Tower::new,5,11);
    public static final EntityType<Tower> KEEP=type("siege_keep",Tower::new,7,17);
    public static final EntityType<Ram> RAM=type("rift_ram",Ram::new,1.95f,2.2f);
    public static final EntityType<Echo> ECHO=type("personal_echo",Echo::new,.6f,1.8f);
    public static final EntityType<Guardian> GUARDIAN=type("rift_guardian",Guardian::new,2.6f,5f);

    private static <T extends Actor> EntityType<T> type(String path,EntityType.EntityFactory<T> factory,float w,float h) {
        var key=ResourceKey.create(Registries.ENTITY_TYPE,Identifier.fromNamespaceAndPath("copimine",path));
        var type=EntityType.Builder.of(factory,MobCategory.MISC).sized(w,h).noSave()
                .clientTrackingRange(10).updateInterval(1).build(key);
        Registry.register(BuiltInRegistries.ENTITY_TYPE,key,type);
        return type;
    }
    public static void register() {
        attributes(TOWER,100,0,0);
        attributes(KEEP,100,0,0);
        attributes(RAM,180,.28,8);
        attributes(ECHO,30,.31,4);
        attributes(GUARDIAN,600,.24,12);
    }
    private static void attributes(EntityType<? extends Actor> type,double hp,double speed,double damage) {
        FabricDefaultAttributeRegistry.register(type,Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH,hp).add(Attributes.MOVEMENT_SPEED,speed)
                .add(Attributes.ATTACK_DAMAGE,damage).add(Attributes.FOLLOW_RANGE,48));
    }
    public abstract static class Actor extends PathfinderMob {
        private static final EntityDataAccessor<Integer> FORM=SynchedEntityData.defineId(Actor.class,EntityDataSerializers.INT);
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);
            data.define(FORM,0);
        }
        public void form(int value){entityData.set(FORM,value);}
        public int form(){return entityData.get(FORM);}
        protected Actor(EntityType<? extends Actor> type,Level world) {
            super(type,world);
            setPersistenceRequired();
        }
    }
    public static final class Tower extends Actor {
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
        Tower(EntityType<Tower> type,Level world){super(type,world);}
        @Override public boolean isPushable(){return false;}
        @Override public boolean canBeCollidedWith(Entity other){return isAlive() && !collapsing();}
        @Override public void push(Entity other){}
        @Override public void push(double x,double y,double z){}
    }
    public static final class Ram extends Actor {
        private static final EntityDataAccessor<Integer> MOTION=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.INT);
        public void motion(int id){entityData.set(MOTION,id);entityData.set(START,id==0?-1L:level().getGameTime());}
        public int motion(){return entityData.get(MOTION);}
        private static final EntityDataAccessor<Integer> BEATS=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> START=SynchedEntityData.defineId(Ram.class,EntityDataSerializers.LONG);
        Ram(EntityType<Ram> type,Level level) {super(type,level);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);
            data.define(START,-1L);
            data.define(BEATS,5);
            data.define(MOTION,0);
        }
        public int beats(){return entityData.get(BEATS);}
        public void beginStomp(long tick,int participants){
            entityData.set(BEATS,me.copimine.endevent.domain.RamMovingEarthquakePolicy.beatsFor(participants));
            entityData.set(START,tick);
        }
        public float stompTime(float partial){
            long start=entityData.get(START);
            return start<0?-1:level().getGameTime()-start+partial;
        }
    }
    public static final class Echo extends Actor {
        Echo(EntityType<Echo> type,Level level) {super(type,level);}
    }
    public static final class Guardian extends Actor {
        Guardian(EntityType<Guardian> type,Level level) {super(type,level);}
    }
}
