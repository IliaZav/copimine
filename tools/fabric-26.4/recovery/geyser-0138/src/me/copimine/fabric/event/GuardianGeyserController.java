package me.copimine.fabric.event;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.GuardianGeyserFrame;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import static me.copimine.fabric.GuardianGeyserFrame.*;
import static me.copimine.fabric.event.GuardianGeyserPlan.*;

/** One finite Phase II ability slot. Never samples or writes blocks outside the loaded arena. */
public final class GuardianGeyserController {
    private static final String PERSISTED_SUPER="guardian.geyser.super.readyWorldTick";
    private static final int PHASE=1,CAST_POSE=13,PARTY_LIMIT=20;
    private static final long FREE_BREATH=10;
    private long generation=-1,normalReady,lineReady,superReady,slotReady;
    private UUID bossId;
    private ServerLevel level;
    private int castCounter;
    private Cast cast;

    static final class Cast {
        final Plan plan;
        final double deck;
        final long start,generation;
        final int id;
        final String dimension;
        final List<Cell> wire;
        final Map<UUID,ServerPlayer> warned;
        final Set<UUID> hit=new HashSet<>();
        final Set<Integer> pulses=new HashSet<>();
        final Set<ServerPlayer> recipients=new HashSet<>();
        int sentAge=-1;
        byte sentState=-1;

        Cast(Plan plan,double deck,long start,long generation,int id,ServerLevel world,List<ServerPlayer> party){
            this.plan=plan;this.deck=deck;this.start=start;this.generation=generation;this.id=id;
            dimension=world.dimension().identifier().toString();
            wire=plan.vents().stream().map(v->new Cell(v.floor().x(),v.floor().z(),(float)v.floor().floor(),
                    (float)v.floor().rise(),v.delay(),v.cluster())).toList();
            warned=new HashMap<>();
            for(var p:party)warned.put(p.getUUID(),p);
        }
    }

    /**
     * Called at the native selector, after phase transitions, cinematic gates
     * and any already committed ordinary cast. Returning true owns this tick's
     * action slot, including existing warning/recovery, not the whole phase.
     */
    public boolean takeSlot(RiftService service,ServerLevel world,BooleanSupplier checkpoint){
        var boss=service.bossMob();
        if(!reconcile(service,world,boss))return false;
        long now=world.getGameTime();
        if(now<slotReady && cast==null)return false;
        var party=eligibleParty(service,world);
        if(cast!=null){
            if(party.isEmpty()||!service.bossVulnerable(boss)){
                terminate(boss,now,true);
                return false;
            }
            return drive(service,world,boss,party,now);
        }
        // Existing clients which don't support typed geometry keep the honest
        // established phase II attacks; they do not get invisible geysers.
        if(party.isEmpty()||party.size()>PARTY_LIMIT||party.stream().anyMatch(p->!canSee(p)))return false;
        if(!service.bossVulnerable(boss))return false;
        if(now<Math.min(normalReady,Math.min(lineReady,superReady)))return false;
        var targets=party.stream().filter(p->boss.hasLineOfSight(p))
                .sorted(Comparator.comparingDouble(p->boss.distanceToSqr(p))).toList();
        if(targets.isEmpty()){
            normalReady=waitIfDue(normalReady,now,12);
            lineReady=waitIfDue(lineReady,now,12);
            superReady=waitIfDue(superReady,now,12);
            return false;
        }
        if(now>=superReady && tryStart(Kind.SUPER,service,world,boss,party,targets,now,checkpoint))return true;
        if(now>=lineReady && tryStart(Kind.LINE,service,world,boss,party,targets,now,checkpoint))return true;
        return now>=normalReady && tryStart(Kind.NORMAL,service,world,boss,party,targets,now,checkpoint);
    }

    /** The outer service calls this on every return, including quit, phase and wipe branches. */
    public void syncLifecycle(RiftService service){
        if(level==null)return;
        var world=service.bossWorld();
        var boss=service.bossMob();
        if(!sameContext(service,world,boss)){
            terminate(boss,level.getGameTime(),false);
            level=null;bossId=null;generation=-1;
            return;
        }
        if(cast!=null){
            if(!service.bossVulnerable(boss)||eligibleParty(service,world).isEmpty()
                    ||world.getGameTime()-cast.start>=cast.plan.kind().life())
                terminate(boss,world.getGameTime(),true);
        }
    }

    private boolean reconcile(RiftService service,ServerLevel world,RiftMobs.Guardian boss){
        if(!valid(service,world,boss)){
            if(level!=null)terminate(boss,level.getGameTime(),false);
            level=null;bossId=null;generation=-1;
            return false;
        }
        if(!sameContext(service,world,boss)){
            if(level!=null)terminate(boss,level.getGameTime(),false);
            level=world;bossId=boss.getUUID();generation=service.bossGeneration();
            long now=world.getGameTime();
            normalReady=now+30;lineReady=now+104;slotReady=now;
            long persisted=service.state().cooldowns.getOrDefault(PERSISTED_SUPER,now);
            superReady=Math.max(now+280,Math.min(persisted,now+700));
        }
        return true;
    }

    private static boolean valid(RiftService r,ServerLevel w,RiftMobs.Guardian b){
        return r.phase()==EventPhase.BOSS_ACTIVE&&r.state()!=null&&w!=null&&b!=null
            &&b.isAlive()&&b.phase()==PHASE&&b.level()==w&&r.bossArena()!=null;
    }

    private boolean sameContext(RiftService r,ServerLevel w,RiftMobs.Guardian b){
        return valid(r,w,b)&&w==level&&bossId!=null&&bossId.equals(b.getUUID())&&generation==r.bossGeneration();
    }

    private boolean tryStart(Kind kind,RiftService r,ServerLevel world,RiftMobs.Guardian boss,List<ServerPlayer> party,
                             List<ServerPlayer> targets,long now,BooleanSupplier checkpoint){
        var worldProbe=new WorldTerrain(r,world);
        double ground=r.bossHazardFloor(boss.getX(),boss.getZ(),boss.getY());
        if(!Double.isFinite(ground)||Math.abs(ground-boss.getY())>.6)return reject(kind,now);
        var deckTargets=targets.stream().filter(p->Math.abs(p.getY()-ground)<1.9).toList();
        if(deckTargets.isEmpty())return reject(kind,now);
        // A player behind a wall or on another floor may constrain safe routes, but may
        // never seed a patch. The warning remains on the eligible visible combat deck.
        var p=plan(kind,new Feet(boss.getX(),ground,boss.getZ()),feet(deckTargets),feet(party),worldProbe,castCounter);
        if(p==null||p.vents().isEmpty()||p.vents().size()>MAX_CELLS)return reject(kind,now);
        if(kind==Kind.SUPER){
            // Accepted supers survive a normal save and restart. Use persisted world ticks, not wall
            // clock or a client render timestamp. Never leaves a live plume across restart.
            var saved=r.state().cooldowns;
            Long old=saved.put(PERSISTED_SUPER,now+700);
            if(!checkpoint.getAsBoolean()){
                if(old==null)saved.remove(PERSISTED_SUPER);else saved.put(PERSISTED_SUPER,old);
                return reject(kind,now);
            }
            superReady=now+700;
        }else if(kind==Kind.LINE)lineReady=now+136;
        else normalReady=now+35+Math.floorMod(castCounter*7L,11);
        int id=castCounter==Integer.MAX_VALUE?1:castCounter+1;
        castCounter=id;
        cast=new Cast(p,ground,now,generation,id,world,party);
        r.holdBoss(boss);boss.cast(CAST_POSE,kind.life());
        send(cast,party,0,WARNING);
        var base=p.vents().getFirst().floor();
        r.bossSound(base.x()+.5,base.floor(),base.z()+.5,SoundEvents.WARDEN_DIG,.68f,
                kind==Kind.SUPER?.66f:kind==Kind.LINE?.83f:.97f);
        return true;
    }

    private static long waitIfDue(long ready,long now,long backoff){return ready<=now?now+backoff:ready;}

    private boolean reject(Kind kind,long now){
        switch(kind){
            case NORMAL->normalReady=now+17;
            case LINE->lineReady=now+37;
            case SUPER->superReady=now+61;
        }
        return false;
    }

    private boolean drive(RiftService r,ServerLevel world,RiftMobs.Guardian boss,List<ServerPlayer> party,long now){
        Cast active=cast;
        Kind kind=active.plan.kind();
        int age=(int)(now-active.start);
        if(age<0||age>=kind.life()){
            terminate(boss,now,true);
            return false;
        }
        byte state=age<kind.warning?WARNING:age<kind.liveEnd()?ACTIVE:RECOVERY;
        int local=age-kind.warning;
        boolean newPulse=false;
        if(state==ACTIVE){
            var probe=new WorldTerrain(r,world);
            for(var vent:active.plan.vents()){
                int delay=vent.delay();
                if(local<delay||local>=delay+kind.hot||active.pulses.contains(delay))continue;
                if(!revalidate(active.plan,active.deck,feet(party),probe,delay)){
                    terminate(boss,now,true);
                    return false;
                }
                active.pulses.add(delay);
                newPulse=true;
                var f=vent.floor();
                r.bossSound(f.x()+.5,f.floor()+.12,f.z()+.5,
                    kind==Kind.SUPER?SoundEvents.WARDEN_SONIC_BOOM:SoundEvents.WARDEN_EMERGE,
                    kind==Kind.SUPER?.98f:.73f,kind==Kind.LINE?.88f:kind==Kind.SUPER?.72f:1.04f);
            }
            // The marker is sent before contact even at later line-ignition boundaries.
            if(newPulse||state!=active.sentState||age-active.sentAge>=HEARTBEAT_TICKS)send(active,party,age,state);
            damage(r,boss,party,active,probe,local);
            if(cast!=active)return false;
        }else if(state!=active.sentState||age-active.sentAge>=HEARTBEAT_TICKS)send(active,party,age,state);
        r.holdBoss(boss);
        return true;
    }

    private void damage(RiftService r,RiftMobs.Guardian boss,List<ServerPlayer> party,Cast active,WorldTerrain probe,int local){
        Kind kind=active.plan.kind();
        for(var player:party){
            UUID uuid=player.getUUID();
            if(active.warned.get(uuid)!=player||active.hit.contains(uuid)||!canSee(player))continue;
            var at=at(player);
            Vent vent=active.plan.byCell().get(at.key());
            if(vent==null||!active.pulses.contains(vent.delay()))continue;
            int hot=local-vent.delay();
            if(hot<0||hot>=hotTicks(kind.id))continue;
            Floor old=vent.floor();
            float top=height((float)old.rise(),hot);
            var box=player.getBoundingBox();
            if(box.maxY<=old.floor()+.02||box.minY>=old.floor()+top)continue;
            // Do not pay through newly sealed escape routes or across a different deck.
            if(probe.supportedOnOtherDeck(box,old.floor()))continue;
            Floor fresh=probe.floor(old.x(),old.z(),active.deck,kind.rise);
            if(!preserves(old,fresh)||!revalidateContact(active.plan,active.deck,List.of(at),probe)){
                terminate(boss,level.getGameTime(),true);
                return;
            }
            if(r.bossDamage(player,boss,kind.damage))active.hit.add(uuid);
        }
    }

    private static boolean revalidateContact(Plan plan,double deck,List<Feet> party,Terrain terrain){
        // A sentinel delay selects no old vents; the one receiving cell was checked above,
        // and the same pure walk-out proof evaluates the player's current floor access.
        return revalidate(plan,deck,party,terrain,-1);
    }

    private static List<ServerPlayer> eligibleParty(RiftService r,ServerLevel w){
        return r.bossPlayers().stream().filter(p->p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&p.level()==w).toList();
    }

    private static Feet at(ServerPlayer p){return new Feet(p.getX(),p.getY(),p.getZ());}
    private static List<Feet> feet(List<ServerPlayer> ps){return ps.stream().map(GuardianGeyserController::at).toList();}
    private static boolean canSee(ServerPlayer p){
        return p.connection!=null&&p.connection.hasClientLoaded()&&!p.hasDisconnected()
            && ServerPlayNetworking.canSend(p,TYPE);
    }

    private static void send(Cast c,List<ServerPlayer> party,int age,byte state){
        var frame=new GuardianGeyserFrame(c.generation,c.id,c.plan.kind().id,state,age,
                c.plan.kind().warning,c.plan.kind().life(),c.dimension,c.wire);
        for(var p:party)if(canSee(p)){
            ServerPlayNetworking.send(p,frame);c.recipients.add(p);
        }
        c.sentAge=age;c.sentState=state;
    }

    private void terminate(RiftMobs.Guardian boss,long now,boolean unlock){
        Cast old=cast;
        if(old==null)return;
        cast=null;slotReady=now+FREE_BREATH;
        if(unlock&&boss!=null&&boss.isAlive()&&boss.phase()==PHASE&&boss.getUUID().equals(bossId)&&boss.cast()==CAST_POSE)
            boss.cast(0,0);
        int age=(int)Math.clamp(now-old.start,0,old.plan.kind().life());
        if(old.recipients.isEmpty())return;
        var frame=new GuardianGeyserFrame(old.generation,old.id,old.plan.kind().id,CLEAR,age,
                old.plan.kind().warning,old.plan.kind().life(),old.dimension,List.of());
        for(var p:old.recipients)if(!p.isRemoved()&&canSee(p))ServerPlayNetworking.send(p,frame);
    }

    private static final class WorldTerrain implements Terrain {
        private record Probe(int x,int z,long near,long want){}
        private record Step(Key a,Key b,long floorA,long floorB){}
        private final RiftService r;
        private final ServerLevel world;
        private final ArenaConfig area;
        private final Map<Probe,Floor> samples=new HashMap<>();
        private final Map<Step,Boolean> crosses=new HashMap<>();
        private int budget=3600;

        WorldTerrain(RiftService r,ServerLevel w){this.r=r;world=w;area=r.bossArena();}

        @Override public Floor floor(int x,int z,double near,double rise){
            var k=new Probe(x,z,Double.doubleToLongBits(near),Double.doubleToLongBits(rise));
            if(!samples.containsKey(k))samples.put(k,sample(x,z,near,rise));
            return samples.get(k);
        }

        private Floor sample(int x,int z,double near,double want){
            if(--budget<0||x< -30_000_000||x>30_000_000||z< -30_000_000||z>30_000_000
                    ||!Double.isFinite(near)||!loaded(x-.05,z-.05,x+1.05,z+1.05))return null;
            double radius=area.radius()-.5,rr=radius*radius;
            if(area.distanceSqr(x,z)>rr||area.distanceSqr(x+1,z)>rr
                    ||area.distanceSqr(x,z+1)>rr||area.distanceSqr(x+1,z+1)>rr)return null;
            double y=r.bossHazardFloor(x+.5,z+.5,near);
            if(!Double.isFinite(y)||Math.abs(y)>4096||y<world.getMinY()||y+1.84>world.getMaxY())return null;
            var body=new AABB(x+.175,y+.027,z+.175,x+.825,y+1.84,z+.825);
            if(!world.getWorldBorder().isWithinBounds(body)||world.containsAnyLiquid(body)
                ||world.getBlockCollisions(null,body).iterator().hasNext())return null;
            double top=Math.min(y+want,world.getMaxY());
            var column=new AABB(x+.015,y+.027,z+.015,x+.985,top,z+.985);
            for(var obstacle:world.getBlockCollisions(null,column)){
                if(!obstacle.isEmpty())top=Math.min(top,obstacle.bounds().minY-.035);
            }
            double rise=Math.floor((top-y)*256)/256;
            if(rise<1.84||!Float.isFinite((float)y)||Math.abs((float)y-y)>.004)return null;
            var volume=new AABB(x+.015,y+.027,z+.015,x+.985,y+rise,z+.985);
            if(world.containsAnyLiquid(volume))return null;
            return new Floor(x,z,(float)y,rise);
        }

        boolean supportedOnOtherDeck(AABB feet,double announcedFloor){
            // A nearby platform edge can support the actual player's box even when that
            // player's center still indexes a lower vent. Ordinary airborne jumps have no
            // block exactly under the feet and still interact with the live column.
            if(feet.minY-announcedFloor<=.76)return false;
            if(!loaded(feet.minX,feet.minZ,feet.maxX,feet.maxZ))return true;
            var support=new AABB(feet.minX+.003,feet.minY-.09,feet.minZ+.003,
                feet.maxX-.003,feet.minY+.004,feet.maxZ-.003);
            return world.getBlockCollisions(null,support).iterator().hasNext();
        }

        @Override public boolean edge(Floor a,Floor b){
            var k=new Step(a.key(),b.key(),Double.doubleToLongBits(a.floor()),Double.doubleToLongBits(b.floor()));
            return crosses.computeIfAbsent(k,ignored->{
                if(--budget<0)return false;
                double x=(a.x()+b.x()+1)*.5,z=(a.z()+b.z()+1)*.5,y=Math.max(a.floor(),b.floor());
                var body=new AABB(x-.325,y+.027,z-.325,x+.325,y+1.84,z+.325);
                return loaded(body.minX,body.minZ,body.maxX,body.maxZ)
                    && world.getWorldBorder().isWithinBounds(body)&&!world.containsAnyLiquid(body)
                    && !world.getBlockCollisions(null,body).iterator().hasNext();
            });
        }

        private boolean loaded(double minX,double minZ,double maxX,double maxZ){
            int ax=((int)Math.floor(minX))>>4,az=((int)Math.floor(minZ))>>4;
            int bx=((int)Math.floor(maxX))>>4,bz=((int)Math.floor(maxZ))>>4;
            for(int x=ax;x<=bx;x++)for(int z=az;z<=bz;z++)if(!world.hasChunk(x,z))return false;
            return true;
        }
    }
}
