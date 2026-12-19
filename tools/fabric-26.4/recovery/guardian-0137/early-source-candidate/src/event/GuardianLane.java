package me.copimine.fabric.event;

import net.minecraft.world.phys.Vec3;

/** One warning ray and its immutable physical ceiling for a Guardian projectile. */
record GuardianLane(Vec3 velocity, Vec3 tip) {
    private static final double EPS = 1e-9;
    private static final double MIN_WARNED_DISTANCE = 0.3;

    static GuardianLane lock(Vec3 muzzle, Vec3 velocity, Vec3 tip) {
        if (!finite(muzzle) || !finite(velocity) || !finite(tip)) return null;
        double speed = velocity.length();
        if (speed <= EPS || !Double.isFinite(speed)) return null;
        Vec3 ray = tip.subtract(muzzle);
        double along = ray.dot(velocity) / speed;
        if (!Double.isFinite(along) || along <= MIN_WARNED_DISTANCE + EPS
                || ray.distanceToSqr(velocity.scale(along / speed)) > EPS) return null;
        return new GuardianLane(velocity, tip);
    }

    Vec3 step(Vec3 from) {
        return step(from, velocity, tip);
    }

    static Vec3 step(Vec3 from, Vec3 velocity, Vec3 tip) {
        if (finished(from, velocity, tip)) return from;
        Vec3 next = from.add(velocity);
        return finished(next, velocity, tip) ? tip : next;
    }

    boolean finished(Vec3 at) {
        return finished(at, velocity, tip);
    }

    static boolean finished(Vec3 at, Vec3 velocity, Vec3 tip) {
        return tip.subtract(at).dot(velocity) <= EPS;
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
}
