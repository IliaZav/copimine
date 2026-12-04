package me.copimine.endevent.domain;

/**
 * Master contract 17.2 / 17.1: the large defensive Kagune must fight, push
 * players five to six blocks on a heavy strike, and must never be stun-locked
 * into permanent stillness by several players attacking at once.
 */
public final class KaguneGuardianFightPolicy {
    public enum Attack {
        THRUST(12, .70D, 2.0D), SWEEP(12, .78D, 3.0D), HEAVY(20, 1.0D, 6.0D), GRAB(0, 0D, 0D);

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

    /** Pitch in degrees. The windup, contact and recovery share their endpoints. */
    public static float strikePitch(Attack attack, TentacleAnimationPolicy.State phase, long elapsed, int duration) {
        double progress = Math.clamp((double) elapsed / Math.max(1, duration - 1), 0D, 1D);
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
}
