package me.copimine.endevent.domain;

/**
 * Server-authoritative boundary used while the Last Seal square is being
 * restored (master V7 §20.11.4, acceptance V7-43).
 *
 * <p>The restored square is rebuilt inside one server tick, but a client can
 * still send a stale movement/pearl/teleport packet in the following ticks. A
 * pure physical wall is not a containment guarantee for those cases, so the
 * event keeps a short-lived virtual seal around the restored footprint. The
 * seal is deliberately tiny and bounded: it only blocks a player already
 * standing inside the square from leaving it, never damages, never pulls and
 * never restricts players outside the affected volume.</p>
 */
public final class RestorationSealPolicy {
    /** Bounded settling window; long enough to reject stale client packets. */
    public static final int SEAL_TICKS = 100;

    private RestorationSealPolicy() {
    }

    /** Inclusive block rectangle with a vertical band. */
    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public Bounds {
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                throw new IllegalArgumentException("invalid seal bounds");
            }
        }

        /**
         * A body is inside when its feet are in the restored horizontal square
         * and its vertical position is inside the floor/ceiling band. One block
         * of tolerance covers a body standing on the restored floor.
         */
        public boolean containsBody(double x, double y, double z) {
            return x >= minX && x < maxX + 1.0D
                    && z >= minZ && z < maxZ + 1.0D
                    && y >= minY - 1.0D && y <= maxY + 2.0D;
        }

        public boolean outside(double x, double z) {
            return x < minX || x >= maxX + 1.0D
                    || z < minZ || z >= maxZ + 1.0D;
        }
    }

    /** True only when a sealed player is trying to cross the restored edge. */
    public static boolean blocksTransition(Bounds bounds, double fromX, double fromZ,
                                           double toX, double toZ) {
        if (bounds == null) {
            return false;
        }
        return !bounds.outside(fromX, fromZ) && bounds.outside(toX, toZ);
    }

    /** A teleport may never carry a sealed player outside the square. */
    public static boolean blocksTeleport(Bounds bounds, double toX, double toZ) {
        return bounds != null && bounds.outside(toX, toZ);
    }

    /**
     * A seal is only started for a real restoration. The caller supplies the
     * exact restored square, so an unrelated outer-ring spectator is never
     * captured by a stale horizontal radius.
     */
    public static boolean shouldSeal(Bounds bounds, double x, double y, double z) {
        return bounds != null && bounds.containsBody(x, y, z);
    }
}
