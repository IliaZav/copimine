package me.copimine.fabric;

import java.util.*;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

/** One cast, fixed roster, real contact coordinates and a receipt per front. */
final class Trample {
    record Body(UUID id, double x, double z, double height, boolean grounded) {}
    record Front(int beat, double x, double z, double radius, boolean contact, boolean finale) {}
    interface Output {
        void draw(Front front);
        void hit(UUID target, double damage);
        default void hit(UUID target,double damage,double x,double z){hit(target,damage);}
    }
    private final Set<UUID> roster;
    private final int beats;
    private final double[] ox = new double[BEATS_MAX], oz = new double[BEATS_MAX];
    private final List<Set<UUID>> resolved = new ArrayList<>();
    private final Map<UUID,Body> previous=new HashMap<>();
    private int tick;

    Trample(Set<UUID> players) {
        roster = Set.copyOf(players);
        if (roster.isEmpty()) throw new IllegalArgumentException("empty roster");
        beats = beatsFor(roster.size());
        for (int i=0; i<beats; i++) resolved.add(new HashSet<>());
    }

    boolean advance(double x, double z, List<Body> players, Output out) {
        return advance(x,z,0,players,out);
    }

    boolean advance(double x,double z,float yaw,List<Body> players,Output out) {
        if (tick >= totalTicks(beats) || !allFinite(x,z,yaw)) return false;
        for (int i=0; i<beats; i++) {
            int age = intoFront(i, tick);
            if (age < 1 || age > BEAT_FRONT_TICKS) continue;
            if (age == 1) {
                var contact=RamMotion.hoof(x,z,yaw,i,beats);
                ox[i]=contact.x();
                oz[i]=contact.z();
            }
            double prev=frontRadius(age-1), radius=frontRadius(age);
            out.draw(new Front(i,ox[i],oz[i],radius,age==1,isFinalBeat(i,beats)));
            for (Body p:players) {
                if (!roster.contains(p.id) || resolved.get(i).contains(p.id)) continue;
                double d=Math.hypot(p.x-ox[i],p.z-oz[i]);
                // Resolve on the visible edge. Never borrow the policy's outer slack
                // to damage a player before the wave arrives or after they land.
                if (!allFinite(d,p.height) || d>radius) continue;
                if (d<prev) {
                    var before=previous.get(p.id);
                    if (before==null || !(Math.hypot(before.x-ox[i],before.z-oz[i])>=prev)) continue;
                }
                resolved.get(i).add(p.id);
                if (frontHits(Math.max(prev,d),p.height,p.grounded,prev,radius,false))
                    out.hit(p.id,damageFor(i,beats),ox[i],oz[i]);
            }
        }
        previous.clear();
        for (Body p:players) if (roster.contains(p.id)) previous.put(p.id,p);
        return ++tick < totalTicks(beats);
    }
}
