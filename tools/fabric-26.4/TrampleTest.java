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
    public static void main(String[] args) throws Exception {
        verifyFootwork();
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
