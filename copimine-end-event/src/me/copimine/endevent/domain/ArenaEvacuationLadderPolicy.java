package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Deterministic distinct landing offsets for the arena-restore evacuation.
 *
 * <p>Master V7 §20.11.3 requires the 2/5/10/11/20 players caught in the outer
 * ring, on a future wall or mid-jump to be spread over several verified free
 * spots inside the restored square, not stacked on one landing cell. This pure
 * policy produces that ordered ladder; the Bukkit caller still validates every
 * candidate against the real floor/headroom and the cells it is about to
 * restore before teleporting anyone.</p>
 */
public final class ArenaEvacuationLadderPolicy {

    /** Hard cap so one restore can never allocate an unbounded landing list. */
    public static final int MAX_OFFSETS = 64;

    private ArenaEvacuationLadderPolicy() {
    }

    /**
     * Offsets ordered from the authored landing outward: radius, then manhattan
     * distance, then Z, then X. The first entry is always {@code {0, 0}}.
     *
     * @param halfExtent maximum absolute offset on either horizontal axis
     * @param maximum    requested number of offsets
     * @return immutable list of distinct {@code {dx, dz}} pairs
     */
    public static List<int[]> offsetsWithin(int halfExtent, int maximum) {
        int limit = Math.max(0, Math.min(halfExtent, MAX_OFFSETS));
        int cap = Math.max(0, Math.min(maximum, MAX_OFFSETS));
        List<int[]> all = new ArrayList<>((2 * limit + 1) * (2 * limit + 1));
        for (int dz = -limit; dz <= limit; dz++) {
            for (int dx = -limit; dx <= limit; dx++) {
                all.add(new int[]{dx, dz});
            }
        }
        all.sort(Comparator
                .comparingInt((int[] offset) -> Math.max(Math.abs(offset[0]), Math.abs(offset[1])))
                .thenComparingInt(offset -> Math.abs(offset[0]) + Math.abs(offset[1]))
                .thenComparingInt(offset -> offset[1])
                .thenComparingInt(offset -> offset[0]));
        return List.copyOf(all.subList(0, Math.min(cap, all.size())));
    }

    /** True when an offset still stays inside the given half-extent. */
    public static boolean inside(int dx, int dz, int halfExtent) {
        return Math.abs(dx) <= halfExtent && Math.abs(dz) <= halfExtent;
    }
}
