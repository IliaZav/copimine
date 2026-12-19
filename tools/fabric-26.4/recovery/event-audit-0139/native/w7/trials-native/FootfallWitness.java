package me.copimine.fabric.test;

import static me.copimine.fabric.test.TrialPeers.*;
import static me.copimine.fabric.WaveSevenCastFrame.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Headless §7.2 duel: sign A's actual walking trail; after A dodges, only B is struck. */
final class FootfallWitness {
    // Separate typed spell; the legacy radius-10 Resonance is kind 22 and cannot satisfy this witness.
    private static final int FOOTFALL=28, WINDUP_TICKS=25, FIRST_SLOW=145, SEARCH=2800;
    private static final double MOVE=.265, SLOW=.085;
    private final RiftService r=RiftService.get();
    private final List<Step> history=new ArrayList<>();
    private final List<Contact> damage=new ArrayList<>();
    private final Map<Peer,Integer> next=new IdentityHashMap<>();
    private final Map<Peer,Boolean> announced=new IdentityHashMap<>();
    private final Map<Peer,Boolean> resolved=new IdentityHashMap<>();
    private ServerLevel level;
    private Peer a,b;
    private Vec3 anchor,evadeTarget,bodyAt;
    private RiftMobs.Warden warden;
    private int start,firstMotion,accepted,slowAccepted;
    private long id,scene,windupAt,liveAt=-1;
    private List<WaveSevenCastFrame.Trace> signed;
    private boolean done;
    private record Step(long tick,Vec3 from,Vec3 to,double speed){}
    private record Contact(UUID target,int source,long tick,float amount){}

    void register(){
        ServerTickEvents.START_SERVER_TICK.register(s->{turn(a);turn(b);});
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((life,source,base,amount,blocked)->{
            if(done||level==null||blocked||amount<=0||!(life instanceof ServerPlayer p)||source.getEntity()==null)return;
            damage.add(new Contact(p.getUUID(),source.getEntity().getId(),r.bossTick(),amount));
        });
    }

    private void boot(MinecraftServer server){
        level=server.overworld();
        var spawn=level.getRespawnData().pos();level.getChunk(spawn);
        double deck=FogFixtureTerrain.supportedArenaY(level,spawn.getX()+.5,spawn.getZ()+.5,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ()));
        check(Double.isFinite(deck),"no real walking deck at spawn");
        anchor=new Vec3(spawn.getX()+.5,deck,spawn.getZ()+.5);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.getChunkAt(BlockPos.containing(anchor.add(x*16,0,z*16)));
        server.getGameRules().set(GameRules.SPAWN_MONSTERS,false,server);
        a=join(server,level,"FootfallNativeA",anchor.add(0,0,8));
        b=join(server,level,"FootfallNativeB",anchor.add(0,0,-15));
        check(r.setArenaAt(server,anchor.x,anchor.y,anchor.z,38)==1&&r.wave(a.player(),7)==1
                &&r.participant(a.player())&&r.participant(b.player())&&r.state().roster.size()==2,
                "practice W7 did not freeze exactly the two authenticated Survival peers");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 115");
        start=server.getTickCount();
    }

    private void move(Peer peer,Vec3 where,boolean slow,boolean record){
        var before=peer.player().position();
        var dx=where.subtract(before).multiply(1,0,1);
        double limit=slow?SLOW:MOVE;
        if(dx.length()>limit)dx=dx.normalize().scale(limit);
        var dest=before.add(dx.x,0,dx.z);
        double ground=FogFixtureTerrain.supportedArenaY(level,dest.x,dest.z,anchor.y);
        if(!Double.isFinite(ground)||Math.abs(ground-before.y)>.05||!FogFixtureTerrain.free(level,dest))return;
        peer.player().connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(dest.x,dest.y,dest.z,true,false));
        ServerboundClientTickEndPacket.INSTANCE.handle(peer.player().connection);
        var after=peer.player().position();
        double actual=after.subtract(before).horizontalDistance();
        if(!record||actual<.048||actual>limit+.02||after.distanceToSqr(dest)>.0025)return;
        long tick=r.bossTick();
        history.removeIf(s->tick-s.tick()>35);
        history.add(new Step(tick,before,after,actual));
        if(slow)slowAccepted++;else accepted++;
    }

    private void at(Peer p,Vec3 xz){
        double deck=FogFixtureTerrain.supportedArenaY(level,xz.x,xz.z,anchor.y);
        check(Double.isFinite(deck),"body probe lacks an actual walkable floor at "+xz);
        place(p,new Vec3(xz.x,deck,xz.z));
    }

    private static Vec3 from(WaveSevenCastFrame.Trace t){return new Vec3(t.x(),t.y(),t.z());}
    private static Vec3 end(WaveSevenCastFrame.Trace t){return new Vec3(t.tx(),t.ty(),t.tz());}
    private static double distance(Vec3 p,Vec3 a,Vec3 b){
        var d=b.subtract(a).multiply(1,0,1);var q=p.subtract(a).multiply(1,0,1);
        return q.subtract(d.scale(Math.clamp(q.dot(d)/Math.max(1.e-10,d.lengthSqr()),0,1))).length();
    }

    private void plan(WaveSevenCastFrame f,WaveSevenCastFrame.Cast c){
        check(accepted>=11&&slowAccepted>=15&&c.duration()==WINDUP_TICKS&&c.age()<8
                &&!c.traces().isEmpty()&&c.traces().size()<=20,"Footfall warning did not follow real fast input or exact 25t contract");
        signed=c.traces();scene=f.sceneId();windupAt=f.tick()-c.age();id=c.id();
        var steps=history.stream().filter(s->s.tick()>=windupAt-23&&s.tick()<=windupAt+1&&s.speed()>=.22).toList();
        check(steps.size()>=11,"not enough accepted historical ground input at the time of sign: "+steps.size());
        double length=0;
        Vec3 prior=null;
        for(var t:signed){
            var from=from(t);var to=end(t);
            check(Math.abs(from.y-anchor.y-.055)<.04&&Math.abs(to.y-anchor.y-.055)<.04
                            &&Math.abs(t.halfWidth()-.59)<.005&&Math.abs(t.height()-.19)<.005
                            &&from.distanceTo(to)<=.92,
                    "Footfall projected onto another deck or disagreed with the signed floor ribbon");
            check(prior==null||prior.distanceToSqr(from)<.35*.35,"more than one signed trail/discontinuous guide");
            for(var p:List.of(from,to)){
                double gap=steps.stream().mapToDouble(s->distance(p,s.from(),s.to())).min().orElse(100);
                check(gap<.46,"signed trail was not traced from the real recent accepted movement: "+p+" gap="+gap);
            }
            length+=from.subtract(to).horizontalDistance();prior=to;
        }
        check(length>=2.95&&length<=5.05,"signed path length outside 3–5 blocks: "+length);
        var middle=signed.get(signed.size()/2);bodyAt=from(middle).lerp(end(middle),.5);
        var tangent=end(middle).subtract(from(middle)).multiply(1,0,1).normalize();
        if(tangent.lengthSqr()<.5)tangent=end(signed.getLast()).subtract(from(signed.getFirst())).multiply(1,0,1).normalize();
        var side=new Vec3(-tangent.z,0,tangent.x);
        var home=a.player().position();evadeTarget=home.add(side.scale(4.5));
        if(evadeTarget.distanceToSqr(warden.position())<home.add(side.scale(-4.5)).distanceToSqr(warden.position()))
            evadeTarget=home.add(side.scale(-4.5));
        at(b,bodyAt);
        System.out.printf("COPIMINE_FOOTFALL SIGNED actor=%d segments=%d length=%.3f sampled=%d slowAccepted=%d warning=%d%n",
                warden.getId(),signed.size(),length,steps.size(),slowAccepted,c.duration());
    }

    private void frames(Peer p){
        drain(p);
        var packets=p.frames();int i=next.getOrDefault(p,0);
        while(i<packets.size()){
            var f=packets.get(i++);
            for(var c:f.casts()){
                if(c.kind()!=FOOTFALL)continue;
                check(warden!=null&&c.actorId()==warden.getId()&&f.trial()==0&&f.mode()==ACTIVE
                        &&f.generation()==r.state().generation,"Footfall came from a foreign scene");
                if(signed==null){
                    check(c.phase()==WINDUP,"first Footfall packet lacked a warning");
                    plan(f,c);
                }
                check(f.sceneId()==scene&&c.id()==id&&(c.traces().equals(signed)
                        ||c.phase()==RECOVER&&c.traces().isEmpty()),
                        "published Footfall moved, widened, or issued a second route for two players");
                if(c.phase()==WINDUP)announced.put(p,true);
                else if(c.phase()==LIVE){
                    long began=f.tick()-c.age();
                    check(Math.abs(began-windupAt-WINDUP_TICKS)<=1,"Footfall actually released before/after 25t");
                    liveAt=began;resolved.put(p,true);
                }
            }
        }
        next.put(p,i);
    }

    private void tick(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        try{
            if(start==0){boot(server);return;}
            int now=server.getTickCount();
            check(now-start<SEARCH,"bounded Footfall witness deadline: accepted="+accepted+" slow="+slowAccepted
                    +" signed="+(signed!=null)+" live="+liveAt+" status="+r.statusLine());
            if(warden==null){
                warden=level.getEntitiesOfClass(RiftMobs.Warden.class,new AABB(anchor,anchor).inflate(39,7,39),e->e.isAlive()).stream()
                        .findFirst().orElse(null);
                if(warden==null)return;
                var home=warden.position().add(0,0,8);at(a,home);
                firstMotion=now;
            }
            frames(a);frames(b);
            if(liveAt>=0&&r.bossTick()>=liveAt+4){
                check(announced.size()==2&&resolved.size()==2,"both admitted peers did not see exactly the shared signed cue");
                var hits=damage.stream().filter(d->d.source()==warden.getId()&&Math.abs(d.tick()-liveAt)<=2).toList();
                check(hits.size()==1&&hits.getFirst().target().equals(b.id()),
                        "Footfall must hit only the body on the old printed trail once, not its author: "+hits+" liveAt="+liveAt);
                double safety=signed.stream().mapToDouble(t->distance(a.player().position(),from(t),end(t))-t.halfWidth()).min().orElse(-1);
                check(safety>.38,"fixture did not move A out of the signed stripe: "+safety);
                System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=footfall actors=2 warning=25 pathFixed=true nativeFast=%d nativeSlow=%d bodyHit=%.2f originHit=false at=%s%n",
                        accepted,slowAccepted,hits.getFirst().amount(),bodyAt);
                done=true;server.halt(false);return;
            }
            if(signed!=null){if(liveAt<0)move(a,evadeTarget,false,false);return;}
            var from=a.player().position();
            var away=from.subtract(warden.position()).multiply(1,0,1);double distance=away.length();
            if(distance<.5)away=new Vec3(0,0,1);else away=away.normalize();
            // The real peer circles the active mob; a mild radius correction keeps walk-tests
            // in the actual 7–9 block pocket instead of dragging a signed hazard to the target.
            double shift=Math.clamp((8-distance)*.55,-.84,.84);
            boolean slow=now-firstMotion<=FIRST_SLOW;
            boolean brokenRhythm=!slow&&(now-firstMotion)%165>=140;
            var tangential=new Vec3(-away.z,0,away.x).scale((now-firstMotion)/165%2==0?1:-1);
            move(a,from.add(tangential.scale(1-Math.abs(shift)*.38)).add(away.scale(shift)),slow||brokenRhythm,true);
        }catch(Throwable failure){
            done=true;
            System.err.println("COPIMINE_FOOTFALL FAIL "+r.statusLine());
            failure.printStackTrace();
            server.halt(false);
        }
    }
}
