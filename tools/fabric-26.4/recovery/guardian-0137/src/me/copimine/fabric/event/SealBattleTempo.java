package me.copimine.fabric.event;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static me.copimine.fabric.event.LastSealController.Family.*;

/** Last Seal's locomotion/attack budget. No world mutation, RNG or durability/HP side effects. */
final class SealBattleTempo {
    enum Lane { CLOSE,MID,FAR }

    // The global gap belongs to locomotion/ordinary attacks. Individual
    // family cooldowns, warning/contact duration and damage are independent.
    enum Stage {
        SET(80,36,52,34,29,56),
        CRACKED(68,30,44,28,23,48),
        FRACTURED(58,24,36,24,17,40);
        final int quiet,whiff,duel,crowd,mid,far;
        Stage(int quiet,int whiff,int duel,int crowd,int mid,int far){
            this.quiet=quiet;this.whiff=whiff;this.duel=duel;this.crowd=crowd;this.mid=mid;this.far=far;
        }
        int gap(boolean missed){return quiet+(missed?whiff:0);}
        int dwell(Lane lane,int nearby){return switch(lane){
            case CLOSE->nearby>=2?crowd:duel;case MID->mid;case FAR->far;
        };}
    }

    private static final List<LastSealController.Family> DUEL=List.of(GRAB_THROW,SWEEP360);
    private static final List<LastSealController.Family> PRESSURE=List.of(SWEEP360,ERUPTION,GRAB_THROW);
    private static final List<LastSealController.Family> MIDDLE=List.of(ERUPTION,SCATTER,GRAB_THROW,SWEEP360,RING_WAVES);
    private static final List<LastSealController.Family> DISTANT=List.of(BEAM,SCATTER,RING_WAVES);

    static Lane lane(double distance){return distance<=5.2?Lane.CLOSE:distance<=16?Lane.MID:Lane.FAR;}

    static Stage stage(double hp,double cap){
        double fraction=hp/Math.max(1,cap);
        return fraction<=.10?Stage.FRACTURED:fraction<=.20?Stage.CRACKED:Stage.SET;
    }

    static List<LastSealController.Family> order(Lane lane,int nearby){
        return switch(lane){case CLOSE->nearby>=2?PRESSURE:DUEL;case MID->MIDDLE;case FAR->DISTANT;};
    }

    static boolean inRange(LastSealController.Family family,double distance,double sweepReach){
        return switch(family){
            case SWEEP360 -> distance>=2.1 && distance<=sweepReach;
            case GRAB_THROW -> distance>=2.4 && distance<=19;
            case ERUPTION -> distance>=4.5 && distance<=24;
            case SCATTER -> distance>=7 && distance<=48;
            case RING_WAVES -> distance>=7.5 && distance<=52;
            case BEAM -> distance>16 && distance<=52;
        };
    }

    static GuardianDirector.Skill melee(double distance,int nearby,int seq){
        // Pressure can change the next **choice**, not the way a known
        // physical hit is resolved. Preserve the long cue on the second strike.
        return switch(Math.floorMod(seq,4)){
            case 0->nearby>=2?GuardianDirector.Skill.CLEAVE:GuardianDirector.Skill.SWIPE;
            case 1->GuardianDirector.Skill.CRUSH;
            case 2->nearby<2 || distance>4.5?GuardianDirector.Skill.CLEAVE:GuardianDirector.Skill.SWIPE;
            default->GuardianDirector.Skill.SHOVE;
        };
    }

    static final class Focus {
        private record Stance(Lane lane,long since,long prior) {}
        private final Map<UUID,Stance> players=new HashMap<>();

        long observe(UUID id,Lane next,long now){
            if(id==null || next==null){reset();return 0;}
            var previous=players.get(id);
            // Ordinary committed melee interrupts sampling for 28–47 ticks.
            // A present player's short natural pause is not a new chase;
            // different players' histories must never overwrite one another.
            long since=previous==null || previous.lane!=next || now<previous.prior
                    || now-previous.prior>72 ? now : previous.since;
            players.put(id,new Stance(next,since,now));
            return now-since;
        }

        void retain(Set<UUID> visible){players.keySet().retainAll(visible);}
        void reset(){players.clear();}
    }

    private SealBattleTempo(){}
}
