package me.copimine.fabric;

import java.util.*;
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
    public static void main(String[] args) {
        new TrampleTest().run(2);
        new TrampleTest().run(32);
    }
}
