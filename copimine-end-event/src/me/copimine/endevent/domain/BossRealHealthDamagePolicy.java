package me.copimine.endevent.domain;

import java.util.List;
import java.util.UUID;

/**
 * Exactly-once transaction for the boss's real entity health.
 *
 * <p>The Bukkit adapter cancels the native event after reading
 * {@code getFinalDamage()}, then commits this result to the entity. Calling
 * this policy once for each incoming event makes same-tick hits compose
 * instead of overwriting one another.</p>
 */
public final class BossRealHealthDamagePolicy {
    private BossRealHealthDamagePolicy() {
    }

    public static Result apply(double currentHealth, double finalDamage,
                               double multiplier, double maxHealth) {
        double current = BossHealthPolicy.clampCurrent(currentHealth, maxHealth);
        if (!Double.isFinite(finalDamage) || finalDamage <= 0.0D || current <= 0.0D) {
            return new Result(current, 0.0D, false, false);
        }
        double safeMultiplier = Double.isFinite(multiplier) && multiplier > 0.0D
                ? multiplier : 1.0D;
        double effective = finalDamage * safeMultiplier;
        if (!Double.isFinite(effective) || effective <= 0.0D) {
            return new Result(current, 0.0D, false, false);
        }
        // Accepted damage is never truncated at a phase threshold: the phase
        // layer reports every crossed band (BossPhasePolicy.transition), so a
        // large hit keeps its full value and still advances deterministically.
        double remaining = Math.max(0.0D, current - effective);
        double applied = current - remaining;
        return new Result(remaining, applied, applied > 0.0D, remaining <= 0.0D);
    }

    public static Result apply(double currentHealth, double finalDamage,
                               BossDamagePolicy.Decision decision, double maxHealth) {
        if (decision == null || !decision.allowed()) {
            return new Result(BossHealthPolicy.clampCurrent(currentHealth, maxHealth),
                    0.0D, false, false);
        }
        return apply(currentHealth, finalDamage, decision.multiplier(), maxHealth);
    }

    /** Apply already-finalized hits in arrival order for the no-lost-update contract. */
    public static Result applyHits(double currentHealth, List<Double> finalDamages,
                                   double maxHealth) {
        double health = BossHealthPolicy.clampCurrent(currentHealth, maxHealth);
        double applied = 0.0D;
        if (finalDamages == null) {
            return new Result(health, applied, false, health <= 0.0D);
        }
        for (Double damage : finalDamages) {
            Result result = apply(health, damage == null ? 0.0D : damage,
                    1.0D, maxHealth);
            health = result.remainingHealth();
            applied += result.appliedDamage();
        }
        return new Result(health, applied, applied > 0.0D, health <= 0.0D);
    }

    public static double scaleBaseDamage(double baseDamage, double finalizedDamage,
                                         double targetFinalDamage) {
        if (!Double.isFinite(baseDamage) || baseDamage <= 0.0D
                || !Double.isFinite(finalizedDamage) || finalizedDamage <= 0.0D
                || !Double.isFinite(targetFinalDamage) || targetFinalDamage <= 0.0D) {
            return 0.0D;
        }
        double scaled = baseDamage * (targetFinalDamage / finalizedDamage);
        return Double.isFinite(scaled) && scaled > 0.0D ? scaled : 0.0D;
    }

    /** Durable remainder of a lethal crossing. Only a confirmed shield may consume it. */
    public record SealEntry(UUID boss, double before, double boundary) {
        public static final String KEY = "boss-last-seal-entry";

        public SealEntry {
            if (boss == null || !Double.isFinite(before) || !Double.isFinite(boundary)
                    || boundary <= 0D || before <= boundary || before > BossHealthPolicy.MAX_HEALTH) {
                throw new IllegalArgumentException("Invalid Last Seal damage receipt");
            }
        }

        public static SealEntry reserve(UUID boss, BossPhase previous, double before,
                                        double maximum, Result hit) {
            double boundary = BossPhasePolicy.lastSealThreshold(maximum);
            return hit.lethal() && previous != BossPhase.LAST_SEAL && before > boundary
                    ? new SealEntry(boss, before, boundary) : null;
        }

        public Result prefix() {
            return new Result(boundary, before - boundary, true, false);
        }

        public double pendingDamage() { return boundary; }

        public boolean matches(UUID actor, double maximum, double health) {
            return boss.equals(actor) && boundary == BossPhasePolicy.lastSealThreshold(maximum)
                    && (health == before || health == boundary);
        }

        public String encode() {
            return boss + "," + before + "," + boundary;
        }

        public static SealEntry decode(String encoded) {
            if (encoded == null) return null;
            String[] fields = encoded.split(",", -1);
            if (fields.length != 3) throw new IllegalArgumentException("Invalid Last Seal receipt layout");
            return new SealEntry(UUID.fromString(fields[0]), Double.parseDouble(fields[1]),
                    Double.parseDouble(fields[2]));
        }
    }

    public record Result(double remainingHealth, double appliedDamage,
                         boolean applied, boolean lethal) {
    }
}
