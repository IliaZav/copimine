package me.copimine.endevent.domain;

import java.util.Map;
import java.util.UUID;

/** Server-side admission rule for player teleports during Wave 7. */
public final class RealitySplitPlayerTeleportPolicy {
    /**
     * Closed-room combat vertical band, without depending on Bukkit.
     *
     * <p>Sectored rooms are fought on a flat plane around the Core, so a player
     * may not climb arbitrarily far inside one room. An <em>open</em> arena
     * (a single merged chamber, which is how Wave 6's final arena and every
     * Wave 7 trial run) is bounded by the real arena cuboid in the adapter
     * instead: the arena has authored elevation, a five-block lift ring and
     * bosses that throw players upward, so applying the flat-room band there
     * blocked legitimate jumps and knockbacks every tick.</p>
     */
    public static final double MAX_VERTICAL_OFFSET = 3.0D;
    /** Recenter a player when knockback crosses the closed room's inner edge. */
    public static final double INNER_BOUNDARY_RECOVERY_BAND = 0.75D;

    private RealitySplitPlayerTeleportPolicy() {
    }

    /**
     * Return whether a player destination remains in their assigned room.
     * The Bukkit adapter performs world and exact arena checks; this method is
     * the deterministic room/generation-independent part that can be tested
     * without a live server.
     */
    public static boolean allows(UUID player,
                                 ChamberIsolationPolicy.Assignment assignment,
                                 double xOffset,
                                 double zOffset,
                                 double yOffset,
                                 boolean merged) {
        if (player == null || assignment == null
                || !assignment.chamberByPlayer().containsKey(player)
                || !finite(xOffset) || !finite(zOffset) || !finite(yOffset)) {
            return false;
        }
        if (openArena(assignment, merged)) {
            // One open arena: the adapter already validated the real arena
            // cuboid, so the closed-room radial and vertical bands do not
            // apply. Enforcing them here rejected valid jumps, knockbacks and
            // arena-edge movement.
            return true;
        }
        if (Math.abs(yOffset) > MAX_VERTICAL_OFFSET) {
            return false;
        }
        double radius = Math.hypot(xOffset, zOffset);
        if (!finite(radius) || radius < ChamberIsolationPolicy.INNER_RADIUS
                || radius > ChamberIsolationPolicy.OUTER_RADIUS) {
            return false;
        }
        int chamber = assignment.chamberByPlayer().getOrDefault(player, -1);
        return ChamberIsolationPolicy.containsPoint(chamber, xOffset, zOffset,
                assignment.chamberCount());
    }

    /**
     * Whether the roster counts as one open arena rather than isolated rooms.
     *
     * <p>{@link ChamberIsolationPolicy#assignOpenArena} is the Wave 7 assignment
     * and yields a single chamber; merging the last wave-6 room yields the
     * explicit {@code merged} flag. With no second room there is nothing to
     * isolate, and the arena cuboid is the only meaningful boundary.</p>
     */
    private static boolean openArena(ChamberIsolationPolicy.Assignment assignment, boolean merged) {
        return merged || assignment.chamberCount() <= 1;
    }

    /**
     * Return whether a rejected move is the specific knockback case that can
     * otherwise pin a player to the legal inner edge forever.  The caller
     * performs the actual server teleport; this pure predicate only identifies
     * an inward crossing from an assigned room into the neutral Core column.
     */
    public static boolean requiresInnerBoundaryRecovery(
            UUID player,
            ChamberIsolationPolicy.Assignment assignment,
            double fromXOffset,
            double fromZOffset,
            double toXOffset,
            double toZOffset,
            boolean merged) {
        if (player == null || assignment == null || openArena(assignment, merged)
                || !assignment.chamberByPlayer().containsKey(player)
                || !finite(fromXOffset) || !finite(fromZOffset)
                || !finite(toXOffset) || !finite(toZOffset)) {
            return false;
        }
        int chamber = assignment.chamberByPlayer().getOrDefault(player, -1);
        double fromRadius = Math.hypot(fromXOffset, fromZOffset);
        double toRadius = Math.hypot(toXOffset, toZOffset);
        if (!finite(fromRadius) || !finite(toRadius)
                || fromRadius < ChamberIsolationPolicy.INNER_RADIUS
                || fromRadius > ChamberIsolationPolicy.INNER_RADIUS
                + INNER_BOUNDARY_RECOVERY_BAND) {
            return false;
        }
        if (!ChamberIsolationPolicy.containsPoint(chamber, fromXOffset, fromZOffset,
                assignment.chamberCount())) {
            return false;
        }
        return toRadius < ChamberIsolationPolicy.INNER_RADIUS
                && toRadius < fromRadius - 0.000001D;
    }

    /**
     * Return whether a rejected move crosses either radial edge of a closed
     * room.  Both directions need the same recovery: replaying a legal outer
     * edge is just as capable of pinning a client as replaying the inner edge.
     */
    public static boolean requiresBoundaryRecovery(
            UUID player,
            ChamberIsolationPolicy.Assignment assignment,
            double fromXOffset,
            double fromZOffset,
            double toXOffset,
            double toZOffset,
            boolean merged) {
        return requiresInnerBoundaryRecovery(player, assignment,
                fromXOffset, fromZOffset, toXOffset, toZOffset, merged)
                || requiresOuterBoundaryRecovery(player, assignment,
                fromXOffset, fromZOffset, toXOffset, toZOffset, merged);
    }

    /** Return whether a rejected move crosses the closed room's outer edge. */
    public static boolean requiresOuterBoundaryRecovery(
            UUID player,
            ChamberIsolationPolicy.Assignment assignment,
            double fromXOffset,
            double fromZOffset,
            double toXOffset,
            double toZOffset,
            boolean merged) {
        if (player == null || assignment == null || openArena(assignment, merged)
                || !assignment.chamberByPlayer().containsKey(player)
                || !finite(fromXOffset) || !finite(fromZOffset)
                || !finite(toXOffset) || !finite(toZOffset)) {
            return false;
        }
        int chamber = assignment.chamberByPlayer().getOrDefault(player, -1);
        double fromRadius = Math.hypot(fromXOffset, fromZOffset);
        double toRadius = Math.hypot(toXOffset, toZOffset);
        if (!finite(fromRadius) || !finite(toRadius)
                || fromRadius < ChamberIsolationPolicy.OUTER_RADIUS
                - INNER_BOUNDARY_RECOVERY_BAND
                || fromRadius > ChamberIsolationPolicy.OUTER_RADIUS) {
            return false;
        }
        if (!ChamberIsolationPolicy.containsPoint(chamber, fromXOffset, fromZOffset,
                assignment.chamberCount())) {
            return false;
        }
        return toRadius > ChamberIsolationPolicy.OUTER_RADIUS
                && toRadius > fromRadius + 0.000001D;
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }
}
