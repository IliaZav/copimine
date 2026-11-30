package me.copimine.endevent.domain;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded server policy for the permanent guardians used by the boss's
 * LAST_SEAL stage.
 *
 * The policy deliberately contains no Bukkit types.  The plugin adapter owns
 * entities and effects; this class owns the health budget, shield window and
 * deterministic scheduling rules that must survive a restart or a change in
 * the number of active players.
 */
public final class TentacleGuardianPolicy {
    public static final int DAMAGE_WINDOW_TICKS = 300; // 15 seconds
    // 90 seconds of ACTIVE combat.  Stored as nominal ticks for config/compat,
    // but the adapter converts it to milliseconds so a lagging server cannot
    // stretch the wait into 180 wall-clock seconds.
    public static final int RESPAWN_DELAY_TICKS = 1800; // 90 seconds
    public static final long TICK_MILLIS = 50L;
    public static final int MIN_VULNERABILITY_MILLIS = 15_000;
    public static final int RESPAWN_WARNING_MILLIS = 5_000;
    public static final int ATTACK_INTERVAL_TICKS = 220;
    public static final int ATTACK_STAGGER_TICKS = 20;
    /**
     * A defender's telegraphed close-combat hit costs the same as an ambush
     * throw (TentacleThrowPolicy.RELEASE_DAMAGE), so the two roles feel
     * equally dangerous without new tuning.
     */
    public static final double STRIKE_DAMAGE = 10.0D;
    public static final double STRIKE_KNOCKBACK = 0.45D;
    public static final double STRIKE_LIFT = 0.25D;
    /**
     * V7 §12.2: each permanent defender owns a real pool of its own, not a
     * share of a tiny aggregate. The approved engineering profile is
     * {@code round(200 + 800 * (clamp(n,2,20) - 2) / 18)}, clamped to
     * 200...1000, so a duo faces six 200-HP defenders and a full party faces
     * eight 1000-HP defenders.
     */
    public static final int MIN_GUARDIAN_HEALTH = 200;
    public static final int MAX_GUARDIAN_HEALTH = 1000;
    private static final int HEALTH_SCALE_MIN_PLAYERS = 2;
    private static final int HEALTH_SCALE_MAX_PLAYERS = 20;
    public static final String SNAPSHOT_PREFIX = "tentacle-guardian.";
    private static final int MAX_SNAPSHOT_SLOTS = TentacleScalingPolicy.MAX_PERMANENT;

    private TentacleGuardianPolicy() {
    }

    /**
     * The per-defender pool, fixed from the frozen initial roster. A defender's
     * health never scales a second time and never depends on how many shields
     * are still standing.
     */
    public static int perGuardianHealth(int players) {
        int safePlayers = Math.max(0, Math.min(20, players));
        if (safePlayers == 0) {
            return 0;
        }
        if (TentacleScalingPolicy.permanentFor(safePlayers, BossPhase.LAST_SEAL) <= 0) {
            return 0;
        }
        int clamped = Math.max(HEALTH_SCALE_MIN_PLAYERS,
                Math.min(HEALTH_SCALE_MAX_PLAYERS, safePlayers));
        int span = HEALTH_SCALE_MAX_PLAYERS - HEALTH_SCALE_MIN_PLAYERS;
        long health = MIN_GUARDIAN_HEALTH + Math.round(
                (MAX_GUARDIAN_HEALTH - MIN_GUARDIAN_HEALTH)
                        * (double) (clamped - HEALTH_SCALE_MIN_PLAYERS) / span);
        return (int) Math.max(MIN_GUARDIAN_HEALTH,
                Math.min(MAX_GUARDIAN_HEALTH, health));
    }

    public static boolean shielded(BossPhase stage, int livingGuardians,
                                   boolean damageWindowOpen) {
        return shielded(stage, livingGuardians, damageWindowOpen, false);
    }

    /**
     * Compatibility overload for callers carrying the old initialization flag.
     * Only actual living guardians grant protection: a pending or failed spawn
     * cannot create an invisible shield during the initialization boundary.
     */
    public static boolean shielded(BossPhase stage, int livingGuardians,
                                   boolean damageWindowOpen,
                                   boolean guardiansPendingInitialization) {
        return stage == BossPhase.LAST_SEAL
                && !damageWindowOpen
                && livingGuardians > 0;
    }

    public static boolean damageWindowOpen(BossPhase stage, int livingGuardians,
                                           long startedTick, long nowTick) {
        return damageWindowOpen(stage, livingGuardians, startedTick, nowTick,
                DAMAGE_WINDOW_TICKS);
    }

    public static boolean damageWindowOpen(BossPhase stage, int livingGuardians,
                                           long startedTick, long nowTick,
                                           int durationTicks) {
        int safeDuration = Math.max(1, durationTicks);
        return stage == BossPhase.LAST_SEAL
                && livingGuardians <= 0
                && startedTick >= 0L
                && nowTick >= startedTick
                && nowTick - startedTick < safeDuration;
    }

    public static boolean respawnDue(long nowTick, long respawnTick,
                                     boolean frozen) {
        return !frozen && respawnTick >= 0L && nowTick >= respawnTick;
    }

    /**
     * A slot with no respawn schedule is the initial Last Seal spawn and is
     * ready immediately. A slot with a schedule must wait for that schedule
     * unless the guardian is still alive.
     */
    public static boolean slotReadyForSpawn(double health, Long respawnTick,
                                            long nowTick, boolean frozen) {
        if (Double.isFinite(health) && health > 0.0D) {
            return true;
        }
        return respawnTick == null
                || respawnDue(nowTick, respawnTick, frozen);
    }

    public static long firstAttackTick(long spawnTick, int slot) {
        return spawnTick + 60L + Math.max(0, slot) * ATTACK_STAGGER_TICKS;
    }

    /**
     * Preserve a pending attack across a hit flinch. A normally completed
     * attack has no pending tick and starts a fresh staggered interval.
     */
    public static long nextAttackTickAfterRecovery(long pendingAttackTick,
                                                    long nowTick, int slot) {
        return pendingAttackTick >= 0L ? pendingAttackTick
                : nowTick + ATTACK_INTERVAL_TICKS
                + Math.max(0, slot) * ATTACK_STAGGER_TICKS;
    }

    /** Hit recovery is allowed only before an already scheduled attack is due. */
    public static boolean shouldFlinchBeforeAttack(long nowTick, long nextAttackTick) {
        return nextAttackTick < 0L || nowTick < nextAttackTick;
    }

    public static boolean attackDue(long nowTick, long nextAttackTick,
                                    boolean busy) {
        return !busy && nextAttackTick >= 0L && nowTick >= nextAttackTick;
    }

    public static boolean canBeginAttack(TentacleAnimationPolicy.Kind kind,
                                         TentacleAnimationPolicy.State state) {
        return kind == TentacleAnimationPolicy.Kind.PERMANENT
                && (TentacleAnimationPolicy.canonical(state)
                == TentacleAnimationPolicy.State.SHIELD_CHANNEL
                || TentacleAnimationPolicy.canonical(state)
                == TentacleAnimationPolicy.State.READY);
    }

    public static long respawnDelayMillis(int configuredTicks) {
        return Math.max(RESPAWN_DELAY_TICKS, Math.max(1, configuredTicks)) * TICK_MILLIS;
    }

    /** Never shorter than the guaranteed vulnerability window. */
    public static long damageWindowMillis(int configuredTicks) {
        return Math.max(MIN_VULNERABILITY_MILLIS, Math.max(1, configuredTicks) * TICK_MILLIS);
    }

    public static long respawnDeadline(long nowMillis, int configuredTicks) {
        return Math.max(0L, nowMillis) + respawnDelayMillis(configuredTicks);
    }

    public static boolean respawnDueAt(long nowMillis, Long deadlineMillis) {
        return deadlineMillis != null && nowMillis >= deadlineMillis;
    }

    /**
     * A defeated slot keeps its own clock, but cannot return inside the
     * protected boss-vulnerability window. Use this same effective deadline
     * for both warning and spawn checks so a deferred return has an honest
     * five-second telegraph. A missing deadline denotes initial/live-actor
     * reconciliation and must not acquire a fabricated death cooldown.
     */
    public static Long effectiveRespawnDeadline(Long deadlineMillis,
                                               long damageWindowEndsMillis) {
        return deadlineMillis == null ? null
                : Math.max(deadlineMillis, damageWindowEndsMillis);
    }

    public static boolean respawnDueAt(long nowMillis, Long deadlineMillis,
                                       long damageWindowEndsMillis) {
        return respawnDueAt(nowMillis,
                effectiveRespawnDeadline(deadlineMillis, damageWindowEndsMillis));
    }

    /** Five-second telegraph before the effective appearance; not a live guardian. */
    public static boolean respawnWarningDueAt(long nowMillis, Long deadlineMillis) {
        return deadlineMillis != null
                && deadlineMillis - nowMillis <= RESPAWN_WARNING_MILLIS
                && deadlineMillis - nowMillis > 0L;
    }

    public static boolean respawnWarningDueAt(long nowMillis, Long deadlineMillis,
                                              long damageWindowEndsMillis) {
        return respawnWarningDueAt(nowMillis,
                effectiveRespawnDeadline(deadlineMillis, damageWindowEndsMillis));
    }

    /**
     * Dead slots wait for their own deadline and never return inside the
     * guaranteed vulnerability window. A slot already marked alive only needs
     * its missing display reconciled.
     */
    public static boolean slotReadyForSpawnAt(long nowMillis, Long deadlineMillis,
                                              double health, boolean frozen) {
        if (Double.isFinite(health) && health > 0.0D) {
            return true;
        }
        return !frozen && (deadlineMillis == null || respawnDueAt(nowMillis, deadlineMillis));
    }

    /**
     * Restart-safe guardian state. Respawn and damage-window deadlines are
     * re-based onto the new tick counter so a restart cannot shorten either.
     */
    public record SnapshotState(Map<Integer, Double> health,
                                Map<Integer, Long> respawnAt,
                                long damageWindowStartedTick) {
    }

    public static Map<String, String> encodeSnapshot(Map<Integer, Double> health,
                                                     Map<Integer, Long> respawnAt,
                                                     long damageWindowStartedTick,
                                                     long nowTick) {
        Map<String, String> encoded = new LinkedHashMap<>();
        long safeNow = Math.max(0L, nowTick);
        if (damageWindowStartedTick >= 0L && damageWindowStartedTick <= safeNow) {
            long elapsed = safeNow - damageWindowStartedTick;
            if (elapsed < DAMAGE_WINDOW_TICKS) {
                encoded.put(SNAPSHOT_PREFIX + "damage-window-elapsed", Long.toString(elapsed));
            }
        }
        for (int slot = 0; slot < MAX_SNAPSHOT_SLOTS; slot++) {
            Double current = health.get(slot);
            Long respawn = respawnAt.get(slot);
            if (current == null && respawn == null) continue;
            String base = SNAPSHOT_PREFIX + slot + ".";
            if (current != null) {
                if (!Double.isFinite(current) || current < 0.0D) {
                    throw new IllegalArgumentException("INVALID_GUARDIAN_HEALTH");
                }
                encoded.put(base + "health", Double.toString(current));
            }
            if (respawn != null) {
                encoded.put(base + "respawn-in", Long.toString(Math.max(0L, respawn - safeNow)));
            }
        }
        return Map.copyOf(encoded);
    }

    /** Returns null when the snapshot predates guardian persistence. */
    public static SnapshotState decodeSnapshot(Map<String, String> progress, long nowTick) {
        if (progress == null || progress.keySet().stream()
                .noneMatch(key -> key.startsWith(SNAPSHOT_PREFIX))) {
            return null;
        }
        long safeNow = Math.max(0L, nowTick);
        Map<Integer, Double> health = new LinkedHashMap<>();
        Map<Integer, Long> respawn = new LinkedHashMap<>();
        long damageWindow = -1L;
        try {
            for (Map.Entry<String, String> entry : progress.entrySet()) {
                String key = entry.getKey();
                if (!key.startsWith(SNAPSHOT_PREFIX)) continue;
                String suffix = key.substring(SNAPSHOT_PREFIX.length());
                if (suffix.equals("damage-window-elapsed")) {
                    long elapsed = Long.parseLong(entry.getValue());
                    if (elapsed < 0L) throw new IllegalArgumentException("INVALID_DAMAGE_WINDOW");
                    if (elapsed < DAMAGE_WINDOW_TICKS) {
                        damageWindow = Math.max(0L, safeNow - elapsed);
                    }
                    continue;
                }
                int dot = suffix.indexOf('.');
                if (dot <= 0) throw new IllegalArgumentException("UNKNOWN_GUARDIAN_KEY");
                int slot = Integer.parseInt(suffix.substring(0, dot));
                if (slot < 0 || slot >= MAX_SNAPSHOT_SLOTS) {
                    throw new IllegalArgumentException("INVALID_GUARDIAN_SLOT");
                }
                String field = suffix.substring(dot + 1);
                if (field.equals("health")) {
                    double value = Double.parseDouble(entry.getValue());
                    if (!Double.isFinite(value) || value < 0.0D) {
                        throw new IllegalArgumentException("INVALID_GUARDIAN_HEALTH");
                    }
                    health.put(slot, value);
                } else if (field.equals("respawn-in")) {
                    long remaining = Long.parseLong(entry.getValue());
                    if (remaining < 0L) throw new IllegalArgumentException("INVALID_GUARDIAN_RESPAWN");
                    respawn.put(slot, Math.addExact(safeNow, remaining));
                } else {
                    throw new IllegalArgumentException("UNKNOWN_GUARDIAN_KEY");
                }
            }
        } catch (NumberFormatException | ArithmeticException invalid) {
            throw new IllegalArgumentException("INVALID_GUARDIAN_SNAPSHOT", invalid);
        }
        return new SnapshotState(Map.copyOf(health), Map.copyOf(respawn), damageWindow);
    }

    /**
     * Active-combat millisecond snapshot. Remaining durations are persisted, not
     * absolute ticks, so a cold restart at a low tick counter keeps exactly the
     * time the player already earned (and cannot refill the damage window).
     */
    public record SnapshotStateMillis(Map<Integer, Double> health,
                                      Map<Integer, Long> respawnAtMillis,
                                      long damageWindowEndsMillis) {
    }

    public static Map<String, String> encodeSnapshotMillis(Map<Integer, Double> health,
            Map<Integer, Long> respawnAtMillis, long damageWindowEndsMillis, long nowMillis) {
        Map<String, String> encoded = new LinkedHashMap<>();
        long safeNow = Math.max(0L, nowMillis);
        if (damageWindowEndsMillis >= 0L) {
            encoded.put(SNAPSHOT_PREFIX + "damage-window-remaining-ms",
                    Long.toString(Math.max(0L, damageWindowEndsMillis - safeNow)));
        }
        for (int slot = 0; slot < MAX_SNAPSHOT_SLOTS; slot++) {
            Double current = health.get(slot);
            Long deadline = respawnAtMillis.get(slot);
            if (current == null && deadline == null) continue;
            String base = SNAPSHOT_PREFIX + slot + ".";
            if (current != null) {
                if (!Double.isFinite(current) || current < 0.0D) {
                    throw new IllegalArgumentException("INVALID_GUARDIAN_HEALTH");
                }
                encoded.put(base + "health", Double.toString(current));
            }
            if (deadline != null) {
                encoded.put(base + "respawn-in-ms", Long.toString(Math.max(0L, deadline - safeNow)));
            }
        }
        return Map.copyOf(encoded);
    }

    /** Returns null when the snapshot predates guardian persistence. */
    public static SnapshotStateMillis decodeSnapshotMillis(Map<String, String> progress,
                                                           long nowMillis) {
        if (progress == null || progress.keySet().stream()
                .noneMatch(key -> key.startsWith(SNAPSHOT_PREFIX))) {
            return null;
        }
        long safeNow = Math.max(0L, nowMillis);
        Map<Integer, Double> health = new LinkedHashMap<>();
        Map<Integer, Long> respawn = new LinkedHashMap<>();
        long damageWindowEnds = -1L;
        try {
            for (Map.Entry<String, String> entry : progress.entrySet()) {
                String key = entry.getKey();
                if (!key.startsWith(SNAPSHOT_PREFIX)) continue;
                String suffix = key.substring(SNAPSHOT_PREFIX.length());
                if (suffix.equals("damage-window-remaining-ms")) {
                    long remaining = Long.parseLong(entry.getValue());
                    if (remaining < 0L) throw new IllegalArgumentException("INVALID_DAMAGE_WINDOW");
                    damageWindowEnds = Math.addExact(safeNow, remaining);
                    continue;
                }
                if (suffix.equals("damage-window-elapsed")) {
                    // Legacy tick snapshot: rebase the remaining part, never the
                    // elapsed part, so a restart at tick zero cannot refill it.
                    long elapsed = Long.parseLong(entry.getValue());
                    if (elapsed < 0L) throw new IllegalArgumentException("INVALID_DAMAGE_WINDOW");
                    long remaining = DAMAGE_WINDOW_TICKS * TICK_MILLIS - elapsed * TICK_MILLIS;
                    if (remaining > 0L) damageWindowEnds = Math.addExact(safeNow, remaining);
                    continue;
                }
                int dot = suffix.indexOf('.');
                if (dot <= 0) throw new IllegalArgumentException("UNKNOWN_GUARDIAN_KEY");
                int slot = Integer.parseInt(suffix.substring(0, dot));
                if (slot < 0 || slot >= MAX_SNAPSHOT_SLOTS) {
                    throw new IllegalArgumentException("INVALID_GUARDIAN_SLOT");
                }
                String field = suffix.substring(dot + 1);
                if (field.equals("health")) {
                    double value = Double.parseDouble(entry.getValue());
                    if (!Double.isFinite(value) || value < 0.0D) {
                        throw new IllegalArgumentException("INVALID_GUARDIAN_HEALTH");
                    }
                    health.put(slot, value);
                } else if (field.equals("respawn-in-ms")) {
                    long remaining = Long.parseLong(entry.getValue());
                    if (remaining < 0L) throw new IllegalArgumentException("INVALID_GUARDIAN_RESPAWN");
                    respawn.put(slot, Math.addExact(safeNow, remaining));
                } else if (field.equals("respawn-in")) {
                    long remainingTicks = Long.parseLong(entry.getValue());
                    if (remainingTicks < 0L) throw new IllegalArgumentException("INVALID_GUARDIAN_RESPAWN");
                    respawn.put(slot, Math.addExact(safeNow, remainingTicks * TICK_MILLIS));
                } else {
                    throw new IllegalArgumentException("UNKNOWN_GUARDIAN_KEY");
                }
            }
        } catch (NumberFormatException | ArithmeticException invalid) {
            throw new IllegalArgumentException("INVALID_GUARDIAN_SNAPSHOT", invalid);
        }
        return new SnapshotStateMillis(Map.copyOf(health), Map.copyOf(respawn), damageWindowEnds);
    }

    public static String healthVisualState(double current, double maximum) {
        if (!Double.isFinite(current) || !Double.isFinite(maximum)
                || maximum <= 0.0D || current <= 0.0D) {
            return "DEAD";
        }
        double ratio = Math.max(0.0D, Math.min(1.0D, current / maximum));
        if (ratio <= 1.0D / 3.0D) {
            return "CRITICAL";
        }
        if (ratio <= 2.0D / 3.0D) {
            return "DAMAGED";
        }
        return "FULL";
    }
}
