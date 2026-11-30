package me.copimine.endevent.domain;

import java.util.Objects;

/**
 * Boss statistics as a function of the admitted party, rescaled on request.
 *
 * <p>Approved health ladder (master spec chapter 9.1, restated by V7-62 and
 * V7-70): 2 players (solo diagnostic) — 6000 HP, 5 — 7500, 10 — 10000,
 * 15 — 15000, 20 — 20000 (cap), linearly interpolated between the anchors and
 * frozen for the attempt. The previous twenty-thousand floor with a forty
 * thousand cap, and the ten-thousand cap before it, are superseded: they made
 * small groups fight the same pool as large ones and nothing about the party
 * was readable.</p>
 *
 * <p>Damage follows health but far more gently. Scaling damage one-to-one with
 * health would turn a twenty-player raid into a one-shot arena; the damage
 * factor is deliberately sub-linear and capped, which is what "но не сильно"
 * asks for.</p>
 */
public final class BossScalingPolicy {
    /** The pool stops growing here: twenty players. */
    public static final double HP_CAP = 20_000.0D;

    /** The smallest legal party (solo diagnostic) and its pool. */
    public static final double HP_FLOOR = 6_000.0D;

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 20;

    /**
     * Approved anchor points, ascending by party size.
     *
     * <p>Interpolation is linear between neighbouring anchors; above the last
     * anchor the pool is clamped to {@link #HP_CAP}. Keeping the anchors in a
     * table makes the approved curve auditable against the specification
     * instead of living in arithmetic nobody can check.</p>
     */
    private static final int[] ANCHOR_PLAYERS = {2, 5, 10, 15, 20};
    private static final double[] ANCHOR_HEALTH = {6_000.0D, 7_500.0D, 10_000.0D, 15_000.0D, 20_000.0D};

    /**
     * Damage never exceeds this multiple of a solo-party boss.
     *
     * <p>A hard multiple, not a percentage of health: the party has the same
     * number of hit points per player, so a boss that scaled damage with health
     * would simply erase a group regardless of skill.</p>
     */
    public static final double DAMAGE_CAP_MULTIPLIER = 1.60D;

    /** Damage rises much more slowly than health, hence the square root. */
    public static final double DAMAGE_GROWTH_EXPONENT = 0.5D;

    private BossScalingPolicy() {
    }

    private static int clampPlayers(int players) {
        return Math.max(MIN_PLAYERS, Math.min(MAX_PLAYERS, players));
    }

    /**
     * Boss maximum health for a party size.
     *
     * <p>Linear interpolation over the approved anchors: two players meet six
     * thousand health, five meet seven and a half thousand, ten meet ten
     * thousand, fifteen meet fifteen thousand and twenty meet the twenty
     * thousand cap. The result is frozen by the caller before the boss exists,
     * so a reconnect can never move the pool.</p>
     */
    public static double maxHealthForPlayers(int players) {
        int safe = clampPlayers(players);
        for (int index = 0; index < ANCHOR_PLAYERS.length; index++) {
            if (safe == ANCHOR_PLAYERS[index]) {
                return ANCHOR_HEALTH[index];
            }
            if (safe < ANCHOR_PLAYERS[index]) {
                int previousPlayers = ANCHOR_PLAYERS[index - 1];
                double previousHealth = ANCHOR_HEALTH[index - 1];
                double span = ANCHOR_PLAYERS[index] - previousPlayers;
                double progress = (safe - previousPlayers) / span;
                return previousHealth + (ANCHOR_HEALTH[index] - previousHealth) * progress;
            }
        }
        return HP_CAP;
    }

    /**
     * Multiplier applied to the boss's outgoing damage for a party size.
     *
     * <p>One for small parties, growing sub-linearly above ten players and
     * clamped at {@link #DAMAGE_CAP_MULTIPLIER}; the result is never below one
     * and never above the cap, so no party can be made safer than intended or
     * wiped by arithmetic alone.</p>
     */
    public static double damageMultiplierForPlayers(int players) {
        int safe = clampPlayers(players);
        int growthStart = ANCHOR_PLAYERS[2];
        int extra = Math.max(0, safe - growthStart);
        int span = MAX_PLAYERS - growthStart;
        if (extra == 0 || span <= 0) return 1.0D;
        double ramp = Math.pow((double) extra / span, DAMAGE_GROWTH_EXPONENT);
        double scaled = 1.0D + (DAMAGE_CAP_MULTIPLIER - 1.0D) * ramp;
        return Math.min(DAMAGE_CAP_MULTIPLIER, Math.max(1.0D, scaled));
    }

    /** True when the party is large enough for the user's scaling rule to apply. */
    public static boolean scalesAboveFloor(int players) {
        return clampPlayers(players) > ANCHOR_PLAYERS[2];
    }

    /** Clamp a live health value into a pool, used by every damage path. */
    public static double clampCurrent(double health, double maxHealth) {
        // A broken or negative pool must fall back to the AUTHORED ceiling, not
        // to the floor: a corrupted read must never authorise more health than
        // the cap allows.
        double safeMax = Double.isFinite(maxHealth) && maxHealth > 0.0D ? maxHealth : HP_CAP;
        double safeHealth = Double.isFinite(health) ? health : 0.0D;
        return Math.max(0.0D, Math.min(safeMax, safeHealth));
    }

    /** Stable description for diagnostics and the command output. */
    public static String describe(int players) {
        int safe = clampPlayers(players);
        return "players=" + safe + " hp=" + Math.round(maxHealthForPlayers(safe))
                + " damageX=" + String.format(java.util.Locale.ROOT, "%.2f",
                damageMultiplierForPlayers(safe));
    }

    public record Stats(int players, double maxHealth, double damageMultiplier) {
        public Stats {
            players = clampPlayers(players);
            if (!Double.isFinite(maxHealth) || maxHealth <= 0.0D
                    || !Double.isFinite(damageMultiplier) || damageMultiplier <= 0.0D) {
                throw new IllegalArgumentException("invalid boss stats");
            }
            Objects.requireNonNull(players);
        }

        public static Stats forPlayers(int players) {
            return new Stats(players, maxHealthForPlayers(players),
                    damageMultiplierForPlayers(players));
        }
    }
}
