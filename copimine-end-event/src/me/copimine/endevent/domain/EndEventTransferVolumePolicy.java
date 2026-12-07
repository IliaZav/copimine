package me.copimine.endevent.domain;

/**
 * V7-80 (audit A02): the region one client may be transferred into.
 *
 * <p>The bridge announces a bounded region at {@code CONTEXT_BIND} and the
 * client refuses any later re-bind of the same generation that moves it. The
 * server used to extend the region when the Last Seal hall finished opening,
 * so the client logged {@code End Event context reassertion changed the active
 * arena bounds} and stopped applying data until the next full bind.</p>
 *
 * <p>The authored hall is carved from the plan the attempt already owns, so its
 * radius is known before the reveal. The transfer volume is therefore the
 * arena square united with every radius the present plan will ever take, and it
 * is computed once per generation. Coordinates are inclusive; the vertical
 * minimum also has to cover the hall descent so a player falling into the room
 * is never dropped for leaving the transfer volume.</p>
 */
public final class EndEventTransferVolumePolicy {
    private EndEventTransferVolumePolicy() {
    }

    /** One attempted volume: the arena and the authored hall it can become. */
    public record Volume(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public Volume {
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                throw new IllegalArgumentException("an inverted transfer volume is never valid");
            }
        }

        public int width() {
            return maxX - minX;
        }
    }

    /** The plan the attempt is running with: centre and radius of the hall. */
    public record Hall(int x, int z, int radius, int floor, int rescueY) {
    }

    /**
     * The single volume this attempt may ever occupy. With no plan the volume
     * is the arena square alone; with a plan it covers the whole authored hall
     * before the reveal as well as after it.
     */
    public static Volume of(int arenaMinX, int arenaMinY, int arenaMinZ,
                            int arenaMaxX, int arenaMaxY, int arenaMaxZ, Hall hall) {
        int minX = arenaMinX, minY = arenaMinY, minZ = arenaMinZ;
        int maxX = arenaMaxX, maxY = arenaMaxY, maxZ = arenaMaxZ;
        if (hall != null) {
            if (hall.radius() <= 0) {
                throw new IllegalArgumentException("a hall without a radius cannot be transferred");
            }
            minX = Math.min(minX, hall.x() - hall.radius());
            maxX = Math.max(maxX, hall.x() + hall.radius());
            minZ = Math.min(minZ, hall.z() - hall.radius());
            maxZ = Math.max(maxZ, hall.z() + hall.radius());
            minY = Math.min(minY, Math.min(hall.floor(), hall.rescueY()));
        }
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("the transfer volume is inverted");
        }
        return new Volume(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * The volume has to be the same object for one generation. Re-binding the
     * same generation with another volume is exactly what the client rejects.
     */
    public static boolean stableForGeneration(Volume alreadyBound, Volume proposed) {
        if (alreadyBound == null) return true;
        return alreadyBound.equals(proposed);
    }
}
