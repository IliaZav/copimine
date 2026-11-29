package me.copimine.client;

/**
 * Pure presentation clock. The signed wave age, never a group timer, owns this
 * sequence.
 *
 * <p>Owner decision 2026-11-29: exactly 360 server ticks (18 seconds). The six
 * approved stages are calm -> vertical rift and first Observer -> council ->
 * directed gaze -> collective scream -> hunt preparation. The client only
 * interpolates the authoritative signed age; it never runs a second gameplay
 * timer.</p>
 */
final class WaveTwoCinematicTimeline {
    static final long INTRO_MILLIS = 18_000L;
    static final long RIFT_START_MILLIS = 2_000L;
    static final long COUNCIL_START_MILLIS = 5_000L;
    static final long GAZE_START_MILLIS = 10_000L;
    static final long EYES_DARKEN_MILLIS = 12_200L;
    static final long SCREAM_MILLIS = 13_000L;
    static final long SCREAM_END_MILLIS = 16_000L;
    static final long HUNT_PREP_MILLIS = 16_000L;
    /** Stage 1 shows only the first Observer; the council fills to this age. */
    static final long FIELD_START_MILLIS = RIFT_START_MILLIS;
    static final long FIELD_FULL_MILLIS = GAZE_START_MILLIS;
    static final int STAGE_COUNT = 6;

    private WaveTwoCinematicTimeline() { }

    /** Stage 0..5, or 6 once the 18-second scene is complete. */
    static int stage(long age) {
        if (age < 0L) return 0;
        if (age >= INTRO_MILLIS) return STAGE_COUNT;
        if (age >= HUNT_PREP_MILLIS) return 5;
        if (age >= SCREAM_MILLIS) return 4;
        if (age >= GAZE_START_MILLIS) return 3;
        if (age >= COUNCIL_START_MILLIS) return 2;
        if (age >= RIFT_START_MILLIS) return 1;
        return 0;
    }

    /** Only the first Observer exists during the rift stage. */
    static boolean firstObserverVisible(long age) { return stage(age) == 1; }
    /** Observers turn toward the marked player during the directed-gaze stage. */
    static boolean gazing(long age) { return age >= GAZE_START_MILLIS && age < INTRO_MILLIS; }
    static boolean screaming(long age) { return age >= SCREAM_MILLIS && age < SCREAM_END_MILLIS; }
    static boolean combatReady(long age) { return age >= INTRO_MILLIS; }

    static int visibleCount(long age, int population) {
        if (age < RIFT_START_MILLIS || population <= 0) return 0;
        if (age < COUNCIL_START_MILLIS) return Math.min(population, 1);
        if (age >= FIELD_FULL_MILLIS) return population;
        int revealed = 1 + (int) ((age - COUNCIL_START_MILLIS) * (population - 1L)
                / (FIELD_FULL_MILLIS - COUNCIL_START_MILLIS));
        return Math.max(1, Math.min(population, revealed));
    }

    static long appearanceMillis(int index, int population) {
        if (index <= 0) return RIFT_START_MILLIS;
        if (population <= 1) return RIFT_START_MILLIS;
        return COUNCIL_START_MILLIS + (index - 1L) * (FIELD_FULL_MILLIS - COUNCIL_START_MILLIS)
                / (population - 1L);
    }

    // Pinned vanilla minecraft:invert uses InverseAmount=.8, not full color inversion.
    static float shaderStrength(long age) { return 0.8F * smooth((age - SCREAM_MILLIS) / 2_450.0F); }
    static float darknessStrength(long age) {
        return 0.45F * smooth((age - EYES_DARKEN_MILLIS) / 1_100.0F)
                * (1.0F - smooth((age - SCREAM_END_MILLIS) / 1_200.0F));
    }
    /** Skip stale queued appearances after a slow frame instead of bursting dozens of sounds. */
    static int firstAudibleAppearance(int previousCount, int currentCount) {
        return Math.max(previousCount, currentCount - 2);
    }
    static boolean screamCue(long previousAge, long age) {
        return previousAge < SCREAM_MILLIS && age >= SCREAM_MILLIS && age < SCREAM_END_MILLIS;
    }
    static int parseIntroAge(String value) {
        if (value == null || value.isEmpty()) return 0;
        if (!value.matches("intro-age=[0-9]{1,5}")) return -1;
        int age = Integer.parseInt(value.substring(10));
        return age <= INTRO_MILLIS ? age : -1;
    }
    private static float smooth(float value) {
        float bounded = Math.max(0.0F, Math.min(1.0F, value));
        return bounded * bounded * (3.0F - 2.0F * bounded);
    }
}
