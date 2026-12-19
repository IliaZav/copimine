package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.WaveSevenCastFrame.Trace;
import net.minecraft.world.phys.Vec3;

public final class FrontContract {
    public static void main(String[] args) {
        boolean red = args.length == 1 && args[0].equals("stock");
        Vec3 origin = new Vec3(0, 65.2, 0), east = new Vec3(1,0,0);
        List<Trace> warn = List.of(lane(-1,4.25),lane(0,10));
        List<Trace> live = List.of(lane(-1,10),lane(0,8),lane(1,10));
        var permitted = WaveSevenFrontFootprint.intersection(warn, live);
        Vec3 justOpened = new Vec3(6,64.9,-1);
        Vec3 missingBefore = new Vec3(3,64.9,1);
        check(WaveSevenWardenCombat.inFront(origin,east,justOpened), "stock rectangle did not damage newly exposed area");
        check(WaveSevenWardenCombat.inFront(origin,east,missingBefore), "stock rectangle did not damage previously absent lane");
        boolean damagingOpened = red
                ? WaveSevenWardenCombat.inFront(origin,east,justOpened)
                : WaveSevenFrontFootprint.contains(permitted, justOpened.x, justOpened.z);
        check(!damagingOpened, "FRONT damages beyond previously signed warning");
        check(!WaveSevenFrontFootprint.contains(permitted,missingBefore.x,missingBefore.z),"FRONT damages a previously absent lane");
        check(WaveSevenFrontFootprint.contains(permitted,4.25,-1),"clipped edge does not hit");
        check(!WaveSevenFrontFootprint.contains(permitted,4.251,-1),"clipped edge overshoot");
        check(WaveSevenFrontFootprint.contains(permitted,7.99,0),"preserved genuinely warned lane does not hit");
        check(!WaveSevenFrontFootprint.contains(permitted,8.01,0),"newly covered terrain still hits");
        check(!WaveSevenFrontFootprint.contains(permitted,-.1,0),"behind FRONT still hits");
        check(WaveSevenFrontFootprint.intersection(warn,List.of()).isEmpty(),"empty revalidation published contact");
        check(WaveSevenFrontFootprint.intersection(warn,List.of(lane(0,-8))).isEmpty(),"reversed lane was accepted");
        check(WaveSevenFrontFootprint.intersection(warn,List.of(new Trace(0,66,0,8,66,0,.45f,.14f))).isEmpty(),"different deck matched strips");
        check(!WaveSevenFrontFootprint.contains(permitted, Double.NaN, 0),"nonfinite input was accepted");
        var stripes = new ArrayList<Trace>();
        for (int i=0;i<13;i++) stripes.add(new Trace(0,64,-6+(i+.5)*(12.0/13),10,64,-6+(i+.5)*(12.0/13),.4523f,.14f));
        check(WaveSevenFrontFootprint.intersection(stripes,stripes).size()==13,"widened or dropped original signed stripes");
        check(WaveSevenWardenCombat.inFront(origin,east,new Vec3(9.999,65.2,5.999)) &&
                !WaveSevenWardenCombat.inFront(origin,east,new Vec3(10.01,65.2,0)) &&
                !WaveSevenWardenCombat.inFront(origin,east,new Vec3(4,65.2,6.01)),"stock design not 12 across x 10 forward");
        System.out.println("W7_FRONT_CONTRACT PASS stock_12x10 clipped_warning=4.25 revalidated_lane=8 absent_lane=miss");
    }

    private static Trace lane(double side, double length) { return new Trace(0,64.4,side,length,64.4,side,.45f,.14f); }
    private static void check(boolean passed, String reason) { if (!passed) throw new AssertionError(reason); }
}
