package me.copimine.endevent.domain;

/** Bounded tentacle pressure for the six boss phases. */
public final class TentacleScalingPolicy {
    public static final int MAX_PERMANENT = 8;
    public static final int MAX_TEMPORARY = 6;
    /** Canonical server/client combat dimensions for the articulated rig. */
    public static final double DEFAULT_LOGICAL_LENGTH = 6.25D;
    public static final double DEFAULT_HITBOX_WIDTH = 1.90D;
    public static final double DEFAULT_HITBOX_HEIGHT = DEFAULT_LOGICAL_LENGTH;
    /** Server item carriers retain a 6.25-block culling/fallback envelope. */
    public static final double DEFAULT_CLIENT_RENDER_SCALE = 1.0D;
    /** Minimum horizontal gap between two visible tentacle roots. */
    public static final double MIN_SPAWN_SEPARATION = 2.75D;
    /**
     * V7 §12.1: the permanent defender is the same authored Kagune rendered at
     * roughly twice the ambush size (9-10 blocks instead of 4.5-5). The client
     * doubles the matrix through
     * {@code EndRiftTentacleWorldScalePolicy.PERMANENT_MODEL_MULTIPLIER}; the
     * server keeps the matching rendered height here so the carrier box can be
     * matched to the visible body instead of growing into an invisible one.
     */
    public static final double PERMANENT_RENDERED_HEIGHT = 7.8681D * 0.62D * 2.0D;
    /** Uniform model multiplier the client applies to the permanent rig. */
    public static final double PERMANENT_MODEL_MULTIPLIER = 2.0D;
    /** Default carrier width/height for the doubled guardian. */
    public static final double PERMANENT_HITBOX_WIDTH = 2.95D;
    public static final double PERMANENT_HITBOX_HEIGHT = PERMANENT_RENDERED_HEIGHT;
    /** Giant (3.6 x 12 native) scale whose height matches the doubled model. */
    public static final double PERMANENT_CARRIER_SCALE =
            PERMANENT_HITBOX_HEIGHT / 12.0D * 1.02D;

    /** Cast visuals refill in two-second steps instead of appearing once per phase. */
    public static final long TEMPORARY_CAST_INTERVAL_TICKS = 40L;

    private TentacleScalingPolicy() {
    }

    /** Cast visuals may attempt on the first eligible boss tick, not after a hidden cooldown. */
    public static long initialTemporaryAttemptTick(long currentTick) {
        return Math.max(0L, currentTick);
    }

    public static int permanentFor(int players, BossPhase stage) {
        int safePlayers = Math.max(0, Math.min(20, players));
        if (safePlayers == 0 || stage == null) {
            return 0;
        }
        // V7 §12.2 working profile: 2-5 -> 6, 6-10 -> 7, 11-20 -> 8 rooted
        // shields. The middle band matters: a ten-player party must field the
        // seven-shield profile, not the duo profile.
        int partyTarget = safePlayers <= 5 ? 6 : safePlayers <= 10 ? 7 : 8;
        // The frozen party determines the number of rooted Last Seal shields.
        return stage == BossPhase.LAST_SEAL ? Math.min(partyTarget, MAX_PERMANENT) : 0;
    }

    /** Trim by slot range, not by arbitrary map order, so 0..target-1 stay stable on roster changes. */
    public static boolean permanentSlotInRange(int slot, int target) {
        int safeTarget = Math.max(0, Math.min(MAX_PERMANENT, target));
        return slot >= 0 && slot < safeTarget;
    }

    public static int temporaryFor(int players, BossPhase stage) {
        int safePlayers = Math.max(0, Math.min(20, players));
        if (safePlayers == 0 || stage == null
                || stage != BossPhase.LAST_SEAL) {
            return 0;
        }
        int slots = safePlayers <= 4 ? 2
                : safePlayers <= 8 ? 3
                : safePlayers <= 12 ? 4
                : safePlayers <= 16 ? 5
                : 6;
        return Math.min(MAX_TEMPORARY, slots);
    }
}
