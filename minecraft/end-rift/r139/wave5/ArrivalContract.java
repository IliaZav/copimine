package me.copimine.fabric.event;

import me.copimine.fabric.WaveFiveArrival;
import me.copimine.fabric.WaveFiveFogFrame;
import me.copimine.fabric.WaveFiveRules;

/** A settled reservation never respawns. A new pack no longer waits for the introductory visual lead. */
public final class ArrivalContract {
    public static void main(String[] args) {
        long cases=0, correctedOpening=0;
        for (int c=0;c<5;c++) for (byte stage=2;stage<=6;stage++)
            for (int full:new int[]{0,500,720}) for (int left=0;left<=full;left++) {
                for (boolean settled:new boolean[]{false,true}) {
                    boolean after=WaveFivePresence.skipSettled(settled,c,stage,left,full);
                    boolean before=WaveFiveArrival.skipSpawn(settled,c,stage,left,full);
                    if (after!=settled) throw new AssertionError("incorrect slot reservation");
                    if (before!=after) {
                        if (stage!=WaveFiveFogFrame.COMBAT || c!=0 || settled || full!=720 || left<=500)
                            throw new AssertionError("unexpected behavioral change");
                        correctedOpening++;
                    }
                    cases++;
                }
            }
        if (correctedOpening!=220 || WaveFiveRules.combatTicks(0)!=720) throw new AssertionError();
        System.out.println("WAVE_FIVE_ARRIVAL_PASS cases="+cases+" removedOpeningDelayTicks="+correctedOpening+
                " firstFogWindowUnchanged="+WaveFiveRules.combatTicks(0));
    }
}
