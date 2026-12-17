package me.copimine.fabric;

import java.util.*;
import me.copimine.fabric.dungeon.DungeonLayout;
import me.copimine.fabric.dungeon.DungeonLayout.*;
import me.copimine.dungeon.domain.Cuboid;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

public final class TrampleTest implements Trample.Output {
    private final UUID grounded=UUID.randomUUID(), jumper=UUID.randomUUID(), late=UUID.randomUUID();
    private int hits, contacts, active, peak;
    private double damage;
    private final Map<Integer,Double> origins=new HashMap<>();
    public void draw(Trample.Front f) {
        if(f.contact()) { contacts++; origins.put(f.beat(),f.x()); }
        if(origins.get(f.beat())!=f.x() || f.radius()>FRONT_MAX_RADIUS) throw new AssertionError();
        peak=Math.max(peak,++active);
    }
    public void hit(UUID id,double amount) {
        if(!id.equals(grounded)) throw new AssertionError("jump or late entry");
        hits++; damage+=amount;
    }
    void run(int size) {
        Set<UUID> roster=new HashSet<>(List.of(grounded,jumper));
        while(roster.size()<size) roster.add(UUID.randomUUID());
        Trample cast=new Trample(roster);
        int beats=beatsFor(size);
        var bodies=List.of(new Trample.Body(grounded,8,0,0,true),
                new Trample.Body(jumper,8,0,1,false),new Trample.Body(late,8,0,0,true));
        for(int t=0;t<totalTicks(beats);t++) {
            active=0;
            if(cast.advance(.01*t,0,bodies,this)!=(t+1<totalTicks(beats))) throw new AssertionError();
        }
        if(contacts!=beats || hits!=beats || peak!=3 || damage!=(beats-1)*BEAT_DAMAGE+FINAL_BEAT_DAMAGE
                || cast.advance(0,0,bodies,this)) throw new AssertionError();
        System.out.println("roster="+size+" contacts="+contacts+" hits="+hits+" peak="+peak);
    }
    private static void verifySiege() {
        var drive=new SiegeDrive(0);
        if(drive.finish(SiegeDrive.Impact.TOWER))throw new AssertionError("early damage");
        for(int i=0;i<SiegeDrive.AIM;i++)drive.advance(0,12);
        for(int i=0;i<SiegeDrive.BRACE;i++){
            var brace=drive.advance(20,0);
            if(brace.yaw()!=0 || brace.dz()!=0)throw new AssertionError("unlocked brace");
        }
        double last=0;
        for(int i=0;i<16;i++){
            var step=drive.advance(-18,1);
            if(step.dx()!=0 || step.dz()<last || step.dz()>.94)throw new AssertionError("tracking charge");
            last=step.dz();
        }
        if(!drive.finish(SiegeDrive.Impact.TOWER) || drive.finish(SiegeDrive.Impact.TOWER))
            throw new AssertionError("duplicate tower receipt");
        for(int i=0;i<SiegeDrive.RECOVER;i++)
            if(drive.advance(0,1).phase()!=SiegeDrive.Phase.RECOVERING)throw new AssertionError("recovery");
        if(drive.advance(0,1).phase()!=SiegeDrive.Phase.DONE)throw new AssertionError("never finished");
        if(SiegeDrive.sweep(0,2,-1,1,1,2)!=.5 || SiegeDrive.sweep(-2,0,-2,-1,-1,1)!=.5 ||
                SiegeDrive.sweep(1,1,.5,.5,1,1)!=.5 || Double.isFinite(SiegeDrive.sweep(0,1,1,0,2,1)) ||
                Double.isFinite(SiegeDrive.sweep(1,1,.75,0,1,.5)))throw new AssertionError("swept contact");
        for(int i=0;i<=6;i++){
            var mesh=TowerMesh.model(i);
            double height=mesh.stream().mapToDouble(b->b.y()+b.h()).max().orElseThrow();
            if(height!=11 || mesh.size()>160 || mesh.stream().anyMatch(b->b.w()<=0||b.h()<=0||b.d()<=0))
                throw new AssertionError("tower bounds "+i);
        }
        if(java.util.stream.IntStream.range(0,7).mapToObj(TowerMesh::model).distinct().count()!=7
                || SiegePlan.values().length!=7)throw new AssertionError("seven distinct one-hit towers");
        System.out.println("charge lock, acceleration, swept collision, recovery, tower meshes OK");
    }
    private static void verifyFootwork() {
        var right=RamMotion.hoof(0,0,0,0,5);
        var left=RamMotion.hoof(0,0,0,1,5);
        var both=RamMotion.hoof(0,0,-90,4,5);
        if(right.x()!=.5 || left.x()!=-.5 || right.z()!=5./16 ||
                Math.abs(both.z())>1e-8 || Math.abs(both.x()-5./16)>1e-8)
            throw new AssertionError("front joint alignment");
        var turn=RamMotion.march(0,0,-8,20,5);
        if(Math.abs(turn.yaw())!=6 || turn.dx()!=0 || turn.dz()!=0)
            throw new AssertionError("sliding on reversal");
        for(int beats:new int[]{5,6})for(int i=0;i<beats;i++){
            var plant=RamMotion.march(15,1,9,RamMotion.WINDUP+frontStartTick(i),beats);
            if(plant.yaw()!=15 || plant.dx()!=0 || plant.dz()!=0)
                throw new AssertionError("sliding on impact");
        }
        var test=new TrampleTest();
        var cast=new Trample(Set.of(test.jumper,test.grounded));
        double x=right.x()+frontRadius(6)-.2;
        for(int t=0;t<frontStartTick(1);t++) {
            boolean jumping=t==frontStartTick(0)+5;
            cast.advance(0,0,0,List.of(
                new Trample.Body(test.jumper,x,right.z(),jumping?.3:0,!jumping),
                new Trample.Body(test.grounded,x,right.z(),0,true)),test);
            if(test.hits!=(t<frontStartTick(0)+5?0:1))throw new AssertionError("edge timing");
        }
        var runner=new TrampleTest();
        var sweep=new Trample(Set.of(runner.grounded));
        for(int t=0;t<frontStartTick(1);t++) {
            double gap=t<frontStartTick(0)+5?.1:-.1;
            sweep.advance(0,0,0,List.of(new Trample.Body(runner.grounded,
                    right.x()+frontRadius(5)+gap,right.z(),0,true)),runner);
        }
        if(runner.hits!=1)throw new AssertionError("runner crossed the moving front");
        System.out.println("hoof anchors, planted turn, jump, landing and crossing OK");
    }
    private static boolean solvable(me.copimine.fabric.narcotics.Resonance r){
        if(r.finished())return true;
        if(r.focus()<=0)return false;
        for(int i=0;i<3;i++)if(solvable(r.step(i)))return true;
        return false;
    }
    public static void main(String[] args) throws Exception {
        String fixture="$SHA$fixture$c2172ddef57ac432d1941cfd61eaa656d20bea55a06907b545236ffe893205d9";
        if(!me.copimine.fabric.auth.AuthMeSha.verify(fixture,"test!тест")
                || me.copimine.fabric.auth.AuthMeSha.verify(fixture,"test")
                || me.copimine.fabric.auth.AuthMeSha.verify(fixture.substring(0,40),"test!тест")
                || me.copimine.fabric.auth.AuthMeSha.verify(fixture.replace("fixture","x"),"test!тест"))
            throw new AssertionError("AuthMe hash mismatch");
        System.out.println("AuthMe SHA fixture, incorrect input, truncation and salt OK");
        {
            var director=new me.copimine.fabric.event.GuardianDirector();
            var owner=UUID.randomUUID();
            for(int form=0;form<4;form++){
                director.enter(form,0,80);
                if(director.begin(79,owner,0,0,0,5,1)!=null)throw new AssertionError("transition");
                var ids=new HashSet<Integer>();
                for(long now=92;now<3000;now++){
                    var active=director.active();
                    if(active!=null && active.left(now)<=0)director.recover(now);
                    var cast=director.begin(now,owner,1,2,3,4,1);
                    if(cast==null)continue;
                    if(cast.skill().impact>=cast.skill().ticks || director.begin(now,owner,4,5,6,5,1)!=null)
                        throw new AssertionError("cast lock");
                    ids.add(cast.skill().id);
                }
                if(!ids.containsAll(Set.of(8,9,10,11)) || form==3 && ids.size()!=4)
                    throw new AssertionError("missing melee "+form+ids);
            }
            if(!me.copimine.fabric.event.GuardianDirector.gap(Math.PI,0)
                || me.copimine.fabric.event.GuardianDirector.gap(1,0)
                || me.copimine.fabric.event.GuardianDirector.inArc(-2,0,0,5,1))
                throw new AssertionError("safe side");
            System.out.println("Guardian transitions, contact, recovery, melee and safe lanes OK");
        }
        for(int seed=0;seed<49;seed++)if(!solvable(me.copimine.fabric.narcotics.Resonance.begin(seed)))
            throw new AssertionError("Impossible puzzle "+seed);
        {var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();
        if(me.copimine.fabric.election.Ballot.count(List.of(a,b),true).winner()!=null ||
            !me.copimine.fabric.election.Ballot.count(List.of(a,a,b),false).winner().equals(a) ||
            me.copimine.fabric.election.Ballot.count(List.of(a,a,b,c),false).finalists().size()!=3)
            throw new AssertionError("ballot tie or majority");
        System.out.println("Election ties, majority and 49 resonance puzzles OK");}
        for(int seed=0;seed<997;seed++){
            var alchemy=me.copimine.fabric.narcotics.AlchemySession.begin(seed);
            for(int step=0;step<20&&!alchemy.finished()&&!alchemy.failed();step++)
                alchemy=alchemy.act(me.copimine.fabric.narcotics.AlchemySession.Action.values()[step%4]);
            if(alchemy.stage()<0||alchemy.stage()>4||alchemy.energy()<0||alchemy.stability()<0
                    ||alchemy.quality()<0||alchemy.quality()>100)
                throw new AssertionError("alchemy bounds "+seed);
        }
        System.out.println("Alchemy energy, stability and quality bounds OK");
        if(me.copimine.endevent.domain.BlackFogTimingPolicy.cycleCount(2)!=5
                ||me.copimine.endevent.domain.BlackFogTimingPolicy.cycleCount(20)!=10
                ||me.copimine.fabric.items.ChargeItem.USE_TICKS!=300)
            throw new AssertionError("Wave 1 hold or Wave 5 roster cycle count");
        verifyFootwork();
        verifySiege();
        for(int i=0;i<360;i++){
            double a=Math.toRadians(i);
            int hits=0;
            for(int t=1;t<=GuardianArc.TICKS;t++){
                if(GuardianArc.intersects(20*Math.cos(a),20*Math.sin(a),0,1.3,25,t))hits++;
                if(GuardianArc.intersects(20*Math.cos(a),20*Math.sin(a),1.2,1.3,25,t))
                    throw new AssertionError("jump not respected");
            }
            if(hits==0 || hits>2)throw new AssertionError("sweep sector "+i);
        }
        var dir=java.nio.file.Files.createTempDirectory("rift-persistence");
        var file=dir.resolve("run");
        var members=List.of(new UUID(3,3),new UUID(1,1));
        var run=me.copimine.fabric.event.RunState.fresh(99,members);
        run.wave=6;run.ramPlate=4;run.phase="WAVE_6";run.official=false;
        run.bossRepelDone=true;run.bossDestruction20=true;run.bossDestruction10=true;
        run.save(file);
        var reloaded=me.copimine.fabric.event.RunState.load(file);
        if(!reloaded.active() || reloaded.official || reloaded.ramPlate!=4 || !List.copyOf(reloaded.roster).equals(members)
                || !reloaded.bossRepelDone || !reloaded.bossDestruction20 || !reloaded.bossDestruction10)
            throw new AssertionError("recovery changed run");
        var ledger=new me.copimine.fabric.event.RewardLedger(file.resolve("rewards"));
        try{ledger.commit("test");throw new AssertionError("expected failure");}
        catch(java.io.IOException expected){if(ledger.paid("test"))throw new AssertionError("lost reward");}
        var pendingFile=dir.resolve("pending-rewards");
        var pending=new me.copimine.fabric.event.PendingRewards(pendingFile);
        var pendingPlayer=new UUID(4,4);
        pending.queue(pendingPlayer,"gen:4:wave:1",List.of(
                new me.copimine.fabric.event.PendingRewards.Stack("EMERALD",8),
                new me.copimine.fabric.event.PendingRewards.Stack("SEAL",1)));
        pending.queue(pendingPlayer,"gen:4:wave:1",List.of(
                new me.copimine.fabric.event.PendingRewards.Stack("EMERALD",8)));
        var reloadedPending=new me.copimine.fabric.event.PendingRewards(pendingFile);
        if(pending.size()!=1 || reloadedPending.size()!=1 || reloadedPending.forPlayer(pendingPlayer).size()!=1
                || reloadedPending.forPlayer(pendingPlayer).getFirst().stacks().size()!=2)
            throw new AssertionError("pending reward queue");
        if(!reloadedPending.reserve("gen:4:wave:1"))throw new AssertionError("grant not reserved");
        reloadedPending=new me.copimine.fabric.event.PendingRewards(pendingFile);
        if(!reloadedPending.needsReview("gen:4:wave:1") || reloadedPending.reserve("gen:4:wave:1"))
            throw new AssertionError("duplicate grant after restart");
        if(!reloadedPending.complete("gen:4:wave:1") || reloadedPending.size()!=0)
            throw new AssertionError("pending reward completion");
        java.nio.file.Files.delete(file);
        java.nio.file.Files.delete(pendingFile);
        java.nio.file.Files.delete(dir);
        System.out.println("360 sectors, jump immunity, run reload, failed ledger write OK");
        for(int beats:new int[]{5,6})for(int i=0;i<beats;i++){
            int contact=RamMotion.WINDUP+frontStartTick(i);
            var pose=RamMotion.sample(contact,beats);
            if(pose.compression()<.99f || pose.lift()>.001f ||
                    RamMotion.sample(contact-3,beats).lift()<.95f ||
                    RamMotion.sample(contact+4,beats).compression()>.001f)
                throw new AssertionError("hoof and shock separated");
        }
        var path=java.nio.file.Files.createTempDirectory("dungeon-test").resolve("layout");
        try {
            var gate=new Area("vault","minecraft:overworld",Kind.GATE,new Cuboid(0,8,2,0,4,-2),true);
            var zone=new Area("vault",gate.dimension(),Kind.REGION,new Cuboid(1,1,-5,50,12,5),true);
            var layout=new DungeonLayout().put(gate).put(zone);
            layout.save(path);
            var copy=DungeonLayout.load(path);
            if(!gate.equals(copy.find(Kind.GATE,"vault")) || !copy.protectedAt(gate.dimension(),0,8,2)
                    || !copy.protectedAt(gate.dimension(),50,1,5) || copy.protectedAt("minecraft:the_end",0,8,2))
                throw new AssertionError("layout");
            try {copy.put(new Area("other",gate.dimension(),Kind.GATE,gate.box(),false));throw new AssertionError();}
            catch(IllegalArgumentException expected) {}
            try {copy.remove(gate);throw new AssertionError();}
            catch(IllegalArgumentException expected) {}
            var opened=copy.put(gate.toggle(false));
            if(opened.protectedAt(gate.dimension(),0,8,2)||!opened.protectedAt(gate.dimension(),20,6,0))
                throw new AssertionError("independent protection");
            try {new Area("wide",gate.dimension(),Kind.GATE,zone.box(),true);throw new AssertionError();}
            catch(IllegalArgumentException expected) {}
        } finally {
            java.nio.file.Files.deleteIfExists(path);
            java.nio.file.Files.deleteIfExists(path.getParent());
        }
        var config=java.nio.file.Files.createTempDirectory("world-check").resolve("worlds.properties");
        try {
            var next=new me.copimine.fabric.world.WorldSettings(true,false,10000);
            next.save(config);
            if(!next.equals(me.copimine.fabric.world.WorldSettings.load(config)))throw new AssertionError();
            java.nio.file.Files.writeString(config,"nether=true\nend=unknown\nradius=5000");
            try {me.copimine.fabric.world.WorldSettings.load(config);throw new AssertionError();}
            catch(java.io.IOException expected) {}
            try {new me.copimine.fabric.world.WorldSettings(true,true,999);throw new AssertionError();}
            catch(IllegalArgumentException expected) {}
        } finally {
            java.nio.file.Files.deleteIfExists(config);
            java.nio.file.Files.deleteIfExists(config.getParent());
        }
        if(ImportChecks.election("APPLICATIONS","active").status()!=ImportChecks.AdminStatus.APPLICATIONS_OPEN)
            throw new AssertionError();
        try {ImportChecks.election("UNKNOWN","RESET");throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        var a=new ImportChecks.Account(UUID.randomUUID(),"personal","AR");
        var b=new ImportChecks.Balance(a,50);
        if(ImportChecks.ledger(List.of(b)).get(a)!=50 || ImportChecks.donationPack(49))throw new AssertionError();
        try {ImportChecks.ledger(List.of(b,b));throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        if(ImportChecks.dimensions(Set.of("rift"),Set.of("lobby")).success())throw new AssertionError();
        var mask=me.copimine.dungeon.domain.PhysicalGatePolicy.doorMask(
                new me.copimine.dungeon.domain.Cuboid(4,4,0,0,0,0));
        if(mask.size()!=25) throw new AssertionError("gate");
        if(!me.copimine.artifacts.BerserkerHeartPolicy.shouldTrigger(1,20,1,1,false)
                ||me.copimine.artifacts.BerserkerHeartPolicy.shouldTrigger(1,20,2,1,false))
            throw new AssertionError("cooldown");
        if(me.copimine.visualruntime.VisualSessionCompletionPolicy.isCurrent(UUID.randomUUID(),UUID.randomUUID()))
            throw new AssertionError("stale visual");
        if(me.copimine.endevent.domain.BossPhase.forHealth(100,100)!=me.copimine.endevent.domain.BossPhase.AWAKENING
                ||me.copimine.endevent.domain.BossPhase.forHealth(60,100)!=me.copimine.endevent.domain.BossPhase.RIFT
                ||me.copimine.endevent.domain.BossPhase.forHealth(40,100)!=me.copimine.endevent.domain.BossPhase.OVERLOAD
                ||me.copimine.endevent.domain.BossPhase.forHealth(10,100)!=me.copimine.endevent.domain.BossPhase.LAST_SEAL)
            throw new AssertionError("boss phases");
        var reward=me.copimine.endevent.domain.WaveRewardPolicy.bundle(1,0,1,Map.of("EMERALD",8));
        if(reward.stacks().size()!=1||reward.stacks().getFirst().amount()!=8)
            throw new AssertionError("wave reward");
        var rune=me.copimine.endevent.domain.TransitionRunePolicy.evaluate(Set.of(),
                java.util.List.of());
        if(rune.complete()) throw new AssertionError("empty rune roster");
        new TrampleTest().run(2);
        new TrampleTest().run(32);
    }
}
