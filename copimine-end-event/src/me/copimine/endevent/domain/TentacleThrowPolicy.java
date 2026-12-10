package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/** Computes a finite, readable launch before a tentacle locks its target. */
public final class TentacleThrowPolicy {
    public static final double HORIZONTAL_SPEED = 2.0D;
    /**
     * §12.2 "бросок мощный, высокий, далеко к внешнему краю арены". The owner
     * raised the authored arc again: the throw must now peak around 30 blocks
     * (the discrete simulation puts 2.54 at 30.0 blocks) so the body is thrown
     * in a monumental arc over the whole arena rather than a readable hop.
     * The arena's ~39-block headroom still bounds it: every candidate is
     * validated by {@link #hasSafeFlight}, and flat fallbacks remain for a low
     * ceiling, so the profile can never push a body into stone.
     */
    public static final double VERTICAL_SPEED = 2.54D;
    /** Bukkit health points: 10 points deal five hearts before armor/effects. */
    public static final double RELEASE_DAMAGE = 10.0D;
    private static final double HORIZONTAL_AIR_DRAG = 0.91D;
    private static final double VERTICAL_AIR_DRAG = 0.98D;
    private static final double GRAVITY_PER_TICK = 0.08D;
    private static final double MIN_DIRECTION_LENGTH = 0.001D;
    /** Player hitbox height, used to keep an eruption lift under the ceiling. */
    private static final double PLAYER_HEIGHT = 1.8D;
    /**
     * §12.3: tallest legal eruption apex. The shipped 0.98 impulse was an
     * unbounded guess; the lift is now chosen from the real headroom, capped at
     * this readable four-block rise.
     */
    private static final double MAX_ERUPTION_RISE = 4.0D;

    private TentacleThrowPolicy() {
    }

    /**
     * Official damage is restricted to active participants in boss combat;
     * the local texture showroom may exercise the same hit without an event roster.
     */
    public static boolean shouldApplyReleaseDamage(boolean activeBossParticipant,
                                                   boolean officialBossPhase,
                                                   boolean localTestBossShowroom) {
        return activeBossParticipant && officialBossPhase || localTestBossShowroom;
    }

    /** Exactly five hearts of health loss, clamped to the player's current health. */
    public static double healthAfterReleaseDamage(double healthBefore) {
        double before = Double.isFinite(healthBefore) ? Math.max(0.0D, healthBefore) : 0.0D;
        return Math.max(0.0D, before - RELEASE_DAMAGE);
    }

    public static Launch launch(double rootX, double rootZ, double targetX, double targetZ) {
        double safeRootX = finiteOrZero(rootX);
        double safeRootZ = finiteOrZero(rootZ);
        double dx = finiteOrZero(targetX) - safeRootX;
        double dz = finiteOrZero(targetZ) - safeRootZ;
        return launchAlong(dx, dz);
    }

    /**
     * Select a legal outward arc from the victim's current root. The measure
     * callback checks the entire flight and reports the measured landing
     * distance, or a negative value for a blocked trajectory.
     */
    public static Launch outward(double dx, double dz, double fallbackX, double fallbackZ,
                                 ToDoubleFunction<Launch> measure) {
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || measure == null) return null;
        if (Math.hypot(dx, dz) < MIN_DIRECTION_LENGTH) {
            dx = finiteOrZero(fallbackX);
            dz = finiteOrZero(fallbackZ);
        }
        double length = Math.hypot(dx, dz);
        if (length < MIN_DIRECTION_LENGTH) return null;
        double direction = Math.atan2(dz, dx);
        var candidates = new ArrayList<Launch>();
        for (double offset : new double[]{0D, .36D, -.36D, .72D, -.72D, 1.16D, -1.16D}) {
            double heading = direction + offset;
            for (double vertical : new double[]{1.12D, .88D, .62D, .42D}) {
                for (double speed : new double[]{2D, 1.75D, 1.50D, 1.25D, .95D, .65D}) {
                    candidates.add(new Launch(Math.cos(heading) * speed, vertical, Math.sin(heading) * speed));
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(TentacleThrowPolicy::estimatedHorizontalTravel).reversed());
        Launch best = null;
        double farthest = 0D;
        for (Launch candidate : candidates) {
            double distance = measure.applyAsDouble(candidate);
            if (distance > farthest && distance <= 26D) {
                best = candidate;
                farthest = distance;
            }
            if (farthest >= 25.75D) break;
        }
        return best;
    }

    /** Launch radially away from the arena center so a caught player is sent toward the wall. */
    public static Launch launchTowardArenaEdge(double arenaCenterX, double arenaCenterZ,
                                               double originX, double originZ) {
        double dx = finiteOrZero(originX) - finiteOrZero(arenaCenterX);
        double dz = finiteOrZero(originZ) - finiteOrZero(arenaCenterZ);
        return launchAlong(dx, dz);
    }

    /**
     * A11/V7-89: how much a committed throw must carry the target away from the
     * boss, in blocks. A throw is a shot, not a nudge: a landing that barely
     * clears the body is a miss for the player, however legal its lane.
     */
    public static final double MIN_THROW_DISTANCE = 6.0D;
    /**
     * A11/V7-89: sideways deviation allowed from the boss-to-target heading.
     * A 180-degree reversal looks like the gag is grabbing the player *to* the
     * boss, and a short throw reads as a drop, so the correction search is
     * bounded by angle and by an honest distance gain.
     */
    public static final double MAX_DIRECTION_DEVIATION = Math.PI / 2D;

    /**
     * A11/V7-89: does this landing really carry the target away?
     *
     * <p>The boss is not a fixed turret, so "away" is measured from the boss to
     * the player at release, not from the arena centre. A landing must keep
     * that heading to within {@link #MAX_DIRECTION_DEVIATION} and must end
     * farther from the boss than the target stands now (plus the minimum throw
     * distance once there is room for it). Zero vectors and non-finite input are
     * rejected instead of guessed.</p>
     */
    public static boolean carriesTargetAway(double bossX, double bossZ,
                                            double targetX, double targetZ,
                                            double landingX, double landingZ) {
        if (!Double.isFinite(bossX) || !Double.isFinite(bossZ) || !Double.isFinite(targetX)
                || !Double.isFinite(targetZ) || !Double.isFinite(landingX)
                || !Double.isFinite(landingZ)) return false;
        double awayX = targetX - bossX, awayZ = targetZ - bossZ;
        double away = Math.hypot(awayX, awayZ);
        if (away < MIN_DIRECTION_LENGTH) return false;
        double flyX = landingX - targetX, flyZ = landingZ - targetZ;
        double fly = Math.hypot(flyX, flyZ);
        if (fly < MIN_DIRECTION_LENGTH) return false;
        double cos = (awayX * flyX + awayZ * flyZ) / (away * fly);
        if (cos < Math.cos(MAX_DIRECTION_DEVIATION)) return false;
        double landed = Math.hypot(landingX - bossX, landingZ - bossZ);
        // Always farther from the boss, and on a real throw an honest push.
        return landed > away && landed - away >= MIN_THROW_DISTANCE;
    }

    private static Launch launchAlong(double dx, double dz) {
        double length = Math.hypot(dx, dz);
        if (!Double.isFinite(length) || length < MIN_DIRECTION_LENGTH) {
            dx = 0.0D;
            dz = 1.0D;
            length = 1.0D;
        }
        return new Launch(dx / length * HORIZONTAL_SPEED, VERTICAL_SPEED,
                dz / length * HORIZONTAL_SPEED);
    }

    /** Largest upward impulse whose discrete apex stays below the available headroom. */
    public static double liftSpeedForClearance(double clearRise, double maximumRise) {
        if (!Double.isFinite(clearRise) || !Double.isFinite(maximumRise)) return 0D;
        double height = Math.min(clearRise, maximumRise);
        if (height < .25D) return 0D;
        double low = 0D;
        double high = 1.25D;
        for (int step = 0; step < 16; step++) {
            double speed = (low + high) * .5D;
            if (verticalApex(speed) <= height) low = speed;
            else high = speed;
        }
        return low;
    }

    /**
     * §12.3 eruption lift: full strength on the centre cell, tapering to the rim,
     * and always clipped by the real headroom above the victim's head so a low
     * ceiling can refuse the launch instead of pushing a body into stone.
     *
     * @param headroomBlocks  free blocks between the victim's feet and the ceiling
     * @param distanceFromCentre horizontal distance from the erupting centre
     * @param radius          footprint radius of the eruption
     * @return upward impulse in blocks/tick; 0 means "do not launch"
     */
    public static double eruptionImpulse(double headroomBlocks, double distanceFromCentre,
                                         double radius) {
        if (!Double.isFinite(headroomBlocks) || !Double.isFinite(distanceFromCentre)
                || !Double.isFinite(radius) || radius <= 0D) return 0D;
        double headroom = Math.max(0D, Math.min(8D, headroomBlocks));
        double taper = 1D - 0.6D * Math.max(0D, Math.min(1D, distanceFromCentre / radius));
        // Keep the victim's head below the ceiling: the body is ~1.8 blocks and
        // a half-block safety margin avoids clipping the crown into the block.
        double clear = (headroom - PLAYER_HEIGHT - 0.5D) * taper;
        if (clear < 0.25D) return 0D;
        return liftSpeedForClearance(clear, MAX_ERUPTION_RISE);
    }

    public static double verticalApex(double impulse) {
        if (!Double.isFinite(impulse) || impulse <= 0D) return 0D;
        double height = 0D;
        double speed = impulse;
        while (speed > 0D) {
            height += speed;
            speed = (speed - GRAVITY_PER_TICK) * VERTICAL_AIR_DRAG;
        }
        return height;
    }

    /**
     * Longest supported flight. The authored 30-block throw needs ~56 ticks;
     * the old 40-tick window would have rejected the apex and silently fallen
     * back to a flat arc, so the whole ballistic envelope is validated instead.
     */
    private static final int MAX_FLIGHT_TICKS = 80;

    /** Approximate the player landing distance using vanilla air drag and gravity. */
    public static double estimatedHorizontalTravel(Launch launch) {
        if (launch == null || !launch.isFinite()) {
            return 0.0D;
        }
        double height = 0.0D;
        double verticalSpeed = launch.y();
        double horizontalSpeed = launch.horizontalLength();
        double distance = 0.0D;
        for (int tick = 0; tick < MAX_FLIGHT_TICKS; tick++) {
            distance += horizontalSpeed;
            height += verticalSpeed;
            if (tick > 0 && height <= 0.0D) {
                return distance;
            }
            horizontalSpeed *= HORIZONTAL_AIR_DRAG;
            verticalSpeed = (verticalSpeed - GRAVITY_PER_TICK) * VERTICAL_AIR_DRAG;
        }
        return distance;
    }

    /**
     * Return the strongest candidate whose landing is safe.  Terrain checks
     * are not monotonic with launch strength, so binary search can converge
     * on a tiny impulse even when a stronger, safe landing exists farther
     * along the same ray.
     */
    public static Launch strongestSafeLaunch(Launch launch, Predicate<Launch> landingIsSafe,
                                             double minimumHorizontalSpeed) {
        if (launch == null || !launch.isFinite() || landingIsSafe == null
                || !Double.isFinite(minimumHorizontalSpeed) || minimumHorizontalSpeed < 0.0D) {
            return null;
        }
        double requestedSpeed = launch.horizontalLength();
        if (requestedSpeed < minimumHorizontalSpeed || requestedSpeed <= 0.0D) {
            return null;
        }
        double minimumScale = minimumHorizontalSpeed / requestedSpeed;
        int attempts = (int) Math.ceil((1.0D - minimumScale) / 0.05D);
        for (int attempt = 0; attempt <= attempts; attempt++) {
            double scale = Math.max(minimumScale, 1.0D - attempt * 0.05D);
            Launch candidate = launch.withHorizontalScale(scale);
            if (candidate.horizontalLength() + 1.0E-9D >= minimumHorizontalSpeed
                    && landingIsSafe.test(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    @FunctionalInterface
    public interface FlightClearance {
        boolean clear(double x, double y, double z, boolean landing);
    }

    public static boolean hasSafeFlight(Launch launch, double floorOffset, FlightClearance clearance) {
        if (launch == null || !launch.isFinite() || !Double.isFinite(floorOffset)
                || floorOffset > 0D || floorOffset < -12D || clearance == null
                || launch.horizontalLength() > HORIZONTAL_SPEED + 1.0E-8D
                || Math.abs(launch.y()) > VERTICAL_SPEED) return false;
        double x = 0D, y = 0D, z = 0D;
        double vx = launch.x(), vy = launch.y(), vz = launch.z();
        for (int tick = 0; tick < MAX_FLIGHT_TICKS; tick++) {
            boolean landsThisTick = vy < 0D && y + vy <= floorOffset;
            double fraction = landsThisTick ? (floorOffset - y) / vy : 1D;
            int slices = Math.max(1, (int) Math.ceil(Math.max(Math.hypot(vx, vz), Math.abs(vy)) * fraction * 2D));
            for (int slice = 1; slice <= slices; slice++) {
                double t = fraction * slice / slices;
                boolean landing = landsThisTick && slice == slices;
                if (!clearance.clear(x + vx * t, landing ? floorOffset : y + vy * t, z + vz * t, landing)) return false;
                if (landing) return true;
            }
            x += vx;
            y += vy;
            z += vz;
            vx *= HORIZONTAL_AIR_DRAG;
            vz *= HORIZONTAL_AIR_DRAG;
            vy = (vy - GRAVITY_PER_TICK) * VERTICAL_AIR_DRAG;
        }
        return false;
    }

    private static double finiteOrZero(double value) {
        return Double.isFinite(value) ? value : 0.0D;
    }

    public record Launch(double x, double y, double z) {
        public Launch {
            x = finiteOrZero(x);
            y = finiteOrZero(y);
            z = finiteOrZero(z);
        }

        public double horizontalLength() {
            return Math.hypot(x, z);
        }

        public Launch withHorizontalScale(double scale) {
            double safeScale = Double.isFinite(scale) ? Math.max(0.0D, Math.min(1.0D, scale)) : 0.0D;
            return new Launch(x * safeScale, y, z * safeScale);
        }

        public boolean isFinite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }
    }
}
