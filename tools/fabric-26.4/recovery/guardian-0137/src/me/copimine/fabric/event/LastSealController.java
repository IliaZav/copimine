package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SealSpellShape;
import me.copimine.client.GuardianChestSocket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import me.copimine.fabric.RiftMobs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Native mobile Last Seal controller.
 *
 * <p>The grounded four-form Guardian has no shield/root layer. This slot
 * owns only finite heavy casts and their temporary Kagune. On all other
 * ticks the ordinary actor closes distance or executes a melee strike.
 */
public final class LastSealController {
    public enum Family {
        SWEEP360(320), GRAB_THROW(600), ERUPTION(360), RING_WAVES(900), SCATTER(360), BEAM(SealSpellShape.BEAM_COOLDOWN);
        public final int cooldown;
        Family(int cooldown){this.cooldown=cooldown;}
    }

    private final RiftService service;
    private final SealBattleTempo.Focus pressure=new SealBattleTempo.Focus();
    private SealBattleTempo.Stage tempo=SealBattleTempo.Stage.SET;
    private final Map<Family,Long> ready=new EnumMap<>(Family.class);
    private Cast cast;
    private long nextReady;
    private int cursor;
    private boolean combatOpened;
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
        boolean held,beamStarted,contact,miss,thrown;
        Vec3 warningEnd,warningFrom,beamAnchor;
        double ringAxis,beamYaw,beamReach;
        UUID airbornePlayer;
        long airborneStart,airborneUntil;
        UUID heldPlayer;
        long holdStart;
        long holdEnd;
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

    /** Returns true only for the one committed heavy slot. Ordinary combat runs on a false result. */
    public boolean tick(ServerLevel world,RiftMobs.Guardian boss){
        var profile=SealBattleTempo.stage(boss.getHealth(),boss.getMaxHealth());
        if(profile.ordinal()>tempo.ordinal())tempo=profile;
        if(cast!=null){advance(world,boss);return true;}

        long now=service.bossTick();
        if(!combatOpened){
            // The official 272t reveal is not part of this first combat cooldown.
            combatOpened=true;
            ready.merge(Family.BEAM,now+240,Math::max);
        }
        // Keep enough stance history before the next spend, without scanning
        // during the early part of a successful/failed recovery.
        if(now<nextReady-LastSealClock.STANCE_LOOKAHEAD || now%4!=0)return false;
        var party=new ArrayList<>(service.bossPlayers());
        party.removeIf(p->Math.abs(p.getY()-boss.getY())>6);
        party.sort(Comparator.comparingDouble((ServerPlayer p)->horizontal(boss,p)).thenComparing(ServerPlayer::getUUID));
        // At most the approved roster size in traces, and only on a four-tick
        // think step. One unseen player does not suppress casting at everyone.
        if(party.size()>20)party.subList(20,party.size()).clear();
        party.removeIf(p->!boss.hasLineOfSight(p));
        if(party.isEmpty()){pressure.reset();return false;}
        var seen=new HashSet<UUID>();
        var candidates=new ArrayList<Threat>(party.size());
        int nearby=0;
        for(var p:party)if(horizontal(boss,p)<=5.2)nearby++;
        for(var target:party){
            var lane=SealBattleTempo.lane(horizontal(boss,target));
            seen.add(target.getUUID());
            if(pressure.observe(target.getUUID(),lane,now)>=tempo.dwell(lane,nearby))
                candidates.add(new Threat(target,lane));
        }
        pressure.retain(seen);
        if(now<nextReady)return false;

        // A failed terrain candidate costs only that family's short retry.
        // Another established lane can use the same free slot this tick.
        var attempted=EnumSet.noneOf(Family.class);
        for(var candidate:candidates){
            var order=SealBattleTempo.order(candidate.lane(),nearby);
            for(int i=0;i<order.size();i++){
                int index=Math.floorMod(cursor+i,order.size());
                var family=order.get(index);
                if(!ready(family,now)||!eligible(family,candidate.target(),boss)||!attempted.add(family))continue;
                if(begin(world,boss,candidate.target(),family)){
                    cursor=index+1;
                    // Store the selected cursor, not the pre-attempt cursor.
                    service.checkpointSeal();
                    return true;
                }
            }
        }
        if(!attempted.isEmpty())nextReady=now+LastSealClock.INVALID_ATTEMPT_GAP;
        return false;
    }

    private record Threat(ServerPlayer target,SealBattleTempo.Lane lane) {}

    private static double horizontal(RiftMobs.Guardian boss,ServerPlayer target){
        return Math.hypot(target.getX()-boss.getX(),target.getZ()-boss.getZ());
    }

    private boolean eligible(Family family,ServerPlayer target,RiftMobs.Guardian boss){
        long now=service.bossTick();
        double distance=horizontal(boss,target);
        if(!SealBattleTempo.inRange(family,distance,sweepReach()))return false;
        return family!=Family.GRAB_THROW ||
                (Double.isFinite(service.bossHazardFloor(target.getX(),target.getZ(),target.getY()))
                 && (!target.getUUID().equals(lastGrabTarget) || now-lastGrabTick>=Family.GRAB_THROW.cooldown));
    }

    private boolean ready(Family family,long now){
        return now>=ready.getOrDefault(family,0L);
    }

    private boolean begin(ServerLevel world,RiftMobs.Guardian boss,ServerPlayer target,Family family){
        var next=new Cast();
        next.family=family;next.start=service.bossTick();next.target=target.getUUID();
        switch(family){
            case SWEEP360->{next.warn=me.copimine.fabric.GuardianArc.WARNING;next.active=me.copimine.fabric.GuardianArc.TICKS;
                next.recover=me.copimine.fabric.GuardianArc.RECOVERY;
                double ground=service.bossHazardFloor(boss.getX(),boss.getZ(),boss.getY());
                if(!Double.isFinite(ground)||Math.abs(ground-boss.getY())>.32)return retry(next);
                next.root=new Vec3(boss.getX(),ground,boss.getZ());
                next.carriers.add(carrier(world,next.root.x,next.root.y,next.root.z,20,0,sweepReach(),0));

            }
            case GRAB_THROW->{
                var ground=service.bossHazardFloor(target.getX(),target.getZ(),target.getY());
                if(!Double.isFinite(ground)){return retry(next);}
                next.warn=30;next.active=12;next.recover=48;
                next.root=new Vec3(target.getX(),ground,target.getZ());
                next.direction=target.position().subtract(boss.position()).multiply(1,0,1);
                if(next.direction.lengthSqr()<.01)next.direction=new Vec3(1,0,0);
                next.direction=next.direction.normalize();
                var hook=next.root.add(me.copimine.fabric.KaguneGrip.hook(next.direction,1));
                if(planThrow(world,target,boss,hook,next.direction)==null)return retry(next);
                next.carriers.add(carrier(world,next.root.x,next.root.y,next.root.z,21,0,next.direction.x,next.direction.z));

            }
            case ERUPTION->{
                next.warn=30;next.active=10;next.recover=20;
                next.root=groundAnchor(target,Math.sqrt(2)*SealSpellShape.ERUPTION_HALF);
                if(next.root==null){next.root=boss.position();return retry(next);}
                int n=Math.max(3,Math.min(6,service.bossPlayers().size()+1));
                for(int i=0;i<n;i++){
                    double a=Math.PI*2*i/n;
                    double x=next.root.x+Math.cos(a)*2.1,z=next.root.z+Math.sin(a)*2.1;
                    double y=service.bossHazardFloor(x,z,next.root.y);
                    if(Double.isFinite(y))next.carriers.add(carrier(world,x,y,z,22,i,0,0));
                }

            }
            case RING_WAVES->{
                next.warn=30;next.active=LastSealClock.RING_PERIOD*LastSealClock.RING_COUNT;next.recover=20;
                double cx=service.bossArena().x(),cz=service.bossArena().z();
                double ground=service.bossHazardFloor(cx,cz,service.bossGround(cx,cz));
                if(!Double.isFinite(ground))return retry(next);
                next.root=new Vec3(cx,ground,cz);
                next.ringAxis=ringAxis(world,next.root,target.position());
                if(!Double.isFinite(next.ringAxis)){return retry(next);}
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
                        if(service.bossArena().distanceSqr(x,z)>Math.pow(service.bossArena().radius()-SealSpellShape.SCATTER_RADIUS,2))continue;
                        double y=service.bossHazardFloor(x,z,bait.getY());
                        if(!Double.isFinite(y))continue;
                        var actor=carrier(world,x,y,z,23,index,0,0);
                        if(actor!=null){next.carriers.add(actor);break;}
                    }
                }

            }
            case BEAM->{
                next.warn=LastSealClock.BEAM_WARN;next.active=LastSealClock.BEAM_ACTIVE;next.recover=LastSealClock.BEAM_RECOVER;
                next.root=boss.position();
                var aim=target.position().add(0,1,0);
                var facing=aim.subtract(next.root);
                if(facing.horizontalDistanceSqr()<2.25){return retry(next);}
                next.beamYaw=Math.atan2(-facing.x,facing.z);
                var release=GuardianChestSocket.beam(next.root,next.beamYaw,next.warn,boss.tickCount+next.warn);
                next.beamAnchor=release;
                next.direction=aim.subtract(release).normalize();
                next.beamReach=beamEnd(world,boss,release,next.direction,64).subtract(release).dot(next.direction);
                if(next.beamReach<4.5)return retry(next);
            }
        }
        next.carriers.removeIf(java.util.Objects::isNull);
        if(next.carriers.isEmpty() && family!=Family.RING_WAVES && family!=Family.BEAM){
            return retry(next);
        }
        service.holdBoss(boss);
        if(family==Family.GRAB_THROW){lastGrabTarget=target.getUUID();lastGrabTick=service.bossTick();}
        int clip=switch(family){
            case SWEEP360->6;case GRAB_THROW->5;case ERUPTION->13;
            case RING_WAVES->14;case SCATTER->15;case BEAM->1;
        };
        boss.cast(clip,next.warn+(family==Family.GRAB_THROW?LastSealClock.HOLD:next.active)+next.recover);
        cast=next;
        warn(world,boss,next);
        // Before terminal completion, reserve the full possible cast plus cooldown
        // so interrupted restarts cannot retry the accepted effect immediately.
        int live=family==Family.GRAB_THROW?LastSealClock.HOLD:next.active;
        ready.put(family,next.start+next.warn+live+next.recover+family.cooldown);
        pressure.reset();
        return true;
    }

    private static String audioFamily(Family family){
        return switch(family){
            case SWEEP360->"swipe";case GRAB_THROW->"grip";case ERUPTION->"eruption";
            case RING_WAVES->"ring";case SCATTER->"scatter";case BEAM->"chest";
        };
    }

    private void cue(Cast c,String beat,Vec3 at,SoundEvent fallback,float volume,float pitch){
        String exact=audioFamily(c.family)+"_"+beat;
        var id=Identifier.fromNamespaceAndPath("copimine","end_rift/last_seal/"+exact);
        var sound=BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(fallback);
        service.bossSound(at.x,at.y,at.z,sound,volume,sound==fallback?pitch:1);
    }

    private void warn(ServerLevel world,RiftMobs.Guardian boss,Cast c){
        cue(c,"cast",c.root,SoundEvents.WARDEN_AMBIENT,1.05f,.64f);
        switch(c.family){
            case SWEEP360 -> spell(Protocol.Fx.ARC,c.root.add(0,.1,0),sweepReach(),0,Math.PI,0xAA80FF,c.warn,"guardian_sweep_warn");
            case GRAB_THROW -> spell(Protocol.Fx.ARC,c.root.add(0,.085,0),SealSpellShape.GRAB_RADIUS,
                    Math.atan2(c.direction.z,c.direction.x),0,0xD36BFF,c.warn,"guardian_grab_warn");
            case ERUPTION -> spell(Protocol.Fx.ARC,c.root.add(0,.085,0),SealSpellShape.ERUPTION_HALF,
                    SealSpellShape.ERUPTION_HEIGHT,0,0xE88B9F,c.warn,"guardian_eruption_box");
            case RING_WAVES -> spell(Protocol.Fx.ARC,c.root.add(0,.085,0),service.bossArena().radius(),
                    c.ringAxis,SealSpellShape.GAP_HALF,0x996EED,c.warn+c.active,"guardian_seal_ring_lane");
            case SCATTER -> {
                for(var t:c.carriers)spell(Protocol.Fx.ARC,t.position().add(0,.085,0),
                        SealSpellShape.SCATTER_RADIUS,t.variant(),Math.PI,0xBF7FFF,c.warn,"guardian_scatter_warn");
            }
            case BEAM -> beamWarning(world,boss,c,c.warn);
        }
    }

    private void spell(byte kind,Vec3 from,double a,double b,double c,int color,int ticks,String label){
        service.bossEffect(kind,from.x,from.y,from.z,a,b,c,color,ticks,label);
    }

    private void outcome(Cast c,boolean success,Vec3 at){
        if(success){
            if(c.contact)return;
            c.contact=true;
            cue(c,"contact",at,SoundEvents.ANVIL_LAND,1.04f,.78f);
            spell(Protocol.Fx.SLASH,at.add(0,.4,0),.9,0,0,0xFFF0E1,9,"guardian_seal_contact");
        }else{
            if(c.contact || c.miss)return;
            c.miss=true;
            cue(c,"miss",at,SoundEvents.AMETHYST_BLOCK_CHIME,.76f,.63f);
            spell(Protocol.Fx.DEBRIS,at.add(0,.35,0),1,0,0,0xA79EC6,9,"guardian_seal_miss");
        }
    }

    private double sweepReach(){return Math.min(6,service.bossArena().radius()*.65);}

    private Vec3 groundAnchor(ServerPlayer target,double margin){
        var arena=service.bossArena();
        var center=new Vec3(arena.x(),0,arena.z());
        var at=target.position().multiply(1,0,1);
        var radial=at.subtract(center);
        double reach=Math.max(1,arena.radius()-margin-.2);
        if(radial.horizontalDistanceSqr()>reach*reach)at=center.add(radial.normalize().scale(reach));
        double y=service.bossHazardFloor(at.x,at.z,target.getY());
        return Double.isFinite(y)?new Vec3(at.x,y,at.z):null;
    }

    private double ringAxis(ServerLevel world,Vec3 root,Vec3 target){
        var toward=target.subtract(root);
        double initial=Math.atan2(toward.z,toward.x);
        // Keep the first safe gap near the bait rather than selecting a default
        // compass direction. This same verified pair is held for all fronts.
        for(int i=0;i<16;i++){
            int spoke=(i+1)/2*(i%2==0?1:-1);
            double axis=initial+spoke*Math.PI/16;
            if(openPair(world,root,axis))return axis;
        }
        return Double.NaN;
    }

    private boolean openPair(ServerLevel world,Vec3 root,double axis){
        double radius=service.bossArena().radius();
        LastSealTerrain.Floor floor=(x,z,hint)->laneFloor(world,x,z,hint);
        return LastSealTerrain.openLane(root,radius,axis,floor)
                && LastSealTerrain.openLane(root,radius,axis+Math.PI,floor);
    }

    private double laneFloor(ServerLevel world,double x,double z,double near){
        double y=service.bossHazardFloor(x,z,near);
        if(!Double.isFinite(y))return Double.NaN;
        var body=new AABB(x-.32,y+.025,z-.32,x+.32,y+1.84,z+.32);
        var support=new AABB(x-.27,y-.07,z-.27,x+.27,y+.005,z+.27);
        if(!loaded(world,body) || !world.getWorldBorder().isWithinBounds(body) || world.containsAnyLiquid(body)
                || world.getBlockCollisions(null,body).iterator().hasNext()
                || !world.getBlockCollisions(null,support).iterator().hasNext())return Double.NaN;
        return y;
    }

    private static boolean loaded(ServerLevel world,AABB volume){
        return LastSealTerrain.loadedBox(volume,world::hasChunk);
    }

    private boolean retry(Cast next){
        // No real anchor: keep walking and advance the queue. Do not book a
        // pretend warning/recovery slot or swallow this tick's normal melee.
        for(var t:next.carriers)if(t!=null)t.discard();
        next.carriers.clear();
        ready.put(next.family,next.start+LastSealClock.INVALID_ANCHOR_BACKOFF);
        return false;
    }

    private RiftMobs.Tentacle carrier(ServerLevel world,double x,double y,double z,int role,int variant,double dx,double dz){
        if(!Double.isFinite(y))return null;
        var bounds=RiftMobs.TENTACLE.getSpawnAABB(x,y,z).setMaxY(y+1.6);
        if(!loaded(world,bounds) || service.bossArena().distanceSqr(x,z)>Math.pow(service.bossArena().radius()-1,2)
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
        tickThrowLease(world,c,now);
        if(c.family==Family.GRAB_THROW && c.grabRecoveryEnd>0){
            if(now>=c.grabRecoveryEnd)finish(c);
            return;
        }
        if(c.family==Family.GRAB_THROW && c.carriers.stream().noneMatch(t->t.isAlive())){
            recoverGrab(c);return;
        }
        service.holdBoss(boss);
        if(c.family==Family.BEAM){
            // The bait owns the warning, not the released world-space ray.
            // Never hand the active aim to another player after a departure.
            if(!c.beamStarted){
                var target=service.bossPlayer(c.target);
                if(target==null || target.level()!=world || !target.isAlive() || target.isSpectator()
                        || !service.bossParticipant(target)){
                    if(!c.contact)outcome(c,false,c.root);
                    finish(c);
                    return;
                }
            }
            float yaw=(float)Math.toDegrees(c.beamYaw);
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
        if(c.family!=Family.GRAB_THROW && moment==LastSealClock.Moment.RECOVERY){
            if(!c.contact)outcome(c,false,c.root);
            return;
        }
        if(moment==LastSealClock.Moment.WARNING){
            if(c.family==Family.BEAM && elapsed%4==0){
                beamWarning(world,boss,c,(int)(c.warn-elapsed));
                if(c.beamReach<4.5){
                    outcome(c,false,c.root);
                    finish(c);
                }
            }
            return;
        }
        if(c.family==Family.RING_WAVES){
            int liveAge=(int)(elapsed-c.warn);
            int wave=1+liveAge/LastSealClock.RING_PERIOD;
            int local=liveAge%LastSealClock.RING_PERIOD;
            if(wave>c.wave){
                // Arena fracture or foreign terrain changes can revoke a
                // corridor. Cancel rather than moving its announced sectors.
                if(!openPair(world,c.root,c.ringAxis)){
                    if(!c.contact)outcome(c,false,c.root);
                    finish(c);
                    return;
                }
                c.wave=wave; // One accepted direct hit per player per entire cast.
                int color=switch(wave){case 1->0xAA7DFF;case 2->0xCC84FF;default->0xEEADFA;};
                spell(Protocol.Fx.FRONT,c.root.add(0,.1,0),service.bossArena().radius(),c.ringAxis,wave,
                        color,LastSealClock.RING_PERIOD,"guardian_ring_wave");
                service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.WARDEN_SONIC_CHARGE,.72f,.60f+.1f*wave);
            }
            tickRingWave(c,local);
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
                if(target==null||target.level()!=world||!service.bossParticipant(target)||!target.isAlive()||target.isSpectator()
                        ||!canBurst(c.root)||!c.carriers.getFirst().hasLineOfSight(target)
                        ||!SealSpellShape.grab(target.position().subtract(c.root))){
                    recoverGrab(c);return;
                }
                c.held=true;c.heldPlayer=target.getUUID();c.holdStart=now;c.holdEnd=now+LastSealClock.HOLD;
                c.hit.remove(target.getUUID());
                c.carriers.getFirst().gripStage(1);
                outcome(c,true,c.root);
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
        double reach=sweepReach();
        if(age==1){
            service.bossSound(c.root.x,c.root.y,c.root.z,SoundEvents.RAVAGER_ATTACK,.68f,.65f);
            service.bossEffect(Protocol.Fx.SWEEP,c.root.x,c.root.y+.7,c.root.z,reach,0,0,0x9B5EFF,c.active,"guardian_sweep");
        }
        var boss=service.bossMob();
        for(var p:service.bossPlayers()){
            var d=p.position().subtract(c.root);
            if(me.copimine.fabric.GuardianArc.intersects(d.x,d.z,d.y,0,reach,age)
                    && service.bossClear(boss,c.root.add(0,.65,0),p.position().add(0,.65,0))
                    && !c.hit.contains(p.getUUID()) && service.bossDamage(p,boss,12)){
                c.hit.add(p.getUUID());outcome(c,true,p.position());
                p.push(0,.35,0);p.syncVelocity=true;
            }
        }
    }

    private boolean canBurst(Vec3 root){
        double y=service.bossHazardFloor(root.x,root.z,root.y);
        return Double.isFinite(y)&&Math.abs(root.y-y)<.26;
    }
    private void eruption(Cast c){
        if(!canBurst(c.root))return;
        spell(Protocol.Fx.GEYSER,c.root,SealSpellShape.ERUPTION_HALF,SealSpellShape.ERUPTION_HEIGHT,
                0,0xEE91A9,18,"guardian_eruption");
        for(var p:service.bossPlayers()){
            if(SealSpellShape.eruption(p.position().subtract(c.root))
                    && service.bossClear(service.bossMob(),c.root.add(0,.45,0),p.position().add(0,.45,0))
                    && !c.hit.contains(p.getUUID()) && service.bossDamage(p,service.bossMob(),11)){
                c.hit.add(p.getUUID());outcome(c,true,c.root);
                p.syncVelocity=true;
                p.push(Math.signum(p.getX()-c.root.x)*.35,.55,Math.signum(p.getZ()-c.root.z)*.35);
            }
        }
    }

    private void scatter(Cast c){
        for(var tentacle:c.carriers){
            if(tentacle==null || !tentacle.isAlive())continue;
            var root=tentacle.position();
            if(!canBurst(root))continue;
            spell(Protocol.Fx.ARC,root.add(0,.06,0),SealSpellShape.SCATTER_RADIUS,tentacle.variant(),Math.PI,
                    0xC186FD,15,"guardian_scatter_live");
            for(var p:service.bossPlayers()){
                if(SealSpellShape.scatter(p.position().subtract(root))
                        && service.bossClear(tentacle,root.add(0,.45,0),p.position().add(0,.45,0))
                        && !c.hit.contains(p.getUUID()) && service.bossDamage(p,service.bossMob(),10)){
                    c.hit.add(p.getUUID());outcome(c,true,root);
                    p.syncVelocity=true;p.push(0,.35,0);
                }
            }
        }
    }

    private void tickRingWave(Cast c,int local){
        for(var p:service.bossPlayers()){
            var offset=p.position().subtract(c.root);
            if(SealSpellShape.safeLane(Math.atan2(offset.z,offset.x),c.ringAxis) || c.hit.contains(p.getUUID()))continue;
            var band=SealSpellShape.ringBand(service.bossArena().radius(),local);
            double distance=offset.horizontalDistance();
            if(distance<band.inner() || distance>band.outer())continue;
            double floor=service.bossHazardFloor(p.getX(),p.getZ(),p.getY());
            if(!LastSealTerrain.sameRingDeck(c.root.y,floor) ||
                    !SealSpellShape.ringContact(service.bossArena().radius(),c.ringAxis,distance,p.getY()-floor,
                        Math.atan2(offset.z,offset.x),local))continue;
            if(service.bossClear(service.bossMob(),c.root.add(0,.5,0),p.position().add(0,.5,0))
                    && service.bossDamage(p,service.bossMob(),9)){
                c.hit.add(p.getUUID());outcome(c,true,p.position());
                p.push(0,.4,0);p.syncVelocity=true;
            }
        }
    }
    private void tickBeam(ServerLevel world,RiftMobs.Guardian boss,Cast c){
        var present=service.bossPlayers();
        if(present.isEmpty()){
            // Official wipes are handled by RiftService. A completely empty
            // arena after disconnects also must not retain an abandoned beam.
            finish(c);
            return;
        }
        var origin=beamOrigin(boss,c);
        var stop=beamStop(world,boss,c,origin);
        long now=service.bossTick();
        for(var p:present){
            var sample=p.position().add(0,1,0);
            if(!SealSpellShape.beamContact(origin,stop,sample))continue;
            long last=c.beamHits.getOrDefault(p.getUUID(),-1_000_000L);
            if(now-last<LastSealClock.BEAM_HIT_GAP || !service.bossClear(boss,origin,sample))continue;
            if(service.bossDamage(p,boss,8)){c.beamHits.put(p.getUUID(),now);outcome(c,true,p.position());}
        }
        if(!c.beamStarted){
            c.beamStarted=true;
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.WARDEN_SONIC_BOOM,.92f,.76f);
        }
        long age=now-c.start-c.warn;
        if(age%4==0)spell(Protocol.Fx.BEAM,origin,stop.x,stop.y,stop.z,
                0xB89AF0,(int)Math.min(5,c.active-age),"guardian_beam_live");
        if(age>0 && age%80==0)
            cue(c,"sustain",origin,SoundEvents.WARDEN_HEARTBEAT,.62f,.72f);
    }

    private Vec3 beamOrigin(RiftMobs.Guardian boss,Cast c){
        return GuardianChestSocket.beam(boss.position(),c.beamYaw,service.bossTick()-c.start,boss.tickCount);
    }

    private void beamWarning(ServerLevel world,RiftMobs.Guardian boss,Cast c,int remaining){
        var origin=beamOrigin(boss,c);
        var stop=beamStop(world,boss,c,origin);
        // Once warned, a further wall may shorten the ray; removing one
        // never opens a previously unannounced line during this cast.
        c.beamReach=LastSealTerrain.beamLimit(c.beamReach,stop.subtract(c.beamAnchor).dot(c.direction));
        if(c.warningEnd!=null && c.warningEnd.distanceToSqr(stop)<.0006
                && c.warningFrom.distanceToSqr(origin)<.0006)return;
        c.warningFrom=origin;c.warningEnd=stop;
        spell(Protocol.Fx.BEAM,origin,stop.x,stop.y,stop.z,0xC7B3FF,remaining,"guardian_seal_beam_warn");
    }

    private Vec3 beamStop(ServerLevel world,RiftMobs.Guardian boss,Cast c,Vec3 currentSocket){
        double advance=currentSocket.subtract(c.beamAnchor).dot(c.direction);
        double reach=LastSealTerrain.beamFromOrigin(c.beamReach,advance);
        return beamEnd(world,boss,currentSocket,c.direction,reach);
    }

    private Vec3 beamEnd(ServerLevel world,RiftMobs.Guardian boss,Vec3 origin,Vec3 direction,double reach){
        if(reach<.1)return origin;
        var aim=LateGuardianGeometry.arenaEnd(origin,direction,service.bossArena(),reach);
        if(!LastSealTerrain.loadedLine(origin,aim,world::hasChunk))return origin;
        return world.clip(new net.minecraft.world.level.ClipContext(origin,aim,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
    }

    private void tickHeld(ServerLevel world,RiftMobs.Guardian boss,Cast c,long now){
        var p=service.bossPlayer(c.heldPlayer);
        if(p==null||p.level()!=world||!service.bossParticipant(p)||!p.isAlive()||p.isSpectator()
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
            var swept=p.getBoundingBox().expandTowards(step);
            if(delta.lengthSqr()>2.2 || !throwVolume(world,swept) || !world.noCollision(p,swept)){
                recoverGrab(c);return;
            }
            p.setDeltaMovement(step);p.resetFallDistance();p.syncVelocity=true;
            return;
        }
        recoverGrab(c,throwHeld(c,p,boss));
    }

    private boolean throwVolume(ServerLevel world,AABB volume){
        var area=service.bossArena();
        double edge=Math.pow(Math.max(0,area.radius()-1.15),2);
        return area.distanceSqr(volume.minX,volume.minZ)<=edge
                && area.distanceSqr(volume.minX,volume.maxZ)<=edge
                && area.distanceSqr(volume.maxX,volume.minZ)<=edge
                && area.distanceSqr(volume.maxX,volume.maxZ)<=edge
                && loaded(world,volume) && world.getWorldBorder().isWithinBounds(volume)
                && !world.containsAnyLiquid(volume);
    }

    private LastSealTerrain.ThrowPlan planThrow(ServerLevel world,ServerPlayer p,RiftMobs.Guardian boss,
                                                 Vec3 start,Vec3 fallback){
        var outward=start.subtract(boss.position()).multiply(1,0,1);
        if(outward.horizontalDistanceSqr()<.01)outward=fallback;
        // A crouching target can stand after release; certify the whole
        // standing volume before any control or release damage begins.
        var standing=p.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(start);
        return LastSealTerrain.bestThrow(start,standing,outward,new LastSealTerrain.ThrowSpace(){
            public boolean available(AABB volume){return throwVolume(world,volume);}
            public boolean free(AABB volume){return world.noCollision(p,volume);}
            public double landing(double x,double z,double belowY,double aboveY){
                var surface=service.bossHazardFloor(x,z,aboveY);
                if(!Double.isFinite(surface)||surface<belowY-.08||surface>aboveY+.03)return Double.NaN;
                for(double dx:new double[]{-.22,.22})for(double dz:new double[]{-.22,.22}){
                    var corner=service.bossHazardFloor(x+dx,z+dz,surface);
                    if(!Double.isFinite(corner)||Math.abs(corner-surface)>.15)return Double.NaN;
                }
                return surface;
            }
        });
    }

    private boolean throwHeld(Cast c,ServerPlayer p,RiftMobs.Guardian boss){
        var launch=planThrow(p.level(),p,boss,p.position(),c.direction);
        if(launch==null || !service.bossDamage(p,boss,12))return false;
        var velocity=launch.velocity();
        p.setDeltaMovement(velocity);p.resetFallDistance();p.syncVelocity=true;
        c.airbornePlayer=p.getUUID();c.airborneStart=service.bossTick();c.airborneUntil=c.airborneStart+launch.ticks()+5;
        spell(Protocol.Fx.PROJECTILE,p.position().add(0,.84,0),velocity.x,velocity.y,velocity.z,
                0xD687FF,Math.max(3,launch.ticks()-1),"guardian_seal_throw");
        c.held=false;c.heldPlayer=null;
        cue(c,"throw",p.position(),SoundEvents.RAVAGER_ATTACK,1.08f,.7f);
        service.bossEffect(Protocol.Fx.SLASH,p.getX(),p.getY()+1,p.getZ(),1,0,0,0xD36BFF,20,"throw");
        return true;
    }

    private void tickThrowLease(ServerLevel world,Cast c,long now){
        if(c.airbornePlayer==null)return;
        var p=service.bossPlayer(c.airbornePlayer);
        if(p==null || p.level()!=world || !p.isAlive() || p.isSpectator() || !service.bossParticipant(p)
                || now>=c.airborneUntil || (now-c.airborneStart>2 && p.onGround())){
            c.airbornePlayer=null;
            return;
        }
        // The accepted throw already took HP. Prevent only the remaining
        // ballistic fall while this same short-lived cast still owns it.
        p.resetFallDistance();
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
        c.thrown=thrown;
        releaseHeld(c);
        int stage=thrown?4:wasHeld?2:5;
        if(!thrown){
            if(!c.contact)outcome(c,false,c.root);
            else cue(c,"miss",c.root,SoundEvents.AMETHYST_BLOCK_CHIME,.68f,.63f);
        }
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
        long now=service.bossTick();
        ready.put(c.family,now+c.family.cooldown);
        nextReady=now+tempo.gap(!LastSealClock.won(c.family,c.contact,c.thrown));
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
        out.put("tempo",(long)tempo.ordinal());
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
        combatOpened=in.containsKey(Family.BEAM.name());
        cursor=(int)Math.floorMod(in.getOrDefault("cursor",0L),Family.values().length);
        tempo=SealBattleTempo.Stage.values()[(int)Math.clamp(in.getOrDefault("tempo",0L),0L,
                SealBattleTempo.Stage.values().length-1L)];
        pressure.reset();
        long interrupted=-1;
        // An interrupted contact/throw is never replayed. Keep its saved slot until recovery.
        for(var f:Family.values()){
            if(in.containsKey(f.name()))ready.put(f,now+LastSealClock.ticks(in.get(f.name())));
            long active=in.getOrDefault("active."+f.name(),-1L);
            if(active>=0)ready.merge(f,now+LastSealClock.ticks(active)+f.cooldown,Math::max);
            interrupted=Math.max(interrupted,active);
        }
        nextReady=now+LastSealClock.resumeGap(in.getOrDefault("gap",in.getOrDefault("next",0L)),interrupted,tempo.gap(true));
    }

    /** Safe cleanup for phase change, boss death, abort and server shutdown. */
    public void cleanup(){
        if(cast!=null){
            releaseHeld(cast);
            for(var t:cast.carriers)if(t!=null)t.discard();
            cast.carriers.clear();
        }
        cast=null;ready.clear();cursor=0;nextReady=service.bossTick()+30;lastGrabTarget=null;lastGrabTick=-1_000_000L;
        tempo=SealBattleTempo.Stage.SET;pressure.reset();combatOpened=false;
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
