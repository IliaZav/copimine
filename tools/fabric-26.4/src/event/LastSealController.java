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

import net.minecraft.world.phys.Vec3;

/**
 * Native mobile Last Seal controller.
 *
 * <p>The native four-form boss stays grounded. Its separate shield roots are
 * owned by RiftService; this controller owns only finite heavy casts and their
 * temporary Kagune, locked geometry and one-receipt damage applications.
 */
public final class LastSealController {
    public enum Family {
        SWEEP360(320), GRAB_THROW(600), ERUPTION(360), RING_WAVES(900), SCATTER(360), BEAM(2400);
        public final int cooldown;
        Family(int cooldown){this.cooldown=cooldown;}
    }

    private static final int HEAVY_GAP=LastSealClock.HEAVY_GAP;
    private final RiftService service;
    private final Map<Family,Long> ready=new EnumMap<>(Family.class);
    private Cast cast;
    private long nextReady;
    private int cursor;
    private UUID lastGrabTarget;
    private long lastGrabTick=-1_000_000L;

    private static final class Cast {
        Family family;
        long start;
        int warn, active, recover;
        UUID target;
        Vec3 root=Vec3.ZERO;
        Vec3 direction=Vec3.ZERO;
        final List<RiftMobs.Tentacle> carriers=new ArrayList<>();
        final Set<UUID> hit=new HashSet<>();
        final Map<UUID,Long> beamHits=new HashMap<>();
        boolean held,beamStarted;
        Vec3 warningEnd;
        UUID heldPlayer;
        long holdStart;
        long holdEnd;
        long nextWave;
        long waveStart;
        long grabRecoveryEnd;
        int wave;
    }

    public LastSealController(RiftService service){
        this.service=service;
        ready.put(Family.BEAM,240L);
    }

    public boolean gripping(RiftMobs.Tentacle t){
        return cast!=null && cast.family==Family.GRAB_THROW && t.role()==21 && cast.carriers.contains(t) && t.isPickable();
    }
    public boolean active(){return cast!=null;}
    public Family activeFamily(){return cast==null?null:cast.family;}

    /** Returns true while this controller owns the boss action this tick. */
    public boolean tick(ServerLevel world,RiftMobs.Guardian boss){
        if(cast==null){
            if(service.bossTick()<nextReady)return false;
            var party=new ArrayList<>(service.bossPlayers());
            party.sort(Comparator.comparingDouble(p->p.distanceToSqr(boss)));
            if(party.isEmpty())return false;
            var options=Family.values();
            for(int i=0;i<options.length;i++){
                int index=Math.floorMod(cursor+i,options.length);
                var family=options[index];
                if(!ready(family,service.bossTick()))continue;
                for(var target:party){
                    if(!eligible(family,target,boss))continue;
                    cursor=index;
                    begin(world,boss,target,family);
                    return true;
                }
            }
            return false;
        }
        advance(world,boss);
        return true;
    }

    private boolean eligible(Family family,ServerPlayer target,RiftMobs.Guardian boss){
        long now=service.bossTick();
        double distance=Math.sqrt(boss.distanceToSqr(target));
        return switch(family){
            case GRAB_THROW -> distance<=19 && boss.hasLineOfSight(target)
                    && Double.isFinite(service.bossHazardFloor(target.getX(),target.getZ(),target.getY()))
                    && (!target.getUUID().equals(lastGrabTarget) || now-lastGrabTick>=600);
            case SWEEP360 -> distance<=Math.min(18,service.bossArena().radius()*.65);
            case BEAM -> boss.hasLineOfSight(target) && distance>=3 && distance<=52;
            default -> true;
        };
    }

    private boolean ready(Family family,long now){
        return now>=ready.getOrDefault(family,0L);
    }

    private void begin(ServerLevel world,RiftMobs.Guardian boss,ServerPlayer target,Family family){
        var next=new Cast();
        next.family=family;next.start=service.bossTick();next.target=target.getUUID();
        switch(family){
            case SWEEP360->{next.warn=me.copimine.fabric.GuardianArc.WARNING;next.active=me.copimine.fabric.GuardianArc.TICKS;
                next.recover=me.copimine.fabric.GuardianArc.RECOVERY;
                next.root=boss.position();
                next.carriers.add(carrier(world,next.root.x,service.bossGround(next.root.x,next.root.z),
                        next.root.z,20,0,Math.min(18,service.bossArena().radius()*.65),0));
                service.bossSound(next.root.x,next.root.y,next.root.z,SoundEvents.RAVAGER_ROAR,1.5f,.55f);
                service.bossEffect(Protocol.Fx.ARC,next.root.x,next.root.y+.1,next.root.z,
                        Math.min(18,service.bossArena().radius()*.65),0,Math.PI,0x9B5EFF,next.warn,"guardian_sweep_warn");
            }
            case GRAB_THROW->{
                var ground=service.bossHazardFloor(target.getX(),target.getZ(),target.getY());
                if(!Double.isFinite(ground)){retry(next);return;}
                next.warn=30;next.active=12;next.recover=48;
                next.root=new Vec3(target.getX(),ground,target.getZ());
                next.direction=target.position().subtract(boss.position()).multiply(1,0,1);
                if(next.direction.lengthSqr()<.01)next.direction=new Vec3(1,0,0);
                next.direction=next.direction.normalize();
                next.carriers.add(carrier(world,next.root.x,next.root.y,next.root.z,21,0,next.direction.x,next.direction.z));
                service.bossSound(next.root.x,next.root.y,next.root.z,SoundEvents.WARDEN_AMBIENT,1.2f,.55f);
                service.bossEffect(Protocol.Fx.ARC,next.root.x,next.root.y+.12,next.root.z,
                        2.35,0,Math.PI,0xD36BFF,next.warn,"guardian_grab_warn");
            }
            case ERUPTION->{
                next.warn=30;next.active=10;next.recover=20;
                double floor=service.bossHazardFloor(target.getX(),target.getZ(),target.getY());
                if(!Double.isFinite(floor)){retry(next);return;}
                next.root=new Vec3(target.getX(),floor,target.getZ());
                int n=Math.max(3,Math.min(6,service.bossPlayers().size()+1));
                for(int i=0;i<n;i++){
                    double a=Math.PI*2*i/n;
                    double x=next.root.x+Math.cos(a)*2.1,z=next.root.z+Math.sin(a)*2.1;
                    double y=service.bossHazardFloor(x,z,next.root.y);
                    if(Double.isFinite(y))next.carriers.add(carrier(world,x,y,z,22,i,0,0));
                }
                service.bossEffect(Protocol.Fx.ARC,next.root.x,next.root.y+.1,next.root.z,
                        2.5,0,Math.PI,0xD36BFF,next.warn,"guardian_eruption_box");
            }
            case RING_WAVES->{
                next.warn=30;next.active=LastSealClock.RING_PERIOD*LastSealClock.RING_COUNT;next.recover=20;
                double cx=service.bossArena().x(),cz=service.bossArena().z();
                next.root=new Vec3(cx,service.bossGround(cx,cz),cz);
                next.nextWave=next.start+next.warn;next.wave=0;
                service.bossEffect(Protocol.Fx.RING,next.root.x,next.root.y,next.root.z,6,0,0,0x9B5EFF,30,"guardian_ring_warn");
            }
            case SCATTER->{
                next.warn=30;next.active=10;next.recover=20;
                next.root=boss.position();
                var party=new ArrayList<>(service.bossPlayers());
                party.sort(Comparator.comparingDouble(p->p.distanceToSqr(target)));
                int n=party.size()<=5?3:party.size()<=10?4:6;
                // Pin patch centres near actual lanes, rather than a pretty
                // empty fringe outside players' loaded/reachable terrain.
                for(int i=0;i<n&&!party.isEmpty();i++){
                    var bait=party.get(i%party.size());
                    for(int trial=0;trial<8;trial++){
                        final int index=i;
                        double angle=(i*2.39996323+trial*Math.PI/4);
                        double distance=i==0 && trial==0?0:4.7+1.35*(i/party.size());
                        double x=bait.getX()+Math.cos(angle)*distance,z=bait.getZ()+Math.sin(angle)*distance;
                        if(next.carriers.stream().anyMatch(t->t!=null&&Math.hypot(t.getX()-x,t.getZ()-z)<5.2))continue;
                        double y=service.bossHazardFloor(x,z,bait.getY());
                        if(!Double.isFinite(y))continue;
                        var actor=carrier(world,x,y,z,23,index,0,0);
                        if(actor!=null){next.carriers.add(actor);break;}
                    }
                }
                for(var t:next.carriers)if(t!=null)
                    service.bossEffect(Protocol.Fx.ARC,t.getX(),t.getY()+.1,t.getZ(),3.5,0,Math.PI,0x9B5EFF,next.warn,"guardian_scatter_warn");
            }
            case BEAM->{
                next.warn=LastSealClock.BEAM_WARN;next.active=LastSealClock.BEAM_ACTIVE;next.recover=LastSealClock.BEAM_RECOVER;
                next.root=boss.position();
                next.direction=target.position().add(0,1,0).subtract(next.root.add(0,2.55,0)).normalize();
                beamWarning(world,boss,next,next.warn);
            }
        }
        next.carriers.removeIf(java.util.Objects::isNull);
        if(next.carriers.isEmpty() && family!=Family.RING_WAVES && family!=Family.BEAM){
            retry(next);return;
        }
        service.holdBoss(boss);
        if(family==Family.GRAB_THROW){lastGrabTarget=target.getUUID();lastGrabTick=service.bossTick();}
        int clip=switch(family){
            case SWEEP360->6;case GRAB_THROW->5;case ERUPTION->13;
            case RING_WAVES->14;case SCATTER->15;case BEAM->1;
        };
        boss.cast(clip,next.warn+(family==Family.GRAB_THROW?LastSealClock.HOLD:next.active)+next.recover);
        cast=next;
        ready.put(family,next.start+family.cooldown);
        cursor++;
        service.checkpointSeal();
    }

    private void retry(Cast next){
        // No real anchor: short family backoff, not a phantom heavy cooldown.
        cursor++;
        ready.put(next.family,next.start+Math.max(HEAVY_GAP+45,next.family.cooldown/3));
        finish(next);
    }

    private RiftMobs.Tentacle carrier(ServerLevel world,double x,double y,double z,int role,int variant,double dx,double dz){
        var cell=net.minecraft.core.BlockPos.containing(x,y,z);
        var bounds=RiftMobs.TENTACLE.getSpawnAABB(x,y,z).setMaxY(y+1.6);
        if(!world.hasChunkAt(cell) || service.bossArena().distanceSqr(x,z)>Math.pow(service.bossArena().radius()-1,2)
                || !world.getWorldBorder().isWithinBounds(bounds) || world.containsAnyLiquid(bounds)
                // Visual anchors may deliberately overlap the target/boss.
                // Only block collision and actual floor can veto the anchor.
                || world.getBlockCollisions(null,bounds).iterator().hasNext()
                || !world.getBlockCollisions(null,bounds.move(0,-.15,0)).iterator().hasNext())return null;
        var t=RiftMobs.TENTACLE.create(world,EntitySpawnReason.EVENT);
        if(t==null)return null;
        t.snapTo(x,y,z,0,0);
        t.bind(service.bossGeneration(),role,variant);
        t.setNoAi(true);t.setPermanentlyInvulnerable(role!=21);
        if(role==21)t.setHealth(14);
        t.setNoGravity(true);
        t.addTag("copimine.event");t.addTag("copimine.gen."+service.bossGeneration());
        t.prime(dx,dz);
        if(!world.addFreshEntity(t))return null;
        return t;
    }

    private void advance(ServerLevel world,RiftMobs.Guardian boss){
        var c=cast;
        long now=service.bossTick();
        if(c.family==Family.GRAB_THROW && c.grabRecoveryEnd>0){
            if(now>=c.grabRecoveryEnd)finish(c);
            return;
        }
        if(c.family==Family.GRAB_THROW && c.carriers.stream().noneMatch(t->t.isAlive())){
            recoverGrab(c);return;
        }
        service.holdBoss(boss);
        if(c.family==Family.BEAM){
            float yaw=(float)Math.toDegrees(Math.atan2(-c.direction.x,c.direction.z));
            boss.setYRot(yaw);boss.setYHeadRot(yaw);boss.setYBodyRot(yaw);
        }
        if(c.family!=Family.BEAM){
            // Do not turn toward the fleeing target after showing a fixed tell.
            var direction=c.root.subtract(boss.position());
            if(direction.horizontalDistanceSqr()>.01){
                float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
                boss.setYRot(yaw);boss.setYHeadRot(yaw);boss.setYBodyRot(yaw);
            }
        }
        long elapsed=now-c.start;
        if(c.family==Family.GRAB_THROW && c.held){
            tickHeld(world,boss,c,now);
            return;
        }
        var moment=LastSealClock.moment(elapsed,c.warn,c.active,c.recover);
        if(c.family!=Family.GRAB_THROW && moment==LastSealClock.Moment.DONE){finish(c);return;}
        if(c.family!=Family.GRAB_THROW && moment==LastSealClock.Moment.RECOVERY)return;
        if(moment==LastSealClock.Moment.WARNING){
            if(c.family==Family.BEAM && elapsed%4==0)beamWarning(world,boss,c,(int)(c.warn-elapsed));
            return;
        }
        if(c.family==Family.RING_WAVES){
            if(elapsed<c.warn+c.active){
                while(c.wave<LastSealClock.RING_COUNT && now>=c.nextWave){
                    c.nextWave+=LastSealClock.RING_PERIOD;c.wave++;c.waveStart=now;c.hit.clear();
                    service.bossEffect(Protocol.Fx.FRONT,c.root.x,c.root.y+.4,c.root.z,service.bossArena().radius(),c.wave*1.08,0,0x9B5EFF,LastSealClock.RING_PERIOD,"guardian_ring_wave");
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
                        ||!c.carriers.getFirst().hasLineOfSight(target)
                        ||Math.abs(target.getY()-c.root.y)>2 ||target.position().subtract(c.root).horizontalDistance()>2.35){
                    recoverGrab(c);return;
                }
                c.held=true;c.heldPlayer=target.getUUID();c.holdStart=now;c.holdEnd=now+LastSealClock.HOLD;
                c.hit.remove(target.getUUID());
                c.carriers.getFirst().gripStage(1);
                service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.ANVIL_LAND,1.4f,.55f);
                return;
            }
            recoverGrab(c);return;
        }
        if(elapsed<c.warn+c.active){
            if(elapsed==c.warn || c.family==Family.SWEEP360){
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
        int age=(int)(service.bossTick()-c.start)-c.warn+1;
        double reach=Math.min(18,service.bossArena().radius()*.65);
        if(age==1){
            service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.RAVAGER_ATTACK,1.5f,.65f);
            service.bossEffect(Protocol.Fx.SWEEP,c.root.x,c.root.y+.7,c.root.z,reach,0,0,0x9B5EFF,c.active,"guardian_sweep");
        }
        var boss=service.bossMob();
        for(var p:service.bossPlayers()){
            var d=p.position().subtract(c.root);
            if(me.copimine.fabric.GuardianArc.intersects(d.x,d.z,d.y,0,reach,age)
                    && service.bossClear(boss,c.root.add(0,.65,0),p.position().add(0,.65,0))
                    && !c.hit.contains(p.getUUID()) && service.bossDamage(p,boss,12)){
                c.hit.add(p.getUUID());
                p.push(0,.35,0);p.syncVelocity=true;
            }
        }
    }

    private void eruption(Cast c){
        service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.WARDEN_SONIC_BOOM,1.4f,.65f);
        service.bossEffect(Protocol.Fx.GEYSER,c.root.x,c.root.y,c.root.z,2.5,6,0,0xD36BFF,30,"guardian_eruption");
        for(var p:service.bossPlayers()){
            if(Math.abs(p.getX()-c.root.x)<=2.5 && Math.abs(p.getZ()-c.root.z)<=2.5 && Math.abs(p.getY()-c.root.y)<3
                    && service.bossClear(service.bossMob(),c.root.add(0,.45,0),p.position().add(0,.45,0))
                    && !c.hit.contains(p.getUUID()) && service.bossDamage(p,service.bossMob(),11)){
                c.hit.add(p.getUUID());
                p.syncVelocity=true;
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
                if(p.position().distanceToSqr(root)<12.25
                        && service.bossClear(tentacle,root.add(0,.45,0),p.position().add(0,.45,0))
                        && !c.hit.contains(p.getUUID()) && service.bossDamage(p,service.bossMob(),10)){
                    c.hit.add(p.getUUID());
                    p.syncVelocity=true;
                    p.push(0,.35,0);
                }
            }
        }
    }

    private void tickRingWave(ServerLevel world,Cast c,long now){
        int waveAge=(int)Math.max(0,now-c.waveStart);
        double radius=(waveAge+1)*service.bossArena().radius()/(double)LastSealClock.RING_PERIOD;
        for(var p:service.bossPlayers()){
            double d=Math.hypot(p.getX()-c.root.x,p.getZ()-c.root.z);
            if(GuardianDirector.gap(Math.atan2(p.getZ()-c.root.z,p.getX()-c.root.x),c.wave*1.08))continue;
            if(d>=radius-service.bossArena().radius()/(double)LastSealClock.RING_PERIOD-.45 && d<=radius+.45){
                double feet=p.getY()-service.bossGround(p.getX(),p.getZ());
                if(feet<-.2 || feet>=1.1)continue;
                if(!c.hit.contains(p.getUUID())
                        && service.bossClear(service.bossMob(),c.root.add(0,.5,0),p.position().add(0,.5,0))
                        && service.bossDamage(p,service.bossMob(),9)){
                    c.hit.add(p.getUUID());
                    p.push(0,.4,0);p.syncVelocity=true;
                }
            }
        }
    }
    private void tickBeam(ServerLevel world,RiftMobs.Guardian boss,Cast c){
        // The beam remains a finite committed world-space attack even if the
        // bait leaves. The same muzzle and facing are used in both stages.
        var origin=beamOrigin(c);
        var stop=beamEnd(world,boss,origin,c.direction);
        var axis=stop.subtract(origin);
        long now=service.bossTick();
        if(axis.lengthSqr()>=.01)for(var p:service.bossPlayers()){
            var rel=p.position().add(0,1,0).subtract(origin);
            double t=rel.dot(axis)/axis.lengthSqr();
            if(t<0||t>1||rel.subtract(axis.scale(t)).lengthSqr()>2.89)continue;
            long last=c.beamHits.getOrDefault(p.getUUID(),-1_000_000L);
            if(now-last<LastSealClock.BEAM_HIT_GAP)continue;
            if(!service.bossClear(boss,origin,p.position().add(0,1,0)))continue;
            if(service.bossDamage(p,boss,8))c.beamHits.put(p.getUUID(),now);
        }
        if(!c.beamStarted){
            c.beamStarted=true;
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.WARDEN_SONIC_BOOM,1.25f,.76f);
        }
        long age=now-c.start-c.warn;
        if(age%4==0){
            service.bossEffect(Protocol.Fx.BEAM,origin.x,origin.y,origin.z,stop.x,stop.y,stop.z,
                    0xB89AF0,(int)Math.min(5,c.active-age),"guardian_beam_live");
        }
        if(age>0 && age%80==0)
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.BEACON_AMBIENT,1,.72f);
    }

    private Vec3 beamOrigin(Cast c){
        return c.root.add(0,2.55,0).add(c.direction.multiply(.78,0,.78));
    }

    private void beamWarning(ServerLevel world,RiftMobs.Guardian boss,Cast c,int remaining){
        var origin=beamOrigin(c);
        var stop=beamEnd(world,boss,origin,c.direction);
        if(c.warningEnd!=null && c.warningEnd.distanceToSqr(stop)<.0001)return;
        c.warningEnd=stop;
        service.bossEffect(Protocol.Fx.BEAM,origin.x,origin.y,origin.z,stop.x,stop.y,stop.z,
                0xC7B3FF,remaining,"guardian_seal_beam_warn");
    }

    private Vec3 beamEnd(ServerLevel world,RiftMobs.Guardian boss,Vec3 origin,Vec3 direction){
        var aim=LateGuardianGeometry.arenaEnd(origin,direction,service.bossArena(),64);
        return world.clip(new net.minecraft.world.level.ClipContext(origin,aim,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
    }

    private void tickHeld(ServerLevel world,RiftMobs.Guardian boss,Cast c,long now){
        var p=service.bossPlayer(c.heldPlayer);
        if(p==null||!service.bossParticipant(p)||!p.isAlive()||p.isSpectator()
                ||now>=c.holdEnd+40){
            recoverGrab(c);return;
        }
        if(now<c.holdEnd){
            int travel=LastSealClock.HOLD-LastSealClock.THROW_WINDUP;
            var arm=c.carriers.getFirst();
            if(now>=c.holdEnd-LastSealClock.THROW_WINDUP && arm.gripStage()!=3)arm.gripStage(3);
            var hook=c.root.add(me.copimine.fabric.KaguneGrip.hook(c.direction,(now-c.holdStart)/(double)travel));
            var delta=hook.subtract(p.position()).scale(.46);
            var step=delta.add(0,.06,0);
            if(delta.lengthSqr()>2.2 || !world.noCollision(p,p.getBoundingBox().expandTowards(step))){
                recoverGrab(c);return;
            }
            p.setDeltaMovement(step);p.resetFallDistance();p.syncVelocity=true;
            return;
        }
        recoverGrab(c,throwHeld(c,p,boss));
    }

    private boolean throwHeld(Cast c,ServerPlayer p,RiftMobs.Guardian boss){
        var dir=new Vec3(p.getX()-boss.getX(),0,p.getZ()-boss.getZ());
        if(dir.lengthSqr()<.01)dir=c.direction;
        if(dir.lengthSqr()<.01)dir=new Vec3(1,0,0);
        dir=dir.normalize();
        var world=p.level();
        var area=service.bossArena();
        for(double speed:new double[]{2.7,2.3,1.9,1.55,1.2,.9,.65}){
            var v=dir.scale(speed).add(0,.72,0);
            var offset=Vec3.ZERO;
            boolean safe=false;
            for(int i=0;i<24;i++){
                var box=p.getBoundingBox().move(offset);
                var next=p.position().add(offset).add(v);
                if(!world.hasChunkAt(net.minecraft.core.BlockPos.containing(next))
                    || area.distanceSqr(next.x,next.z)>Math.pow(area.radius()-2,2)
                    || !world.getWorldBorder().isWithinBounds(box.expandTowards(v))
                    || world.containsAnyLiquid(box.expandTowards(v)))break;
                if(!world.noCollision(p,box.expandTowards(v))){
                    var impact=next.subtract(p.position()).horizontalDistance();
                    safe=v.y<0 && impact>=4 && impact<=26
                        && world.noCollision(p,box.expandTowards(v.x,0,v.z))
                        && !world.noCollision(p,box.move(v.x,0,v.z).expandTowards(0,v.y,0));
                    break;
                }
                offset=offset.add(v);v=new Vec3(v.x*.91,(v.y-.08)*.98,v.z*.91);
            }
            if(!safe)continue;
            if(!service.bossDamage(p,boss,12))return false;
            p.setDeltaMovement(dir.scale(speed).add(0,.72,0));p.resetFallDistance();p.syncVelocity=true;
            c.held=false;c.heldPlayer=null;
            break;
        }
        if(c.held)return false;
        service.bossSound(p.getX(),p.getY(),p.getZ(),SoundEvents.RAVAGER_ATTACK,1.5f,.7f);
        service.bossEffect(Protocol.Fx.SLASH,p.getX(),p.getY()+1,p.getZ(),1,0,0,0xD36BFF,20,"throw");
        return true;
    }

    private void releaseHeld(Cast c){
        if(c.heldPlayer==null)return;
        var p=service.bossPlayer(c.heldPlayer);
        if(p!=null && p.level()==service.bossWorld() && p.isAlive()){
            p.setDeltaMovement(0,Math.min(0,p.getDeltaMovement().y),0);p.resetFallDistance();p.syncVelocity=true;
        }
        c.held=false;c.heldPlayer=null;
    }

    private void recoverGrab(Cast c){recoverGrab(c,false);}
    private void recoverGrab(Cast c,boolean thrown){
        boolean wasHeld=c.held;
        releaseHeld(c);
        int stage=thrown?4:wasHeld?2:5;
        for(var t:c.carriers)if(t!=null && t.isAlive())t.gripStage(stage);
        c.grabRecoveryEnd=service.bossTick()+c.recover;
        service.checkpointSeal();
    }

    private void finish(Cast c){
        releaseHeld(c);
        for(var t:c.carriers)if(t!=null)t.discard();
        c.carriers.clear();
        var boss=service.bossMob();
        if(boss!=null){
            boss.cast(0,0);
            service.bossEffect(Protocol.Fx.ARC,boss.getX(),boss.getY(),boss.getZ(),0,0,0,0,0,"guardian_clear");
        }
        cast=null;
        nextReady=service.bossTick()+HEAVY_GAP;
        service.checkpointSeal();
    }

    void opening(){
        // A shield kill buys an immediate clean window. A committed 20-second
        // beam is intentionally not clipped; its fixed lane leaves the flank open.
        if(cast!=null && cast.family!=Family.BEAM)finish(cast);
    }

    void snapshot(Map<String,Long> out){
        long now=service.bossTick();
        out.clear();
        for(var f:Family.values())out.put(f.name(),Math.max(0,ready.getOrDefault(f,now)-now));
        out.put("cursor",(long)cursor);
        out.put("gap",Math.max(0,nextReady-now));
        if(cast!=null){
            long end=cast.held?cast.holdEnd:cast.start+cast.warn+
                    (cast.family==Family.GRAB_THROW?LastSealClock.HOLD:cast.active);
            long safeUntil=cast.grabRecoveryEnd>0?cast.grabRecoveryEnd:end+cast.recover;
            out.put("active."+cast.family.name(),Math.max(0,safeUntil-now));
        }
    }
    void restore(Map<String,Long> in){
        if(in.isEmpty())return;
        long now=service.bossTick();
        cursor=(int)Math.floorMod(in.getOrDefault("cursor",0L),Family.values().length);
        long interrupted=-1;
        // An interrupted contact/throw is never replayed. Keep its saved slot until recovery.
        for(var f:Family.values()){
            if(in.containsKey(f.name()))ready.put(f,now+LastSealClock.ticks(in.get(f.name())));
            interrupted=Math.max(interrupted,in.getOrDefault("active."+f.name(),-1L));
        }
        nextReady=now+LastSealClock.resumeGap(in.getOrDefault("gap",in.getOrDefault("next",0L)),interrupted);
    }

    /** Safe cleanup for phase change, boss death, abort and server shutdown. */
    public void cleanup(){
        if(cast!=null){
            releaseHeld(cast);
            for(var t:cast.carriers)if(t!=null)t.discard();
            cast.carriers.clear();
        }
        cast=null;ready.clear();cursor=0;nextReady=service.bossTick()+30;lastGrabTarget=null;lastGrabTick=-1_000_000L;
        ready.put(Family.BEAM,service.bossTick()+240);
        var boss=service.bossMob();
        if(boss!=null)boss.cast(0,0);
    }

    /** Durable relative cooldowns; the boss tick restarts at zero after a cold boot. */
    public String snapshot(){
        var values=new LinkedHashMap<String,Long>();
        snapshot(values);
        var parts=new ArrayList<String>();
        values.forEach((key,value)->parts.add(key+"="+value));
        return String.join(",",parts);
    }

    /** Legacy "next" and "cursor" records remain readable. */
    public void restore(String snapshot){
        if(snapshot==null||snapshot.isBlank())return;
        var values=new HashMap<String,Long>();
        for(var part:snapshot.split(",")){
            int eq=part.indexOf('=');
            if(eq<=0)continue;
            try{values.put(part.substring(0,eq),Long.parseLong(part.substring(eq+1)));}
            catch(NumberFormatException ignored){}
        }
        restore(values);
    }
}
