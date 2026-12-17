package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;

/**
 * Native mobile Last Seal controller.
 *
 * <p>The V7 contract removed the permanent defender/cocoon layer. The Guardian
 * stays grounded and casts finite temporary Kagune carriers. This controller
 * owns the heavy-action slot, each carrier, the locked geometry and the
 * one-receipt-per-application damage rules. It never grants shields or keeps a
 * carrier alive after its cast.</p>
 */
public final class LastSealController {
    public enum Family {
        SWEEP360(320), GRAB_THROW(600), ERUPTION(360), RING_WAVES(900), SCATTER(360), BEAM(2400);
        public final int cooldown;
        Family(int cooldown){this.cooldown=cooldown;}
    }

    private static final int HEAVY_GAP=60;
    private final RiftService service;
    private final Map<Family,Long> ready=new EnumMap<>(Family.class);
    private Cast cast;
    private long nextReady;
    private int cursor;
    private UUID lastGrabTarget;
    private long lastGrabTick=-1_000_000L;
    private final Set<UUID> lease=new HashSet<>();

    private static final class Cast {
        Family family;
        long start;
        int warn, active, recover;
        UUID target;
        Vec3 root=Vec3.ZERO;
        Vec3 direction=Vec3.ZERO;
        final List<RiftMobs.Tentacle> carriers=new ArrayList<>();
        final Set<UUID> hit=new HashSet<>();
        final Set<String> carrierHits=new HashSet<>();
        final Map<UUID,Long> beamHits=new HashMap<>();
        boolean held;
        UUID heldPlayer;
        long holdStart;
        long holdEnd;
        long nextWave;
        long waveStart;
        int wave;
        boolean released;
    }

    public LastSealController(RiftService service){
        this.service=service;
        ready.put(Family.BEAM,240L);
    }

    public boolean active(){return cast!=null;}
    public Family activeFamily(){return cast==null?null:cast.family;}

    /** Returns true while this controller owns the boss action this tick. */
    public boolean tick(ServerLevel world,RiftMobs.Guardian boss){
        if(cast==null){
            if(service.bossTick()<nextReady)return false;
            var target=service.bossPlayers().stream()
                    .filter(p->p.isAlive()&&!p.isSpectator()&&service.bossParticipant(p))
                    .min(Comparator.comparingDouble(p->p.distanceToSqr(boss))).orElse(null);
            if(target==null)return false;
            var family=choose(target,boss);
            if(family==null)return false;
            begin(world,boss,target,family);
            return true;
        }
        advance(world,boss);
        return true;
    }

    private Family choose(ServerPlayer target,RiftMobs.Guardian boss){
        long now=service.bossTick();
        double distance=Math.sqrt(boss.distanceToSqr(target));
        if(ready(Family.SWEEP360,now) && distance<=7.0)return Family.SWEEP360;
        if(ready(Family.GRAB_THROW,now) && now-lastGrabTick>=200 && !target.equals(lastGrabTarget))return Family.GRAB_THROW;
        if(ready(Family.ERUPTION,now) && distance<18)return Family.ERUPTION;
        if(ready(Family.SCATTER,now) && service.bossPlayers().size()>=1)return Family.SCATTER;
        if(ready(Family.RING_WAVES,now))return Family.RING_WAVES;
        if(ready(Family.BEAM,now))return Family.BEAM;
        if(ready(Family.SWEEP360,now))return Family.SWEEP360;
        if(ready(Family.GRAB_THROW,now))return Family.GRAB_THROW;
        for(var family:Family.values())if(ready(family,now))return family;
        return null;
    }

    private boolean ready(Family family,long now){
        return now>=ready.getOrDefault(family,0L);
    }

    private void begin(ServerLevel world,RiftMobs.Guardian boss,ServerPlayer target,Family family){
        var next=new Cast();
        next.family=family;next.start=service.bossTick();next.target=target.getUUID();
        switch(family){
            case SWEEP360->{next.warn=45;next.active=30;next.recover=20;
                next.root=boss.position();
                next.carriers.add(carrier(world,next.root.x,service.bossGround(next.root.x,next.root.z),
                        next.root.z,20,0,0,0));
                service.bossSound(next.root.x,next.root.y,next.root.z,SoundEvents.RAVAGER_ROAR,1.5f,.55f);
                service.bossEffect(Protocol.Fx.TENTACLE,next.root.x,next.root.y,next.root.z,0,0,0,0x9B5EFF,45,"sweep_warn");
            }
            case GRAB_THROW->{
                var ground=service.bossGround(target.getX(),target.getZ());
                next.warn=30;next.active=12;next.recover=48;
                next.root=new Vec3(target.getX(),ground,target.getZ());
                next.direction=target.position().subtract(boss.position()).multiply(1,0,1);
                if(next.direction.lengthSqr()<.01)next.direction=new Vec3(1,0,0);
                next.direction=next.direction.normalize();
                next.carriers.add(carrier(world,next.root.x,next.root.y,next.root.z,21,0,0,0));
                service.bossSound(next.root.x,next.root.y,next.root.z,SoundEvents.WARDEN_AMBIENT,1.2f,.55f);
                service.bossEffect(Protocol.Fx.TENTACLE,next.root.x,next.root.y,next.root.z,0,0,0,0xD36BFF,30,"grab_warn");
                lastGrabTarget=target.getUUID();lastGrabTick=service.bossTick();
            }
            case ERUPTION->{
                next.warn=30;next.active=10;next.recover=20;
                next.root=new Vec3(target.getX(),service.bossGround(target.getX(),target.getZ()),target.getZ());
                int n=Math.max(3,Math.min(6,service.bossPlayers().size()+1));
                for(int i=0;i<n;i++){
                    double a=Math.PI*2*i/n;
                    double x=next.root.x+Math.cos(a)*2.1,z=next.root.z+Math.sin(a)*2.1;
                    next.carriers.add(carrier(world,x,service.bossGround(x,z),z,22,i,0,0));
                }
                service.bossEffect(Protocol.Fx.TENTACLE,next.root.x,next.root.y,next.root.z,0,0,0,0xD36BFF,30,"eruption_warn");
            }
            case RING_WAVES->{
                next.warn=30;next.active=60;next.recover=20;
                next.root=new Vec3(boss.getX(),service.bossArena().y(),boss.getZ());
                next.nextWave=next.start+next.warn;next.wave=0;
                service.bossEffect(Protocol.Fx.RING,next.root.x,next.root.y,next.root.z,6,0,0,0x9B5EFF,30,"ring_warn");
            }
            case SCATTER->{
                next.warn=30;next.active=10;next.recover=20;
                next.root=boss.position();
                int n=service.bossPlayers().size()<=5?3:service.bossPlayers().size()<=10?4:6;
                for(int i=0;i<n;i++){
                    double a=service.bossArena().radius()*.25+i*Math.PI*2/n;
                    double x=service.bossArena().x()+Math.cos(a)*service.bossArena().radius()*.58;
                    double z=service.bossArena().z()+Math.sin(a)*service.bossArena().radius()*.58;
                    next.carriers.add(carrier(world,x,service.bossGround(x,z),z,23,i,0,0));
                }
                service.bossEffect(Protocol.Fx.TENTACLE,next.root.x,next.root.y,next.root.z,0,0,0,0x9B5EFF,30,"scatter_warn");
            }
            case BEAM->{
                next.warn=50;next.active=160;next.recover=30;
                next.root=boss.position();
                next.direction=target.position().add(0,1,0).subtract(boss.getEyePosition()).normalize();
                service.bossEffect(Protocol.Fx.BEAM,boss.getX(),boss.getY()+2.5,boss.getZ(),
                        target.getX(),target.getY()+1,target.getZ(),0xC7B3FF,50,"beam_warn");
            }
        }
        int clip=switch(family){
            case SWEEP360->6;case GRAB_THROW->5;case ERUPTION->4;
            case RING_WAVES->3;case SCATTER->4;case BEAM->1;
        };
        boss.cast(clip,next.warn+next.active+next.recover);
        cast=next;
        ready.put(family,next.start+family.cooldown);
        cursor++;
    }

    private RiftMobs.Tentacle carrier(ServerLevel world,double x,double y,double z,int role,int variant,double dx,double dz){
        var t=RiftMobs.TENTACLE.create(world,EntitySpawnReason.EVENT);
        if(t==null)return null;
        t.snapTo(x,y,z,0,0);
        t.bind(service.bossGeneration(),role,variant);
        t.setNoAi(true);t.setPermanentlyInvulnerable(true);t.setNoGravity(true);
        t.addTag("copimine.event");t.addTag("copimine.gen."+service.bossGeneration());
        t.prime(dx,dz);
        if(!world.addFreshEntity(t))return null;
        return t;
    }

    private void advance(ServerLevel world,RiftMobs.Guardian boss){
        var c=cast;
        boss.getNavigation().stop();
        if(c.target!=null){
            var target=service.bossPlayer(c.target);
            if(target!=null){
                double dx=target.getX()-boss.getX(),dz=target.getZ()-boss.getZ();
                float yaw=(float)(Math.toDegrees(Math.atan2(dz,dx))-90);
                boss.setYRot(yaw);boss.setYHeadRot(yaw);boss.setYBodyRot(yaw);
            }
        }
        long now=service.bossTick();
        long elapsed=now-c.start;
        if(c.family==Family.GRAB_THROW && c.held){
            tickHeld(world,boss,c,now);
            return;
        }
        if(elapsed<c.warn){
            if(elapsed%10==0)service.bossEffect(Protocol.Fx.TENTACLE,c.root.x,c.root.y,c.root.z,0,0,0,0x9B5EFF,20,"kagune_warn");
            return;
        }
        if(c.family==Family.RING_WAVES){
            if(elapsed<c.warn+c.active){
                while(c.wave<3 && now>=c.nextWave){
                    c.nextWave+=20;c.wave++;c.waveStart=now;
                    service.bossEffect(Protocol.Fx.RING,c.root.x,c.root.y,c.root.z,24,0,0,0x9B5EFF,20,"ring_wave");
                    service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.WARDEN_SONIC_CHARGE,1.2f,.55f);
                }
                tickRingWave(world,c,now);
                return;
            }
            finish(c);
            return;
        }
        if(c.family==Family.BEAM){
            if(elapsed<c.warn+c.active){
                tickBeam(world,boss,c);
                return;
            }
            finish(c);
            return;
        }
        if(c.family==Family.GRAB_THROW && !c.held){
            if(elapsed<c.warn+c.active){
                var target=service.bossPlayer(c.target);
                if(target==null||!service.bossParticipant(target)||!target.isAlive()||target.isSpectator()
                        ||target.position().distanceToSqr(c.root)>.9){
                    finish(c);return;
                }
                c.held=true;c.heldPlayer=target.getUUID();c.holdStart=now;c.holdEnd=now+40;
                c.hit.remove(target.getUUID());
                target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,60,3,false,false));
                service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.ANVIL_LAND,1.4f,.55f);
                return;
            }
            finish(c);return;
        }
        if(elapsed<c.warn+c.active){
            if(elapsed==c.warn || elapsed==c.warn+1){
                switch(c.family){
                    case SWEEP360->sweep(c);
                    case ERUPTION->eruption(c);
                    case SCATTER->scatter(c);
                    default->{}
                }
            }
            return;
        }
        if(elapsed<c.warn+c.active+c.recover)return;
        finish(c);
    }

    private void sweep(Cast c){
        service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.RAVAGER_ATTACK,1.5f,.65f);
        service.bossEffect(Protocol.Fx.SWEEP,c.root.x,c.root.y+.7,c.root.z,6,0,0,0x9B5EFF,30,"sweep");
        for(var p:service.bossPlayers()){
            if(c.hit.add(p.getUUID())&&p.position().distanceToSqr(c.root)<36){
                service.bossDamage(p,service.bossMob(),12);
                p.push(0,.35,0);
            }
        }
    }

    private void eruption(Cast c){
        service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.WARDEN_SONIC_BOOM,1.4f,.65f);
        service.bossEffect(Protocol.Fx.GEYSER,c.root.x,c.root.y,c.root.z,2.5,6,0,0xD36BFF,30,"eruption");
        for(var p:service.bossPlayers()){
            if(c.hit.add(p.getUUID())&&p.position().distanceToSqr(c.root)<12.25){
                service.bossDamage(p,service.bossMob(),11);
                p.push(Math.signum(p.getX()-c.root.x)*.35,.55,Math.signum(p.getZ()-c.root.z)*.35);
            }
        }
    }

    private void scatter(Cast c){
        for(var tentacle:c.carriers){
            if(tentacle==null)continue;
            var root=tentacle.position();
            service.bossEffect(Protocol.Fx.DEBRIS,root.x,root.y+.3,root.z,0,0,0,0x9B5EFF,16,"scatter");
            for(var p:service.bossPlayers()){
                String key=tentacle.getUUID()+":"+p.getUUID();
                if(c.carrierHits.add(key)&&p.position().distanceToSqr(root)<12.25){
                    service.bossDamage(p,service.bossMob(),10);
                    p.push(0,.35,0);
                }
            }
        }
    }

    private void tickRingWave(ServerLevel world,Cast c,long now){
        int waveAge=(int)Math.max(0,now-c.waveStart);
        double radius=Math.min(1,waveAge/20.0)*24;
        for(var p:service.bossPlayers()){
            double d=Math.hypot(p.getX()-c.root.x,p.getZ()-c.root.z);
            if(d>=radius-1.2&&d<=radius+.8){
                if(c.hit.add(p.getUUID())){
                    service.bossDamage(p,service.bossMob(),9);
                    p.push(0,.4,0);
                }
            }
        }
    }
    private void tickBeam(ServerLevel world,RiftMobs.Guardian boss,Cast c){
        var target=service.bossPlayer(c.target);
        if(target==null||!service.bossParticipant(target)||!target.isAlive()||target.isSpectator()){
            finish(c);return;
        }
        var origin=boss.position().add(0,2.5,0);
        var aim=target.position().add(0,1,0);
        var delta=aim.subtract(origin);
        if(delta.lengthSqr()<.01)return;
        if(delta.length()>26)aim=origin.add(delta.normalize().scale(26));
        var clip=world.clip(new net.minecraft.world.level.ClipContext(origin,aim,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,boss));
        var stop=clip.getLocation();
        var axis=stop.subtract(origin);
        if(axis.lengthSqr()<.01)return;
        long now=service.bossTick();
        for(var p:service.bossPlayers()){
            var rel=p.position().add(0,1,0).subtract(origin);
            double t=rel.dot(axis)/axis.lengthSqr();
            if(t<0||t>1||rel.subtract(axis.scale(t)).lengthSqr()>2.89)continue;
            long last=c.beamHits.getOrDefault(p.getUUID(),-1_000_000L);
            if(now-last<20)continue;
            if(!boss.hasLineOfSight(p))continue;
            c.beamHits.put(p.getUUID(),now);
            service.bossDamage(p,boss,8);
        }
        if(now%5==0){
            service.bossEffect(Protocol.Fx.BEAM,origin.x,origin.y,origin.z,stop.x,stop.y,stop.z,
                    0xC7B3FF,6,"chest_beam");
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.WARDEN_SONIC_BOOM,1.1f,1.25f);
        }
    }

    private void tickHeld(ServerLevel world,RiftMobs.Guardian boss,Cast c,long now){
        var p=service.bossPlayer(c.heldPlayer);
        if(p==null||!service.bossParticipant(p)||!p.isAlive()||p.isSpectator()
                ||now>=c.holdEnd+40){
            releaseHeld(c);finish(c);return;
        }
        if(now<c.holdEnd){
            p.setPos(c.root.x,c.root.y+1.0,c.root.z);
            p.setDeltaMovement(0,0,0);p.syncVelocity=true;
            if(now%5==0)service.bossEffect(Protocol.Fx.TENTACLE,c.root.x,c.root.y,c.root.z,0,0,0,0xD36BFF,10,"hold");
            return;
        }
        throwHeld(c,p,boss);
    }

    private void throwHeld(Cast c,ServerPlayer p,RiftMobs.Guardian boss){
        var dir=new Vec3(p.getX()-boss.getX(),0,p.getZ()-boss.getZ());
        if(dir.lengthSqr()<.01)dir=c.direction;
        if(dir.lengthSqr()<.01)dir=new Vec3(1,0,0);
        dir=dir.normalize();
        double max=Math.min(26,service.bossArena().radius()-2);
        double distance=Math.max(6,Math.min(max,18+service.bossPlayers().size()));
        var landing=p.position().add(dir.scale(distance));
        if(service.bossArena().distanceSqr(landing.x,landing.z)>Math.pow(service.bossArena().radius()-2,2)){
            dir=dir.scale(-1);
            landing=p.position().add(dir.scale(distance));
        }
        p.setDeltaMovement(dir.x*Math.sqrt(distance)*.32,.42,dir.z*Math.sqrt(distance)*.32);
        p.syncVelocity=true;
        if(c.hit.add(p.getUUID()))service.bossDamage(p,boss,12);
        service.bossSound(p.getX(),p.getY(),p.getZ(),SoundEvents.RAVAGER_ATTACK,1.5f,.7f);
        service.bossEffect(Protocol.Fx.SLASH,p.getX(),p.getY()+1,p.getZ(),1,0,0,0xD36BFF,20,"throw");
        c.held=false;c.heldPlayer=null;
    }

    private void releaseHeld(Cast c){
        if(c.heldPlayer==null)return;
        var p=service.bossPlayer(c.heldPlayer);
        if(p!=null){p.setDeltaMovement(0,p.getDeltaMovement().y,0);p.syncVelocity=true;}
        c.held=false;c.heldPlayer=null;
    }

    private void finish(Cast c){
        releaseHeld(c);
        for(var t:c.carriers)if(t!=null)t.discard();
        c.carriers.clear();
        var boss=service.bossMob();
        if(boss!=null)boss.cast(0,0);
        cast=null;
        nextReady=service.bossTick()+HEAVY_GAP;
    }

    /** Safe cleanup for phase change, boss death, abort and server shutdown. */
    public void cleanup(){
        if(cast!=null){
            releaseHeld(cast);
            for(var t:cast.carriers)if(t!=null)t.discard();
            cast.carriers.clear();
        }
        cast=null;lease.clear();
        var boss=service.bossMob();
        if(boss!=null)boss.cast(0,0);
    }
}