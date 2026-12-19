package me.copimine.fabric;

import static me.copimine.fabric.SealTentacleStrikePose.*;

public final class StrikePoseTest {
    public static void main(String[] args) {
        var f = new SealTentacleStrikeFrame(5, 6, 100, 8, SealTentacleStrikeFrame.START, "minecraft:overworld", 0, 72, 0, 0, 15);
        var atWarn = sample(f, 28);
        var floor = grounded(f);
        check(atWarn.size() == JOINTS && floor.size() == JOINTS, "12 articulated joints");
        check(atWarn.getLast().y() - floor.getLast().y() > 10, "clear huge overhead windup");
        check(sample(f, WARN + DROP).equals(floor), "impact footprint and visible chain coincide");
        check(atWarn.equals(sample(f, 28)), "deterministic fixed yaw and origin");
        check(floor.getLast().x() > 14 && Math.abs(floor.getLast().z()) < 2, "visible threatening reach");
        check(sweptHits(f, 34, 36, new Box(7.7,72,-.3,8.3,73.8,.3)), "on-lane player hit");
        check(!sweptHits(f, 34, 36, new Box(7.7,72,2.4,8.3,73.8,3)), "sidestep safe");
        check(!sweptHits(f, 34, 36, new Box(7.7,82,-.3,8.3,83.8,.3)), "no unbounded vertical lane hit");
        check(!sweptHits(f, 12, 14, new Box(1,72,-.3,2,73.8,.3)), "warning no damage");
        check(!sweptHits(f, 40, 42, new Box(7.7,72,-.3,8.3,73.8,.3)), "recovery no damage");
        var a = new Joint(0,0,0,1.10);
        var b = new Joint(8,0,0,.24);
        check(!touches(a,b,new Box(8,.44,0,8.1,.5,.1),0), "taper not base radius at tip");
        check(touches(a,b,new Box(8,.22,-.01,8.01,.26,.01),0), "taper clips actual tip");
        var across = new Box(1.9,-.15,-.15,2.1,.15,.15);
        check(sweptBone(new Joint(0,0,2,.25),new Joint(4,0,2,.25),
                        new Joint(0,0,-2,.25),new Joint(4,0,-2,.25),across), "between ticks contact");
        check(!sweptBone(new Joint(0,0,2,.25),new Joint(4,0,2,.25),
                         new Joint(0,0,-2,.25),new Joint(4,0,-2,.25),
                         new Box(1.9,1,-.15,2.1,1.2,.15)), "swept broad phase does not hit outside skin");
        var turned = new SealTentacleStrikeFrame(5,6,100,8,SealTentacleStrikeFrame.START,
            "minecraft:overworld",2_000_000,72,-2_000_000,Math.PI/2,15);
        var rotated = grounded(turned);
        for(int i=0;i<JOINTS;i++) {
            var j=floor.get(i);var q=rotated.get(i);
            check(Math.abs((q.x()-2_000_000)+j.z())<3e-9&&Math.abs((q.z()+2_000_000)-j.x())<3e-9&&
                q.y()==j.y()&&q.radius()==j.radius(),"rotation/translation invariant");
            if(i>0) {
                var old=floor.get(i-1);
                check(Math.abs(Math.hypot(j.x()-old.x(),Math.hypot(j.y()-old.y(),j.z()-old.z()))-15.0/11)<1e-12,
                    "exact kinematic bone length on keyframes");
            }
        }
        check(sweptHits(turned,34,36,new Box(1_999_999.7,72,-1_999_992.3,2_000_000.3,73.8,-1_999_991.7)),
            "swept contact at distant translated/rotated coordinates");
        System.out.println("SEAL_TENTACLE_POSE_PASS 12joints=true warning_drop_recover=true fair_sidestep=true swept_taper=true invariant_transforms=true");
    }
    private static void check(boolean ok,String name){if (!ok) throw new AssertionError(name);}
}
