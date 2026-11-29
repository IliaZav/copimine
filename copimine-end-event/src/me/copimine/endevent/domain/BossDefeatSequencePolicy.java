package me.copimine.endevent.domain;

/**
 * Deterministic timeline for the Guardian's epic defeat presentation (master
 * V7 §20.10, extended acceptance V7-41).
 *
 * <p>The old path played a single two-second {@code Dying2} clip and then
 * removed the body. §20.10 requires a staged death: a stagger, a kneel, a
 * violent crack/flash, and a final disintegration whose energy streams back to
 * the Core. The total presentation has to stay inside the owner's 12–20 second
 * direction, and every stage must be a real authored clip, not a stretched
 * timer.</p>
 *
 * <p>This class owns only server ticks and clip identities. It never touches a
 * world, an entity or a scheduler, so the exact sequence can be replayed in a
 * test without a running server. Health reaches zero at
 * {@link #HEALTH_COMMIT_TICK}, after the three model clips have been shown; the
 * remaining ticks are non-damaging energy visuals that may run while the arena
 * restores. A crash before that tick is still covered by the durable
 * {@code end_event_boss_current_defeat_pending} marker, so a restart finalizes
 * the already-authoritative victory exactly once.</p>
 */
public final class BossDefeatSequencePolicy {
    /** Stagger: the Guardian loses its stance while rift cracks open. 3.0 s. */
    public static final int STAGGER_TICKS = 60;
    /** Kneel: the body sinks and energy starts leaving the chest. 4.0 s. */
    public static final int KNEEL_TICKS = 80;
    /** Shatter: the final non-damaging flash and the body collapses inward. 3.0 s. */
    public static final int SHATTER_TICKS = 60;
    /** Post-death energy travelling to the Core. 4.0 s. */
    public static final int CORE_STREAM_TICKS = 80;

    /** Tick at which the real entity health is committed to zero. */
    public static final int HEALTH_COMMIT_TICK = STAGGER_TICKS + KNEEL_TICKS + SHATTER_TICKS;
    /** Full presentation; 280 ticks = 14.0 s at 20 TPS. */
    public static final int TOTAL_TICKS = HEALTH_COMMIT_TICK + CORE_STREAM_TICKS;

    /** Owner direction (§20.10): the full visual disintegration lasts 12–20 s. */
    public static final int MIN_PRESENTATION_TICKS = 240;
    public static final int MAX_PRESENTATION_TICKS = 400;

    public static final String STAGGER_ANIMATION = "DEATH_STAGGER";
    public static final String KNEEL_ANIMATION = "DEATH_KNEEL";
    public static final String SHATTER_ANIMATION = "DEATH_SHATTER";

    private BossDefeatSequencePolicy() {
    }

    /**
     * Stage at a zero-based elapsed tick. The terminal {@code COMPLETE} stage is
     * returned at and after {@link #TOTAL_TICKS}; it owns no animation.
     */
    public static Stage stageAt(long elapsedTicks) {
        long elapsed = Math.max(0L, elapsedTicks);
        if (elapsed < STAGGER_TICKS) {
            return Stage.STAGGER;
        }
        if (elapsed < STAGGER_TICKS + KNEEL_TICKS) {
            return Stage.KNEEL;
        }
        if (elapsed < HEALTH_COMMIT_TICK) {
            return Stage.SHATTER;
        }
        if (elapsed < TOTAL_TICKS) {
            return Stage.CORE_STREAMS;
        }
        return Stage.COMPLETE;
    }

    /** Authored clip for the stages that still own a model; null afterwards. */
    public static String animationFor(Stage stage) {
        if (stage == null) {
            return null;
        }
        return switch (stage) {
            case STAGGER -> STAGGER_ANIMATION;
            case KNEEL -> KNEEL_ANIMATION;
            case SHATTER -> SHATTER_ANIMATION;
            case CORE_STREAMS, COMPLETE -> null;
        };
    }

    /**
     * True exactly once, on the tick whose presentation is finished. The runtime
     * commits real health and starts the safe restore here.
     */
    public static boolean commitsHealthAt(long elapsedTicks) {
        return elapsedTicks == HEALTH_COMMIT_TICK;
    }

    /** True on the tick a new authored clip must be sent to the client. */
    public static boolean startsAnimationAt(long elapsedTicks) {
        return elapsedTicks == 0L
                || elapsedTicks == STAGGER_TICKS
                || elapsedTicks == STAGGER_TICKS + KNEEL_TICKS;
    }

    /** Fraction (0..1) through the current stage, clamped at the stage end. */
    public static double stageProgress(long elapsedTicks) {
        long elapsed = Math.max(0L, Math.min(TOTAL_TICKS, elapsedTicks));
        return switch (stageAt(elapsed)) {
            case STAGGER -> elapsed / (double) STAGGER_TICKS;
            case KNEEL -> (elapsed - STAGGER_TICKS) / (double) KNEEL_TICKS;
            case SHATTER -> (elapsed - STAGGER_TICKS - KNEEL_TICKS) / (double) SHATTER_TICKS;
            case CORE_STREAMS -> (elapsed - HEALTH_COMMIT_TICK) / (double) CORE_STREAM_TICKS;
            case COMPLETE -> 1.0D;
        };
    }

    /** The owner's 12–20 s envelope; a change outside it must fail a test. */
    public static boolean withinOwnerWindow() {
        return TOTAL_TICKS >= MIN_PRESENTATION_TICKS && TOTAL_TICKS <= MAX_PRESENTATION_TICKS;
    }

    public enum Stage {
        STAGGER,
        KNEEL,
        SHATTER,
        CORE_STREAMS,
        COMPLETE
    }
}
