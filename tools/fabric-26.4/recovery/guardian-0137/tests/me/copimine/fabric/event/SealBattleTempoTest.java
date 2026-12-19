package me.copimine.fabric.event;

import java.util.UUID;
import static me.copimine.fabric.event.LastSealController.Family.*;
import static me.copimine.fabric.event.SealBattleTempo.*;

public final class SealBattleTempoTest {
    private static void must(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    public static void main(String[] args) {
        must(lane(4.99)==Lane.CLOSE && lane(12)==Lane.MID && lane(19)==Lane.FAR,"clear distance bands");
        must(order(Lane.CLOSE,1).equals(java.util.List.of(GRAB_THROW,SWEEP360)),"duel answers before arena pressure");
        must(order(Lane.CLOSE,3).getFirst()==SWEEP360,"close crowd gets a physical answer");
        must(order(Lane.MID,1).equals(java.util.List.of(ERUPTION,SCATTER,GRAB_THROW,SWEEP360,RING_WAVES)),"middle fights around threats");
        must(order(Lane.FAR,0).equals(java.util.List.of(BEAM,SCATTER,RING_WAVES)),"far pressure is distinct");
        must(!inRange(SWEEP360,1.8,18)&&inRange(SWEEP360,12,15)&&!inRange(SWEEP360,16,15),"real inner and outer sweep limits");
        must(!inRange(GRAB_THROW,1.9,18)&&inRange(GRAB_THROW,11,18)&&!inRange(GRAB_THROW,20,18),"no hug-grab or distant grab");
        must(!inRange(BEAM,14,18)&&inRange(BEAM,25,18)&&!inRange(BEAM,54,18),"beam needs honest range");
        must(!inRange(ERUPTION,25,18)&&inRange(RING_WAVES,32,18),"targeted pressure differs from arena waves");
        must(stage(21,100)==Stage.SET&&stage(20,100)==Stage.CRACKED
            &&stage(10,100)==Stage.FRACTURED,"only two signed thresholds");
        for(var s:Stage.values())must(s.gap(true)>s.gap(false)&&s.gap(false)>=58,"dodged major buys time");
        must(Stage.SET.gap(false)>Stage.CRACKED.gap(false)&&Stage.CRACKED.gap(false)>Stage.FRACTURED.gap(false),"phase tightens gradually");
        must(Stage.SET.dwell(Lane.FAR,0)>Stage.SET.dwell(Lane.MID,0)
             &&Stage.SET.dwell(Lane.CLOSE,1)>Stage.SET.dwell(Lane.CLOSE,3),"walk first, crowd can force a response");
        var focus=new Focus();
        var a=UUID.fromString("12345000-0000-0000-0000-000000000001");
        var b=UUID.fromString("12345000-0000-0000-0000-000000000002");
        must(focus.observe(a,Lane.FAR,100)==0&&focus.observe(a,Lane.FAR,150)==50,"stable lane dwell");
        must(focus.observe(b,Lane.FAR,151)==0 && focus.observe(b,Lane.MID,160)==0,"no borrowed window after focus/lane swap");
        must(focus.observe(b,Lane.MID,301)==0 && focus.observe(null,null,320)==0,"stale time is not a heavy windup");
        must(LastSealClock.BEAM_ACTIVE==400&&BEAM.cooldown==2400,"beam untouched");
        must(!LastSealClock.won(GRAB_THROW,true,false)&&LastSealClock.won(GRAB_THROW,true,true),"escaping during the hold recovers like a missed throw");
        must(LastSealClock.won(SCATTER,true,false)&&!LastSealClock.won(SCATTER,false,false),"acceptance, not contact visual, chooses cadence");
        System.out.println("SealBattleTempoTest PASS closeMidFar=true stableDwell=true thresholds20_10=true longerMiss=true beam400_2400=true");
    }
}
