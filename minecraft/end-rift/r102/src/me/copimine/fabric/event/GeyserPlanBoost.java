package me.copimine.fabric.event;
import java.util.ArrayList;
import java.util.List;

/** Ordinary vents rotate a fair two/three actual targets. Never invent locations belonging to non-existent players.
 * Terrain, connected escape routes, SUPERV/LINE shapes and the authoritative damage calculation remain in GuardianGeyserPlan. */
public final class GeyserPlanBoost {
    private GeyserPlanBoost(){}
    public static List<GuardianGeyserPlan.Feet> expandTargets(GuardianGeyserPlan.Feet boss,List<GuardianGeyserPlan.Feet> targets,int sequence){
        if(targets==null||targets.size()<2)return targets;
        int n=targets.size(), count=Math.min(n,2+(sequence&1)), start=Math.floorMod(sequence,n);
        var selected=new ArrayList<GuardianGeyserPlan.Feet>(count);
        for(int k=0;k<count;k++)selected.add(targets.get((start+k)%n));
        return selected;
    }
}
