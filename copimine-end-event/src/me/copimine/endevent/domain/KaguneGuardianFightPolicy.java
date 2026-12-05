package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Master contract 17.2 / 17.1: the large defensive Kagune must fight, push
 * players five to six blocks on a heavy strike, and must never be stun-locked
 * into permanent stillness by several players attacking at once.
 */
public final class KaguneGuardianFightPolicy {
    public enum Attack {
        THRUST(12, .70D, 2.0D), SWEEP(12, .78D, 3.0D), HEAVY(20, 1.0D, 6.0D), GRAB(0, 0D, 0D), SPIN(24, .82D, 5.0D);

        private final int windupTicks;
        private final double damageMultiplier;
        private final double pushLimit;

        Attack(int windupTicks, double damageMultiplier, double pushLimit) {
            this.windupTicks = windupTicks;
            this.damageMultiplier = damageMultiplier;
            this.pushLimit = pushLimit;
        }

        public int windupTicks() { return windupTicks; }
        public double damageMultiplier() { return damageMultiplier; }
        public double pushLimit() { return pushLimit; }
    }

    public static Attack nextAttack(int slot, int previousAttacks, boolean canGrab) {
        Attack attack = switch (Math.floorMod(slot + previousAttacks, 4)) {
            case 0 -> Attack.THRUST;
            case 1 -> Attack.SWEEP;
            case 2 -> Attack.HEAVY;
            default -> Attack.GRAB;
        };
        return attack == Attack.GRAB && !canGrab ? Attack.THRUST : attack;
    }

    /** Sweep heading from the visible windup through the authored strike marker. */
    public static double sweepYawOffset(long elapsed, int duration, boolean windup) {
        double progress = Math.clamp((double) elapsed / Math.max(1, duration - 1), 0D, 1D);
        return windup ? -48D * progress : -48D + 96D * progress;
    }

    public static final int SPIN_ACTIVE_TICKS = 36;
    public static final int SPIN_RECOVERY_TICKS = 18;
    public static final float SPIN_LOW_PITCH = -58F;

    public static double spinYawOffset(long elapsed, int duration) {
        return 360D * Math.clamp((double) elapsed / Math.max(1, duration - 1), 0D, 1D);
    }

    /** Pitch in degrees. The windup, contact and recovery share their endpoints. */
    public static float strikePitch(Attack attack, TentacleAnimationPolicy.State phase, long elapsed, int duration) {
        double progress = Math.clamp((double) elapsed / Math.max(1, duration - 1), 0D, 1D);
        if (attack == Attack.SPIN) {
            double eased = progress * progress * (3D - 2D * progress);
            return switch (phase) {
                case SMALL_WINDUP -> (float) (SPIN_LOW_PITCH * eased);
                case SMALL_STRIKE -> SPIN_LOW_PITCH;
                case SMALL_RECOVERY -> (float) (SPIN_LOW_PITCH * (1D - eased));
                default -> 0F;
            };
        }
        double peak = attack == Attack.HEAVY ? -54D : -50D;
        return switch (phase) {
            case SMALL_WINDUP -> (float) (-24D * progress * progress);
            case SMALL_STRIKE -> (float) (-24D + (peak + 24D) * Math.sin(Math.PI * progress));
            case SMALL_RECOVERY -> (float) (-24D * (1D - progress) * (1D - progress));
            default -> 0F;
        };
    }

    /** Contract 17.1/17.2: "push players approximately 5-6 blocks". */
    public static final double KNOCKBACK_MIN_BLOCKS = 5.0D;
    public static final double KNOCKBACK_MAX_BLOCKS = 6.0D;
    /** A heavy strike is a real, party-scaled hit. */
    public static final double BASE_STRIKE_DAMAGE = 8.0D;
    /** Hard ceiling so a full party cannot be one-shot by a defender. */
    public static final double MAX_STRIKE_DAMAGE = 14.0D;
    /** Damage flinch window; another hit inside it cannot restart it. */
    public static final int HIT_RECOVERY_TICKS = 5;
    /** Cooldown after a heavy strike so it is not a free instant push. */
    public static final int STRIKE_COOLDOWN_TICKS = 60;
    /** Bounded accumulated pressure: at most this many flinches may be dropped. */
    public static final int MAX_PENDING_FLINCHES = 3;
    /** Shared pressure: one player is struck by at most this many defenders at once. */
    public static final int MAX_CONCURRENT_ATTACKERS_PER_TARGET = 2;
    /**
     * V6 §6.3: the permanent defender is a continuous roughly 4.5-5-block rig.
     * Its strike and capture reach is the real authored length (7.8681 source
     * units rendered at the 0.62 length scale), NOT the retired invisible
     * eight-block grab and NOT the three-block under-player ambush range that
     * used to clamp it. A legal strike therefore lands exactly where the model
     * visibly reaches.
     */
    public static final double RIG_AUTHORED_HEIGHT_UNITS = 7.8681D;
    public static final double RIG_LENGTH_SCALE = 0.62D;
    public static final double MIN_GUARDIAN_REACH_BLOCKS = 4.5D;
    public static final double MAX_GUARDIAN_REACH_BLOCKS = 5.0D;

    private KaguneGuardianFightPolicy() {
    }

    /** The authored claw points along model -Z; Bukkit yaw zero points along +Z. */
    public static float permanentModelYaw(float combatYaw) {
        return (float) Math.IEEEremainder(combatYaw + 180D, 360D);
    }

    /** World-block reach of the permanent defender rig, clamped to the approved band. */
    public static double guardianReachBlocks() {
        double reach = RIG_AUTHORED_HEIGHT_UNITS * RIG_LENGTH_SCALE;
        return Math.max(MIN_GUARDIAN_REACH_BLOCKS,
                Math.min(MAX_GUARDIAN_REACH_BLOCKS, reach));
    }

    /** Squared reach the live server uses to refuse out-of-range strikes and grabs. */
    public static double guardianReachSquared() {
        double reach = guardianReachBlocks();
        return reach * reach;
    }

    /** Party-scaled strike damage, bounded. */
    public static double strikeDamage(int admittedPlayers) {
        int players = Math.max(0, Math.min(20, admittedPlayers));
        if (players <= 0) {
            return 0.0D;
        }
        return Math.min(MAX_STRIKE_DAMAGE, BASE_STRIKE_DAMAGE + Math.max(0, players - 2) * 0.5D);
    }

    /** Horizontal impulse magnitude for a heavy strike, inside 5..6 blocks. */
    public static double knockbackSpeed(int admittedPlayers) {
        int players = Math.max(0, Math.min(20, admittedPlayers));
        double t = players <= 2 ? 0.0D : Math.min(1.0D, (players - 2) / 18.0D);
        return KNOCKBACK_MIN_BLOCKS + t * (KNOCKBACK_MAX_BLOCKS - KNOCKBACK_MIN_BLOCKS);
    }

    /**
     * Anti-stunlock: a fresh hit may start a flinch only when the previous one
     * has finished and the accumulated pressure budget is not spent.
     */
    public static boolean flinchAllowed(int recoveryTicksRemaining,
                                        int pendingFlinches) {
        if (recoveryTicksRemaining > 0) {
            return false;
        }
        return pendingFlinches < MAX_PENDING_FLINCHES;
    }

    /** An attack that is already committed still lands through a flinch. */
    public static boolean committedAttackSurvivesFlinch(boolean attackCommitted) {
        return attackCommitted;
    }

    /**
     * Shared pressure: how many defenders may attack this player now. It keeps
     * the whole cocoon from hitting one player on the same server tick.
     */
    public static boolean mayAttackTarget(int attackersOnTarget) {
        return attackersOnTarget < MAX_CONCURRENT_ATTACKERS_PER_TARGET;
    }

    /** Defenders choose independent targets; this spreads them fairly. */
    public static int spreadSlot(int guardianIndex, int guardianCount, int playerCount) {
        if (guardianCount <= 0 || playerCount <= 0) {
            return -1;
        }
        int safeIndex = Math.floorMod(guardianIndex, guardianCount);
        return safeIndex % playerCount;
    }

    /** A defender with no legal target keeps pressure on its cooldown. */
    public static int idleRetryTicks() {
        return 20;
    }

    // ------------------------------------------------------------------
    // V7 phase 6: situational combat AI
    // ------------------------------------------------------------------

    /**
     * Bounded live context for one defender's next committed attack.
     *
     * <p>The old contract rotated THRUST -> SWEEP -> HEAVY -> GRAB purely by a
     * counter, so a defender poked a point-blank target with a long thrust or
     * performed the slow heavy swing at maximum reach. The phase now reads the
     * real distance, the target's sidestep and the local cluster, while the
     * four-attack rotation is kept as a tie-breaker so the whole kit still
     * appears.</p>
     */
    public record AttackContext(int slot, int attacksSoFar, boolean canGrab, Attack previous,
                                double targetDistance, double targetLateralSpeed,
                                int playersNearTarget, boolean targetAlreadyStruckRecently) {
        public AttackContext {
            slot = Math.floorMod(slot, 64);
            attacksSoFar = Math.max(0, attacksSoFar);
            targetDistance = Double.isFinite(targetDistance)
                    ? Math.max(0.0D, targetDistance) : 0.0D;
            targetLateralSpeed = Double.isFinite(targetLateralSpeed)
                    ? Math.max(0.0D, targetLateralSpeed) : 0.0D;
            playersNearTarget = Math.max(0, playersNearTarget);
        }
    }

    private record ScoredAttack(Attack attack, double score) { }

    /**
     * Choose the defender's next committed attack from real geometry.
     *
     * <p>Rules, in order of authority:</p>
     * <ul>
     *   <li>only attacks whose authored reach covers the target are legal;</li>
     *   <li>a target that is already inside a heavy-contact lease is not hit
     *       again by HEAVY or grabbed;</li>
     *   <li>HEAVY answers a point-blank body, THRUST covers the far half of the
     *       rig, SWEEP punishes a sidestep or a local cluster, GRAB is the
     *       signature capture and never repeats back-to-back;</li>
     *   <li>the authored four-attack rotation is a +1 tie-break, so variety
     *       survives equal situations.</li>
     * </ul>
     * The method is deterministic and total: it always returns a legal attack.
     */
    public static Attack chooseAttack(AttackContext context) {
        if (context == null) {
            return Attack.THRUST;
        }
        double reach = guardianReachBlocks();
        double distance = context.targetDistance();
        boolean reachable = distance <= reach + 0.35D;
        boolean freshTarget = !context.targetAlreadyStruckRecently();
        int rotation = Math.floorMod(context.slot() + context.attacksSoFar(),
                Attack.values().length);
        List<ScoredAttack> ranked = new ArrayList<>(Attack.values().length);
        rank(ranked, Attack.THRUST, reachable ? (distance >= 3.0D ? 3.6D : 3.0D) : -1.0D,
                context, rotation);
        if (reachable && freshTarget && distance <= 3.1D) {
            rank(ranked, Attack.HEAVY, distance <= 2.6D ? 5.0D : 3.8D, context, rotation);
        }
        if (reachable) {
            double sweep = context.playersNearTarget() >= 2 ? 5.4D
                    : context.targetLateralSpeed() >= 0.22D ? 5.0D : 1.6D;
            rank(ranked, Attack.SWEEP, sweep, context, rotation);
        }
        if (reachable && freshTarget && context.playersNearTarget() >= 1 && distance <= 2.4D) {
            rank(ranked, Attack.SPIN, 7.4D, context, rotation);
        }
        if (context.canGrab() && reachable && freshTarget && distance <= 4.0D) {
            rank(ranked, Attack.GRAB, 4.9D, context, rotation);
        }
        ScoredAttack best = null;
        for (ScoredAttack candidate : ranked) {
            if (best == null || candidate.score() > best.score()
                    || candidate.score() == best.score()
                    && candidate.attack().ordinal() < best.attack().ordinal()) {
                best = candidate;
            }
        }
        return best == null ? Attack.THRUST : best.attack();
    }

    private static void rank(List<ScoredAttack> into, Attack attack, double base,
                             AttackContext context, int rotation) {
        double score = base;
        if (attack.ordinal() == rotation) {
            score += 1.0D;
        }
        // A committed family never fires twice in a row when another legal
        // attack can carry the pressure. This is a ranking term, not a gate.
        if (attack == context.previous()) {
            score -= 6.0D;
        }
        into.add(new ScoredAttack(attack, score));
    }

    /**
     * One player as a defender sees them. The adapter fills only real
     * observations; the policy never scans the world itself.
     */
    public record TargetCandidate(UUID playerId, double distance, boolean reachable,
                                  int attackersOnTarget, boolean underTentacleControl,
                                  boolean recentlyAttackedBoss, boolean recentlyTargeted,
                                  double healthFraction) {
        public TargetCandidate {
            distance = Double.isFinite(distance) ? Math.max(0.0D, distance) : 0.0D;
            attackersOnTarget = Math.max(0, attackersOnTarget);
            healthFraction = Double.isFinite(healthFraction)
                    ? Math.max(0.0D, Math.min(1.0D, healthFraction)) : 1.0D;
        }
    }

    /**
     * Pick the next defender victim: answer the player actually hurting the
     * boss, spread the cocoon instead of dogpiling one member, and keep the
     * nearest legal body as the fallback. UUID order is only a stable
     * tie-break, never the primary rule.
     */
    public static UUID selectTarget(List<TargetCandidate> candidates, UUID previousTarget) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        UUID best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (TargetCandidate candidate : candidates) {
            if (candidate == null || candidate.playerId() == null
                    || !candidate.reachable() || candidate.underTentacleControl()
                    || !mayAttackTarget(candidate.attackersOnTarget())) {
                continue;
            }
            double score = 0.0D;
            if (candidate.recentlyAttackedBoss()) {
                score += 3.2D;
            }
            score -= Math.max(0, candidate.attackersOnTarget()) * 2.4D;
            score -= Math.min(6.0D, candidate.distance()) * 0.18D;
            if (candidate.playerId().equals(previousTarget)) {
                score -= 1.4D;
            }
            if (candidate.recentlyTargeted()) {
                score -= 0.8D;
            }
            // Keep pressure honest: a nearly dead player is not a free dummy.
            score += Math.max(0.0D, candidate.healthFraction()) * 0.4D;
            if (best == null || score > bestScore
                    || score == bestScore
                    && candidate.playerId().toString().compareTo(best.toString()) < 0) {
                best = candidate.playerId();
                bestScore = score;
            }
        }
        return best;
    }
}
