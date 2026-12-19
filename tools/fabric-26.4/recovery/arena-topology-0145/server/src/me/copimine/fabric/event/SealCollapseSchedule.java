package me.copimine.fabric.event;

/** Presentation pacing for the existing eight journal-owned ribs. Absolute age is never altered. */
public final class SealCollapseSchedule {
    private static final int[] BEATS = {120, 132, 142, 146, 153, 161, 193, 204};

    private SealCollapseSchedule() {}

    public static int targetRibs(int sceneAge) {
        int n = 0;
        while (n < BEATS.length && sceneAge >= BEATS[n]) n++;
        return n;
    }

    /** Input for the pinned (age - 108) * 8 / 96, clamped to 0..8 extraction seam. */
    public static int countInputAge(int sceneAge) {
        return 108 + 12 * targetRibs(sceneAge);
    }
}
