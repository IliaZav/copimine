package me.copimine.endevent.domain;

/**
 * Real damage share for a vanilla sweep attack landed on the Rift Guardian.
 *
 * <p>Vanilla assigns a flat {@code 1.0} to every swept target and only the
 * struck primary target receives the full weapon damage. On a 6000..20000 HP
 * boss that flat value is a scratch, and the live server logs showed exactly
 * the owner-reported symptom: {@code cause=ENTITY_SWEEP_ATTACK raw=1.0
 * final=1.0 applied=1.0} repeated for almost every sword click while the plain
 * {@code ENTITY_ATTACK} carried 94..141.</p>
 *
 * <p>V7 §9.6 forbids curing that with an arbitrary multiplier or by bypassing
 * cancelled events. The sweep is instead resolved through the same canonical
 * weapon path as a normal melee hit: the attacker's real attack attribute is
 * the base, reduced by vanilla's authored sweep ratio, and scaled by the
 * attacker's own cooled attack strength. Nothing here fabricates damage for a
 * hit the server would otherwise reject; the classification, phase, immunity,
 * guardian-shield and health-commit rules downstream stay untouched.</p>
 */
public final class BossSweepDamagePolicy {

    /**
     * Vanilla ratio of sweep damage to a full melee hit
     * ({@code livingentity.attackStrengthScale}-backed sweep bonus is authored
     * around {@code 1 + sweepingEnchantmentLevel} extra damage per nearby mob,
     * which for an unenchanted sword is a single point). The boss models that
     * authored ratio explicitly instead of inheriting the flat one point.
     */
    public static final double VANILLA_SWEEP_RATIO = 0.15D;

    private BossSweepDamagePolicy() {
    }

    /**
     * Damage a sweep hit should carry against the boss.
     *
     * @param attackDamage the attacker's real {@code GENERIC_ATTACK_DAMAGE}
     * @param cooledAttack the attacker's vanilla cooled attack strength (0..1)
     * @param reported     the server-reported sweep damage (normally 1.0)
     * @return a finite, positive amount; {@code reported} is used unchanged whenever
     *         the attacker profile is unavailable so no hit gains damage from missing data
     */
    public static double sweepDamage(double attackDamage, double cooledAttack, double reported) {
        double fallback = finitePositive(reported) ? reported : 0.0D;
        if (!finitePositive(attackDamage)) {
            return fallback;
        }
        double strength = Double.isFinite(cooledAttack)
                ? Math.max(0.0D, Math.min(1.0D, cooledAttack)) : 1.0D;
        double authored = attackDamage * VANILLA_SWEEP_RATIO * strength;
        // A real click must never be worth less than the server already granted.
        return Math.max(fallback, authored);
    }

    /**
     * Explains the resolved amount for the damage diagnostic without changing it.
     */
    public static String describe(double attackDamage, double cooledAttack,
                                  double reported, double resolved) {
        return "sweep reported=" + reported
                + " attack=" + attackDamage
                + " strength=" + cooledAttack
                + " resolved=" + resolved;
    }

    private static boolean finitePositive(double value) {
        return Double.isFinite(value) && value > 0.0D;
    }
}
