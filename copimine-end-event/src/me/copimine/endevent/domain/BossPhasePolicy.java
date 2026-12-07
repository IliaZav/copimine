package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * The single phase policy for the current End Rift boss.
 *
 * <p>Health is the entity's real health. A cast timeline may expose a
 * named, short-lived immunity reason, but a generic cast flag never makes the
 * boss invulnerable.</p>
 */
public final class BossPhasePolicy {
    private BossPhasePolicy() {
    }

    public static BossPhase phaseFor(double health, double maxHealth) {
        return BossPhase.forHealth(health, maxHealth);
    }

    public static StageTransition transition(BossPhase previous, double health, double maxHealth) {
        BossPhase requested = phaseFor(health, maxHealth);
        BossPhase current = previous == null || requested.rank() >= previous.rank()
                ? requested : previous;
        List<BossPhase> entered = new ArrayList<>();
        if (previous == null) {
            entered.add(current);
        } else if (current.rank() > previous.rank()) {
            for (int rank = previous.rank() + 1; rank <= current.rank(); rank++) {
                entered.add(BossPhase.values()[rank]);
            }
        }
        return new StageTransition(current, List.copyOf(entered));
    }

    public static boolean damageAllowed(BossPhase phase, DamageImmunityReason reason) {
        return phase != null && (reason == null || reason == DamageImmunityReason.NONE);
    }

    /**
     * Spells offered for a phase, per master spec chapter 9.5 / 10.
     *
     * <p>AWAKENING is a heavy slow ground fighter with limited ranged mixes,
     * RIFT is ground combat with frequent high geysers and a band plus a large
     * super, OVERLOAD sets the permitted floor burning with the ring and the
     * forge and a finite assistant budget, and LAST_SEAL is the cocoon with
     * exactly four main spells. The spells the previous six-phase ladder gave
     * HUNT and RAGE are redistributed here: HUNT's arrows, void mark and chest
     * strike belong to the ground-fight pool, while RAGE's role — a faster,
     * more aggressive ground fighter casting ground slam — folds into
     * OVERLOAD, which keeps its inferno and servants.</p>
     */
    public static List<EndRiftAiPolicy.BossSpell> spellPool(BossPhase phase) {
        if (phase == null) {
            return List.of();
        }
        return switch (phase) {
            case AWAKENING -> List.of(
                    EndRiftAiPolicy.BossSpell.VOID_BLAST,
                    EndRiftAiPolicy.BossSpell.RIFT_PROJECTILE,
                    EndRiftAiPolicy.BossSpell.MELEE_SWIPE);
            case RIFT -> List.of(
                    EndRiftAiPolicy.BossSpell.VOID_MARK,
                    EndRiftAiPolicy.BossSpell.RIFT_PROJECTILE,
                    EndRiftAiPolicy.BossSpell.RIFT_ARROWS,
                    EndRiftAiPolicy.BossSpell.BOSS_FIREBALL,
                    // V7 §12.4: the ordinary center-core chest beam is a
                    // separate ability from the 20-second cocoon beam and must
                    // stay available in the ground-fight phases.
                    EndRiftAiPolicy.BossSpell.CHEST_BEAM,
                    EndRiftAiPolicy.BossSpell.MELEE_SWIPE,
                    EndRiftAiPolicy.BossSpell.CHEST_STRIKE);
            case OVERLOAD -> List.of(
                    EndRiftAiPolicy.BossSpell.VOID_BLAST,
                    EndRiftAiPolicy.BossSpell.RIFT_ARROWS,
                    EndRiftAiPolicy.BossSpell.SUMMON_SERVANTS,
                    EndRiftAiPolicy.BossSpell.ARENA_INFERNO,
                    EndRiftAiPolicy.BossSpell.BOSS_FIREBALL,
                    // V7 §12.4: the ordinary chest beam must remain castable
                    // while the phase floor is burning.
                    EndRiftAiPolicy.BossSpell.CHEST_BEAM,
                    EndRiftAiPolicy.BossSpell.MELEE_SWIPE,
                    EndRiftAiPolicy.BossSpell.CHEST_STRIKE,
                    EndRiftAiPolicy.BossSpell.GROUND_SLAM);
            case LAST_SEAL -> List.of(
                    // V7 §12.3: the active cocoon set is exactly the four main
                    // abilities. Three of them are pooled casts here: the 5x5
                    // eruption, the three-wave ring (the SMALL_KAGUNE id is the
                    // ring dispatch, not the retired small summon) and the
                    // scattered group strike. The fourth, the 20-second chest
                    // beam, is a separate heavy subsystem that schedules its own
                    // 400/2400 timeline, so it is deliberately not in this pool.
                    // The old VOID_MARK, BOSS_FIREBALL and FINAL_STRIKE casts are
                    // not cocoon spells; they stay reachable only through an
                    // explicit forced admin/live probe, never through selection.
                    EndRiftAiPolicy.BossSpell.KAGUNE_ERUPTION,
                    EndRiftAiPolicy.BossSpell.KAGUNE_STAB,
                    EndRiftAiPolicy.BossSpell.SMALL_KAGUNE,
                    // V7-81 (audit A05): the final fight requires the temporary
                    // grab with the long physical throw (master 06.12, V7 §12).
                    // It is a selectable cast, admitted per spell like the other
                    // three by bossActionAvailable (final Seal, intact cocoon,
                    // hazard slot, ring slot). Owner decision 2026-12-07
                    // supersedes the 2026-11-30 exclusion of this spell.
                    EndRiftAiPolicy.BossSpell.AMBUSH_GRAB);
        };
    }

    public static double movementSpeed(BossPhase phase) {
        return combatProfile(phase).movementSpeed();
    }

    /**
     * Combat tuning per phase.
     *
     * <p>A single verifiable profile, as chapter 9.5 requires. The values are
     * the previous ladder's neighbours merged onto four bands: AWAKENING keeps
     * its slow heavy walk (chapter 9.6 asks for about 70% of the original
     * profile, which is why its movement stays the lowest), RIFT takes HUNT's
     * faster repositioning, OVERLOAD keeps its own heat profile, and LAST_SEAL
     * takes RAGE's aggressive closer numbers because after the cocoon falls it
     * is the endgame ground duel.</p>
     */
    public static CombatProfile combatProfile(BossPhase phase) {
        BossPhase safe = phase == null ? BossPhase.AWAKENING : phase;
        return switch (safe) {
            case AWAKENING -> new CombatProfile(0.70D, 1.00D, 1.00D, 1.00D, 0.0D, 0.0D, 4);
            case RIFT -> new CombatProfile(1.05D, 0.90D, 0.80D, 0.80D, 0.5D, 0.0D, 4);
            case OVERLOAD -> new CombatProfile(1.18D, 0.78D, 0.88D, 0.84D, 1.5D, 0.0D, 4);
            case LAST_SEAL -> new CombatProfile(1.22D, 0.76D, 0.72D, 0.74D, 2.0D, 0.0D, 3);
        };
    }

    /**
     * Upper boundary in the real entity-health domain.
     *
     * <p>Approved thresholds are 70/50/30% (chapter 9.1, V7-62/V7-70). The
     * boundary of a phase is the health fraction below which it begins, so
     * AWAKENING owns 100–70%, RIFT 70–50%, OVERLOAD 50–30% and LAST_SEAL
     * 30–0%.</p>
     */
    public static double upperThreshold(BossPhase phase, double maxHealth) {
        double safeMax = positive(maxHealth, BossHealthPolicy.MIN_HEALTH);
        if (phase == null) {
            return safeMax;
        }
        return switch (phase) {
            case AWAKENING -> safeMax;
            case RIFT -> safeMax * 0.70D;
            case OVERLOAD -> safeMax * 0.50D;
            case LAST_SEAL -> safeMax * 0.30D;
        };
    }

    public static double lastSealThreshold(double maxHealth) {
        return positive(maxHealth, BossHealthPolicy.MIN_HEALTH) * 0.30D;
    }

    /**
     * Next phase boundary strictly below {@code health}, or zero in LAST_SEAL.
     *
     * <p>Reporting helper only: accepted damage is never clamped to it. The
     * deterministic phase walk lives in {@link #transition(BossPhase, double, double)},
     * which returns every crossed band in rank order.</p>
     */
    public static double bandFloor(double health, double maxHealth) {
        BossPhase phase = phaseFor(health, maxHealth);
        BossPhase[] phases = BossPhase.values();
        if (phase.rank() + 1 >= phases.length) {
            return 0.0D;
        }
        return upperThreshold(phases[phase.rank() + 1], maxHealth);
    }

    public enum DamageImmunityReason {
        NONE,
        BOSS_CINEMATIC,
        LAST_SEAL_GUARDIANS,
        FINAL_STRIKE_COMMIT,
        ADMIN_TEST_FREEZE
    }

    public record CombatProfile(double movementSpeed,
                                double spellCooldownMultiplier,
                                double teleportCooldownMultiplier,
                                double targetRotationMultiplier,
                                double meleeDamageBonus,
                                double nextMeleeAttackBonus,
                                int summonCap) {
        public CombatProfile {
            movementSpeed = finite(movementSpeed) ? Math.max(0.1D, movementSpeed) : 1.0D;
            spellCooldownMultiplier = bounded(spellCooldownMultiplier);
            teleportCooldownMultiplier = bounded(teleportCooldownMultiplier);
            targetRotationMultiplier = bounded(targetRotationMultiplier);
            meleeDamageBonus = finite(meleeDamageBonus) ? Math.max(0.0D, meleeDamageBonus) : 0.0D;
            nextMeleeAttackBonus = finite(nextMeleeAttackBonus)
                    ? Math.max(0.0D, nextMeleeAttackBonus) : 0.0D;
            summonCap = Math.max(0, summonCap);
        }

        private static double bounded(double value) {
            return finite(value) ? Math.max(0.50D, Math.min(1.25D, value)) : 1.0D;
        }
    }

    public record StageTransition(BossPhase current, List<BossPhase> entered) {
        public StageTransition {
            if (current == null) {
                throw new IllegalArgumentException("current phase is required");
            }
            entered = List.copyOf(entered == null ? List.of() : entered);
        }

    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static double positive(double value, double fallback) {
        return finite(value) && value > 0.0D ? value : fallback;
    }
}
