package me.copimine.fabric.event;

import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GuardianLaneContractTest {
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    private static void near(Vec3 actual, Vec3 expected, String message) {
        check(actual.distanceToSqr(expected) <= 1e-14, message + " actual=" + actual);
    }

    public static void main(String[] args) {
        Vec3 muzzle = new Vec3(-18.5, 68.55, -34.42);
        for (var heading : new Vec3[] {
                new Vec3(1,0,0), new Vec3(-1,0.15,0), new Vec3(0,-0.23,1), new Vec3(0,0.21,-1)
        }) {
            var velocity = heading.normalize().scale(0.55);
            var warnedTip = muzzle.add(velocity.scale(1.37));
            var lane = GuardianLane.lock(muzzle, velocity, warnedTip);
            check(lane != null, "legal warned lane");
            near(lane.step(muzzle), muzzle.add(velocity), "unchanged launch speed");
            near(lane.step(muzzle.add(velocity)), warnedTip, "removed wall cannot extend advertised lane");
            near(lane.step(warnedTip), warnedTip, "old endpoint cannot be overshot by another tick");
            check(lane.finished(warnedTip), "retire at advertised endpoint");
        }
        check(GuardianLane.lock(muzzle, new Vec3(.55,0,0), muzzle.add(.299,0,0)) == null,
                "short unseen lane is never spawned");
        check(GuardianLane.lock(muzzle, new Vec3(.55,0,0), muzzle.add(.30,0,0)) == null,
                "same minimum as warning, inclusive with rounding tolerance");
        check(GuardianLane.lock(muzzle, new Vec3(.55,0,0), muzzle.add(-.4,0,0)) == null, "flipped lane");
        check(GuardianLane.lock(muzzle, new Vec3(.55,0,0), muzzle.add(.6,0,.2)) == null, "off-axis warning");
        check(GuardianLane.lock(muzzle, Vec3.ZERO, muzzle.add(1,0,0)) == null, "zero velocity");
        check(GuardianLane.lock(muzzle, new Vec3(.55,0,0), new Vec3(Double.NaN,0,0)) == null, "non-finite sample");
        var from = new Vec3(0,1,0);
        var to = new Vec3(.55,1,0);
        var wall = new AABB(.69,0,-.8,1.69,2,.8);
        var nearBody = new AABB(.61,0,-.3,1.21,1.8,.3);
        var farBody = new AABB(.70,0,-.3,1.30,1.8,.3);
        double wallT = WaveFourFlight.time(from,to,wall);
        double nearT = WaveFourFlight.time(from,to,nearBody);
        double farT = WaveFourFlight.time(from,to,farBody);
        check(WaveFourFlight.earlier(nearT,wallT), "body before wall in same step");
        check(!WaveFourFlight.earlier(farT,wallT), "body behind wall");
        check(!WaveFourFlight.earlier(wallT,wallT), "terrain owns ties");
        check(WaveFourFlight.prefer(nearT,new UUID(0,9),farT,new UUID(0,1)), "nearer beats roster order");
        check(!WaveFourFlight.prefer(farT,new UUID(0,1),nearT,new UUID(0,9)), "farther cannot steal nearer contact");
        System.out.println("GUARDIAN EARLY LANE PASS: pitch/yaw, fixed warning length, no hidden muzzle lane, first contact order");
    }
}
