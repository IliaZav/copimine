package me.copimine.endevent.domain;

/**
 * One authoritative opening clock per wave, independent of the three combat groups.
 *
 * <p>Owner decision 2026-11-29: the Wave 2 opening is exactly 360 server ticks
 * at 20 TPS (18 seconds) and is a single rising scene, not the old ten-second
 * profile stretched. The scene stages are the approved beat sheet:</p>
 *
 * <pre>
 *   0-40t    calm, darkening Core, spatial pulses
 *   40-100t  vertical rift, first Observer materialises
 *   100-200t council of Observers gathers (about 70, or the 50 variant)
 *   200-260t directed gaze at the current legal staged participant
 *   260-320t collective scream and volumetric shockwave
 *   320-360t hunt preparation, combat music, no combat body yet
 *   360t     exactly one first group and the first legal combat mark
 * </pre>
 *
 * <p>The combat mark epoch is deliberately separate from this clock: the
 * first full 400-tick mark interval starts only when the first real group is
 * released, so the intro never consumes part of it.</p>
 */
public final class WaveTwoCinematicPolicy {
    public static final int TICKS_PER_SECOND = 20;
    public static final int INTRO_TICKS = 360;
    public static final long INTRO_MILLIS = INTRO_TICKS * 1_000L / TICKS_PER_SECOND;

    public static final int CALM_START_TICK = 0;
    public static final int RIFT_START_TICK = 40;
    public static final int COUNCIL_START_TICK = 100;
    public static final int GAZE_START_TICK = 200;
    public static final int SCREAM_START_TICK = 260;
    public static final int HUNT_PREP_START_TICK = 320;
    public static final int ADMISSION_TICK = INTRO_TICKS;

    public static final long RIFT_START_MILLIS = tickMillis(RIFT_START_TICK);
    public static final long COUNCIL_START_MILLIS = tickMillis(COUNCIL_START_TICK);
    public static final long GAZE_START_MILLIS = tickMillis(GAZE_START_TICK);
    public static final long SCREAM_START_MILLIS = tickMillis(SCREAM_START_TICK);
    public static final long HUNT_PREP_START_MILLIS = tickMillis(HUNT_PREP_START_TICK);

    /** Presentation stages 0..5; 6 means the intro is complete. */
    public static final int STAGE_COUNT = 6;

    private WaveTwoCinematicPolicy() { }

    public static long tickMillis(int ticks) {
        return Math.max(0, ticks) * 1_000L / TICKS_PER_SECOND;
    }

    /** Elapsed scene time, bounded to the exact 360-tick intro. */
    public static long age(long startedAtMillis, long nowMillis) {
        if (startedAtMillis <= 0L || nowMillis < startedAtMillis) return 0L;
        return Math.min(INTRO_MILLIS, nowMillis - startedAtMillis);
    }

    /** Complete intro: the first real group may be admitted exactly once. */
    public static boolean combatReady(long startedAtMillis, long nowMillis) {
        return startedAtMillis > 0L && age(startedAtMillis, nowMillis) >= INTRO_MILLIS;
    }

    /** Stage index 0..5 for a scene age; 6 once the intro is complete. */
    public static int stageAt(long ageMillis) {
        long bounded = Math.max(0L, ageMillis);
        if (bounded >= INTRO_MILLIS) return STAGE_COUNT;
        if (bounded >= HUNT_PREP_START_MILLIS) return 5;
        if (bounded >= SCREAM_START_MILLIS) return 4;
        if (bounded >= GAZE_START_MILLIS) return 3;
        if (bounded >= COUNCIL_START_MILLIS) return 2;
        if (bounded >= RIFT_START_MILLIS) return 1;
        return 0;
    }

    /**
     * Monotonic scene beat 0..6 for the server cue ticker. Beat 6 is the
     * admission boundary itself, so a delayed tick skips stale cues instead of
     * replaying the whole intro sound track at once.
     */
    public static int dueBeat(long ageMillis) {
        return stageAt(ageMillis);
    }

    public static int restoreTicks(String saved, int groupsAlreadySpawned) {
        if (groupsAlreadySpawned > 0) return INTRO_TICKS;
        if (saved == null || !saved.matches("[0-9]{1,3}")) return 0;
        return Math.min(INTRO_TICKS, Integer.parseInt(saved));
    }

    /** Restart recovery: an already released group never replays the scene. */
    public static long restoreStart(String persisted, long nowMillis, int groupsAlreadySpawned) {
        if (persisted == null || persisted.isBlank())
            return groupsAlreadySpawned > 0 ? Math.max(1L, nowMillis - INTRO_MILLIS) : nowMillis;
        long started = Long.parseLong(persisted);
        if (started <= 0L || started > nowMillis)
            throw new IllegalArgumentException("Wave 2 intro clock is outside the current timeline");
        return started;
    }

    /**
     * Separate combat epoch. It starts only when the first real group is
     * admitted, so the whole first 20-second mark interval belongs to combat.
     *
     * <p>Legacy snapshots that already had live groups but no combat stamp get
     * the intro deadline as a conservative start; they never replay the scene
     * and never grant a fresh interval by reconnecting.</p>
     */
    public static long restoreCombatStart(String saved, long introStarted, int groups, long now) {
        if (saved != null && saved.matches("[0-9]{1,18}")) {
            long at = Long.parseLong(saved);
            if (at > 0L && at <= now) return at;
        }
        return groups > 0 ? Math.min(now, Math.max(1L, introStarted + INTRO_MILLIS)) : 0L;
    }
}
