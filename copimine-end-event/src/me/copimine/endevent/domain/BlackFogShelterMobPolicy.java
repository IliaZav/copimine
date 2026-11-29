package me.copimine.endevent.domain;

import java.util.Collection;
import java.util.function.BiPredicate;

/** Full-body shelter exclusion; the runtime supplies collision checks and owns movement. */
public final class BlackFogShelterMobPolicy {
    /**
     * How far the exit crawl may walk outward, in blocks.
     *
     * <p>A shelter is not always a one-block marker: the Wave 5 refuge is a
     * sealed room with an emerald floor and a barrier ring, sometimes cut into
     * the arena wall. A trapped mob can therefore have several blocks of solid
     * room around it, and the original 8-block crawl gave up, which raised
     * {@code WAVE5_SAFE_CHAMBER_MOB_NO_EXIT} and forced a whole-wave recovery.
     * The crawl is still bounded; it just has to clear the shelter's own
     * footprint plus its wall before it reaches open arena floor.</p>
     */
    public static final int MAX_EXIT_SEARCH_RADIUS = 16;

    private BlackFogShelterMobPolicy() { }
    public record Cell(int x, int z) { }

    public static boolean overlaps(double x, double z, double width, Collection<Cell> cells) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(width) || width <= 0) return true;
        double radius = width * .5 + .25;
        for (Cell cell : cells) {
            if (x + radius > cell.x() && x - radius < cell.x() + 1
                    && z + radius > cell.z() && z - radius < cell.z() + 1) return true;
        }
        return false;
    }

    public static Cell exit(double x, double z, double width, Collection<Cell> cells,
                            BiPredicate<Integer, Integer> walkable) {
        return exit(x, z, width, cells, walkable, MAX_EXIT_SEARCH_RADIUS);
    }

    /**
     * Bounded exit crawl with an explicit radius.
     *
     * @param maxRadius how many rings to search before giving up; finite and
     *                  non-negative, otherwise the default bound is used
     */
    public static Cell exit(double x, double z, double width, Collection<Cell> cells,
                            BiPredicate<Integer, Integer> walkable, int maxRadius) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(width) || width <= 0) return null;
        if (walkable == null) return null;
        if (!overlaps(x, z, width, cells)) return null;
        int limit = maxRadius < 0 ? MAX_EXIT_SEARCH_RADIUS : maxRadius;
        int originX = (int) Math.floor(x), originZ = (int) Math.floor(z);
        for (int radius = 1; radius <= limit; radius++) {
            Cell best = null;
            double bestDistance = Double.POSITIVE_INFINITY;
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                int cx = originX + dx, cz = originZ + dz;
                if (overlaps(cx + .5, cz + .5, width, cells) || !walkable.test(cx, cz)) continue;
                double distance = Math.pow(cx + .5 - x, 2) + Math.pow(cz + .5 - z, 2);
                if (distance < bestDistance) { bestDistance = distance; best = new Cell(cx, cz); }
            }
            if (best != null) return best;
        }
        return null;
    }
}
